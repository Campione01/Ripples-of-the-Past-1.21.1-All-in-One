package rotp.core.mixin.timestop;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.gravity.DirectionalGravityTransforms;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;
import rotp.core.subsystems.timestop.TimeStopTravel.MovePermit;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerTimeStopMixin {
    @Shadow public ServerPlayer player;
    @Shadow private Vec3 awaitingPositionFromClient;
    @Shadow private boolean clientIsFloating;
    @Shadow private int aboveGroundTickCount;
    @Shadow private Entity lastVehicle;
    @Shadow private boolean clientVehicleIsFloating;
    @Shadow public abstract void teleport(double x, double y, double z, float yaw, float pitch);

    @Shadow
    private boolean noBlocksAround(Entity entity) {
        throw new AssertionError();
    }

    @Unique private static final double MOVE_EPSILON = 1.0E-5;
    @Unique private MovePermit jojo_ripples$budgetPermit;
    @Unique private double jojo_ripples$horizontalBudget;
    @Unique private double jojo_ripples$spentHorizontal;
    @Unique private double jojo_ripples$spentVertical;
    @Unique private MovePermit jojo_ripples$suppressedFloating;

    // Invalid values and pending server teleports have already taken their native paths here.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isPassenger()Z"), cancellable = true)
    private void jojo_ripples$holdFrozenPlayer(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (TimeStopState.shouldFreezeOnServer(player)) {
            ci.cancel();
        }
    }

    // The target coordinates have been clamped; native speed checks run before this and collision checks run after it.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;getBoundingBox()Lnet/minecraft/world/phys/AABB;"),
            cancellable = true)
    private void jojo_ripples$checkStoppedTimeAirMovement(ServerboundMovePlayerPacket packet, CallbackInfo ci,
            @Local(ordinal = 0) double x, @Local(ordinal = 1) double y, @Local(ordinal = 2) double z,
            @Share("stoppedTimePermit") LocalRef<MovePermit> scope,
            @Share("stoppedTimeAirMove") LocalRef<Vec3> airMove) {
        MovePermit permit = TimeStopTravel.beginMove(player);
        if (permit == null || permit.segment() == 0) {
            return;
        }
        Direction gravity = DirectionalGravityApi.getEffectiveDirection(player);
        AABB support = DirectionalGravityTransforms.supportingBox(gravity, player.getBoundingBox(), 1.0E-6);
        if (TimeStopTravel.usesOrdinaryAirTravel(player)
                && player.level().findSupportingBlock(player, support).isEmpty()
                && player.level().getEntityCollisions(player, support).isEmpty()) {
            Vec3 move = DirectionalGravityTransforms.toLocal(gravity, new Vec3(x, y, z).subtract(player.position()));
            if (!permit.equals(jojo_ripples$budgetPermit)) {
                jojo_ripples$budgetPermit = permit;
                jojo_ripples$spentHorizontal = 0;
                jojo_ripples$spentVertical = 0;
                // The ordinary-air integrator retains 91% of lateral motion each tick.
                double speed = Math.max(player.getSpeed(), player.getAttributeValue(Attributes.MOVEMENT_SPEED));
                double input = Math.max(player.isSprinting() ? 0.026 : 0.02, speed * 0.25);
                Vec3 momentum = DirectionalGravityTransforms.toLocal(gravity, player.getDeltaMovement());
                jojo_ripples$horizontalBudget = Math.max(input / (1.0 - 0.91F), momentum.horizontalDistance() + input);
            }
            if (jojo_ripples$spentVertical + Math.abs(move.y) > TimeStopTravel.VERTICAL_SPEED + MOVE_EPSILON
                    || jojo_ripples$spentHorizontal + move.horizontalDistance() > jojo_ripples$horizontalBudget + MOVE_EPSILON) {
                teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
                ci.cancel();
                return;
            }
            airMove.set(move);
        }
        scope.set(permit);
        player.resetFallDistance();
    }

    // This assignment is reached only after native collision acceptance.
    @WrapOperation(method = "handleMovePlayer", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientIsFloating:Z", opcode = Opcodes.PUTFIELD))
    private void jojo_ripples$acceptStoppedTimeAirMovement(ServerGamePacketListenerImpl listener, boolean floating,
            Operation<Void> original, @Share("stoppedTimePermit") LocalRef<MovePermit> scope,
            @Share("stoppedTimeAirMove") LocalRef<Vec3> airMove) {
        Vec3 move = airMove.get();
        if (move != null) {
            jojo_ripples$spentVertical += Math.abs(move.y);
            jojo_ripples$spentHorizontal += move.horizontalDistance();
        }
        MovePermit permit = scope.get();
        boolean exempt = floating && permit != null && permit.appliesTo(player);
        jojo_ripples$suppressedFloating = exempt ? permit : null;
        original.call(listener, floating && !exempt);
    }

    @Inject(method = "tick", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientIsFloating:Z", opcode = Opcodes.GETFIELD))
    private void jojo_ripples$resumeFloatingCheckAfterStop(CallbackInfo ci) {
        if (clientIsFloating && TimeStopState.shouldFreezeOnServer(player)) {
            clientIsFloating = false;
        }
        MovePermit suppressed = jojo_ripples$suppressedFloating;
        if (suppressed == null) {
            return;
        }
        if (suppressed.actor() != player || suppressed.level() != player.level()) {
            jojo_ripples$suppressedFloating = null;
            return;
        }
        if (awaitingPositionFromClient != null || TimeStopTravel.gravityOff(player) || TimeStopState.shouldFreezeOnServer(player)) {
            return;
        }
        // The listener may tick without another movement packet. Recheck current state and start native grace.
        jojo_ripples$suppressedFloating = null;
        aboveGroundTickCount = 0;
        clientIsFloating = !player.verticalCollisionBelow && !player.server.isFlightAllowed()
                && !player.mayFly() && !player.isSpectator()
                && !player.hasEffect(MobEffects.LEVITATION) && !player.isFallFlying() && !player.isAutoSpinAttack()
                && jojo_ripples$noFlightSupport();
    }

    @Unique
    private boolean jojo_ripples$noFlightSupport() {
        Direction gravity = DirectionalGravityApi.getEffectiveDirection(player);
        if (gravity == Direction.DOWN) {
            return noBlocksAround(player);
        }
        Vec3 down = Vec3.atLowerCornerOf(gravity.getNormal()).scale(0.55);
        AABB probe = player.getBoundingBox().inflate(0.0625).expandTowards(down);
        return player.level().getBlockStates(probe).allMatch(state -> state.isAir());
    }

    // Native validation has established that this vehicle is the tracked vehicle of the direct controller.
    @Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/entity/Entity;getX()D"), cancellable = true)
    private void jojo_ripples$holdFrozenVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci,
            @Local Entity vehicle) {
        if (TimeStopState.shouldFreezeOnServer(player) || TimeStopState.shouldFreezeOnServer(vehicle)) {
            ((ServerGamePacketListenerImpl) (Object) this).send(new ClientboundMoveVehiclePacket(vehicle));
            ci.cancel();
        }
    }

    @Inject(method = "tick", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientVehicleIsFloating:Z",
            opcode = Opcodes.GETFIELD))
    private void jojo_ripples$holdFrozenVehicleFloatingCheck(CallbackInfo ci) {
        if (clientVehicleIsFloating && (TimeStopState.shouldFreezeOnServer(player)
                || TimeStopState.shouldFreezeOnServer(lastVehicle))) {
            clientVehicleIsFloating = false;
        }
    }
}
