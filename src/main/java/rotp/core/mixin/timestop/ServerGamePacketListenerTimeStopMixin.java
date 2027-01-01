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

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.gravity.DirectionalGravityTransforms;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;
import rotp.core.subsystems.timestop.TimeStopTravel.AirMoveCost;
import rotp.core.subsystems.timestop.TimeStopTravel.AirMovementBudget;
import rotp.core.subsystems.timestop.TimeStopTravel.LandingCollisionAccess;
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

    @Unique private static final double MOVE_EPSILON = 1.0E-5;
    @Unique private static final float HELD_TURN_TOLERANCE_DEGREES = 0.01F;
    @Unique private final AirMovementBudget jojo_ripples$airBudget = new AirMovementBudget();
    @Unique private MovePermit jojo_ripples$suppressedFloating;

    // Invalid values and pending server teleports have already taken their native paths here.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isPassenger()Z"), cancellable = true)
    private void jojo_ripples$holdFrozenPlayer(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (TimeStopState.shouldFreezeOnServer(player)) {
            ci.cancel();
        }
        else if (EntityTimeRates.isPersonallyFrozen(player)) {
            if (!TimeFlowFields.isStill(player)) {
                player.setYRot(Mth.wrapDegrees(packet.getYRot(player.getYRot())));
                player.setXRot(Mth.wrapDegrees(packet.getXRot(player.getXRot())));
            }
            if (packet.hasPosition() && (packet.getX(player.getX()) != player.getX()
                    || packet.getY(player.getY()) != player.getY() || packet.getZ(player.getZ()) != player.getZ())) {
                teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            }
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
            @Share("stoppedTimeAirMove") LocalRef<AirMoveCost> airMove) {
        MovePermit permit = TimeStopTravel.beginMove(player);
        if (permit == null || permit.segment() == 0) {
            return;
        }
        if (packet.hasPosition() && TimeStopTravel.usesOrdinaryAirTravel(player)) {
            Direction gravity = DirectionalGravityApi.getEffectiveDirection(player);
            Vec3 worldMove = new Vec3(x, y, z).subtract(player.position());
            Vec3 move = DirectionalGravityTransforms.toLocal(gravity, worldMove);
            AABB box = player.getBoundingBox();
            boolean startsSupported = jojo_ripples$isSupported(gravity, box);
            boolean staysSupported = startsSupported && Math.abs(move.y) <= player.maxUpStep() + MOVE_EPSILON
                    && jojo_ripples$isSupported(gravity, box.move(worldMove));
            if (!staysSupported) {
                boolean takingOff = startsSupported && move.y > 0 && !packet.isOnGround();
                // A descending step can end higher when native collision clips the fall and steps up.
                boolean landingStep = !startsSupported && !player.onGround() && packet.isOnGround()
                        && move.y > TimeStopTravel.VERTICAL_SPEED && move.y <= player.maxUpStep() + MOVE_EPSILON;
                Vec3 prediction = landingStep ? new Vec3(move.x, -TimeStopTravel.VERTICAL_SPEED, move.z) : move;
                AirMoveCost cost = jojo_ripples$airBudget.cost(permit, gravity, prediction, startsSupported, takingOff);
                if (!jojo_ripples$airBudget.allows(cost)
                        || landingStep && !jojo_ripples$matchesLandingStep(gravity, prediction, worldMove)) {
                    teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
                    ci.cancel();
                    return;
                }
                airMove.set(cost);
            }
        }
        scope.set(permit);
        player.resetFallDistance();
    }

    @Unique
    private boolean jojo_ripples$matchesLandingStep(Direction gravity, Vec3 prediction, Vec3 reportedMove) {
        Vec3 request = DirectionalGravityTransforms.toWorld(gravity, prediction);
        Vec3 clipped = ((LandingCollisionAccess) player).jojo_ripples$probeLandingCollision(request);
        return clipped.distanceToSqr(reportedMove) <= MOVE_EPSILON * MOVE_EPSILON;
    }

    @Unique
    private boolean jojo_ripples$isSupported(Direction gravity, AABB box) {
        AABB support = DirectionalGravityTransforms.supportingBox(gravity, box, 1.0E-6);
        return player.level().findSupportingBlock(player, support).isPresent()
                || !player.level().getEntityCollisions(player, support).isEmpty();
    }

    // This assignment is reached only after native collision acceptance.
    @WrapOperation(method = "handleMovePlayer", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientIsFloating:Z", opcode = Opcodes.PUTFIELD))
    private void jojo_ripples$acceptStoppedTimeAirMovement(ServerGamePacketListenerImpl listener, boolean floating,
            Operation<Void> original, @Share("stoppedTimePermit") LocalRef<MovePermit> scope,
            @Share("stoppedTimeAirMove") LocalRef<AirMoveCost> airMove) {
        AirMoveCost move = airMove.get();
        if (move != null) {
            jojo_ripples$airBudget.accept(move);
        }
        MovePermit permit = scope.get();
        boolean exempt = floating && permit != null && permit.appliesTo(player);
        jojo_ripples$suppressedFloating = exempt ? permit : null;
        original.call(listener, floating && !exempt);
    }

    @Inject(method = "tick", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientIsFloating:Z", opcode = Opcodes.GETFIELD))
    private void jojo_ripples$resumeFloatingCheckAfterStop(CallbackInfo ci) {
        if (clientIsFloating && (TimeStopState.shouldFreezeOnServer(player) || EntityTimeRates.isPersonallyFrozen(player))) {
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
        Vec3 down = Vec3.atLowerCornerOf(gravity.getNormal()).scale(0.55);
        AABB probe = player.getBoundingBox().inflate(0.0625).expandTowards(down);
        var chunks = player.level().getChunkSource();
        return BlockPos.betweenClosedStream(probe).allMatch(pos -> {
            var chunk = chunks.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            return chunk == null || chunk.getBlockState(pos).isAir();
        });
    }

    // Native validation has established that this vehicle is the tracked vehicle of the direct controller.
    @Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/entity/Entity;getX()D"), cancellable = true)
    private void jojo_ripples$holdFrozenVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci,
            @Local Entity vehicle) {
        if (TimeStopState.shouldFreezeOnServer(player) || TimeStopState.shouldFreezeOnServer(vehicle)
                || EntityTimeRates.isPersonallyFrozen(player) || EntityTimeRates.isPersonallyFrozen(vehicle)) {
            // The client answers a correction with a move of its own: one that agrees with the server ends the exchange.
            if (jojo_ripples$isElsewhere(packet, vehicle)) {
                ((ServerGamePacketListenerImpl) (Object) this).send(new ClientboundMoveVehiclePacket(vehicle));
            }
            ci.cancel();
        }
    }

    @Unique
    private static boolean jojo_ripples$isElsewhere(ServerboundMoveVehiclePacket packet, Entity vehicle) {
        return packet.getX() != vehicle.getX() || packet.getY() != vehicle.getY() || packet.getZ() != vehicle.getZ()
                || Mth.degreesDifferenceAbs(packet.getYRot(), vehicle.getYRot()) > HELD_TURN_TOLERANCE_DEGREES
                || Mth.degreesDifferenceAbs(packet.getXRot(), vehicle.getXRot()) > HELD_TURN_TOLERANCE_DEGREES;
    }

    @Inject(method = "tick", at = @At(value = "FIELD",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientVehicleIsFloating:Z",
            opcode = Opcodes.GETFIELD))
    private void jojo_ripples$holdFrozenVehicleFloatingCheck(CallbackInfo ci) {
        if (clientVehicleIsFloating && (TimeStopState.shouldFreezeOnServer(player)
                || TimeStopState.shouldFreezeOnServer(lastVehicle) || EntityTimeRates.isPersonallyFrozen(player)
                || EntityTimeRates.isPersonallyFrozen(lastVehicle))) {
            clientVehicleIsFloating = false;
        }
    }
}
