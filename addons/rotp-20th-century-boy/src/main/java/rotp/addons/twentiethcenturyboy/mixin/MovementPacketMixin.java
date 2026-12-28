package rotp.addons.twentiethcenturyboy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class MovementPacketMixin {
    @Shadow public ServerPlayer player;
    @Shadow private Entity lastVehicle;
    @Shadow private Vec3 awaitingPositionFromClient;
    @Shadow private boolean clientIsFloating;
    @Unique private Vec3 rotp20cb$drift = Vec3.ZERO;
    @Unique private Vec3 rotp20cb$peak = Vec3.ZERO;
    @Unique private int rotp20cb$still;

    // Vanilla restores the pre-travel position after doTick, then accepts the client's movement.
    // Measure the collision-limited step before that rewind. Never grant movement from a client report.
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;absMoveTo(DDDFF)V"))
    private void rotp20cb$measure(ServerPlayer user, double x, double y, double z, float yaw, float pitch,
            Operation<Void> original) {
        if (awaitingPositionFromClient == null && TwentiethCenturyBoyAddon.locked(user)
                && !TwentiethCenturyBoyAddon.anchored(user)) {
            Vec3 step = new Vec3(user.getX() - x, Math.max(0, user.getY() - y), user.getZ() - z);
            if (step.lengthSqr() > 0) {
                rotp20cb$still = 0;
                rotp20cb$peak = new Vec3(Math.max(rotp20cb$peak.x, Math.abs(step.x)),
                        Math.max(rotp20cb$peak.y, step.y), Math.max(rotp20cb$peak.z, Math.abs(step.z)));
                rotp20cb$drift = new Vec3(rotp20cb$carry(rotp20cb$drift.x, step.x, rotp20cb$peak.x),
                        rotp20cb$carry(rotp20cb$drift.y, step.y, rotp20cb$peak.y),
                        rotp20cb$carry(rotp20cb$drift.z, step.z, rotp20cb$peak.z));
            } else if (++rotp20cb$still > 20) {
                // A client reports its position at least once a second. A move it never reported did not happen.
                rotp20cb$forget();
            }
        } else {
            rotp20cb$forget();
        }
        // A fixed write holds the body where it was struck, in the air too. That is not flying.
        if (TwentiethCenturyBoyAddon.fixedByWrite(user)) {
            clientIsFloating = false;
        }
        original.call(user, x, y, z, yaw, pitch);
    }

    @Unique
    private void rotp20cb$forget() {
        rotp20cb$drift = Vec3.ZERO;
        rotp20cb$peak = Vec3.ZERO;
        rotp20cb$still = 0;
    }

    @Unique
    private static double rotp20cb$carry(double unreported, double step, double peak) {
        // A late report can describe a force that has since faded or stopped. A reversal starts a new path.
        if (unreported * step < 0) {
            return step;
        }
        double total = unreported + step;
        return Math.copySign(Math.min(Math.abs(total), 20 * peak), total);
    }

    @Unique
    private static boolean rotp20cb$within(double reported, double drift) {
        return reported == 0 || reported * drift > 0 && Math.abs(reported) <= Math.abs(drift) + 1.0E-6;
    }

    // Vanilla checks the packet's numbers first. Keep its teleport handshake and downward settling.
    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"))
    private boolean rotp20cb$hold(ServerGamePacketListenerImpl listener, Operation<Boolean> original,
            ServerboundMovePlayerPacket packet) {
        boolean pending = original.call(listener);
        if (pending || !packet.hasPosition() || !TwentiethCenturyBoyAddon.locked(player)) {
            return pending;
        }
        double dx = packet.getX(player.getX()) - player.getX();
        double dy = packet.getY(player.getY()) - player.getY();
        if (!TwentiethCenturyBoyAddon.fixedByWrite(player)) {
            dy = Math.max(0, dy);
        }
        double dz = packet.getZ(player.getZ()) - player.getZ();
        if (dy == 0 && (!TwentiethCenturyBoyAddon.movementLocked(player) || dx == 0 && dz == 0)) {
            return false;
        }
        if (!TwentiethCenturyBoyAddon.movementLocked(player) && rotp20cb$step(dx, dy, dz)) {
            return false;
        }
        if (!TwentiethCenturyBoyAddon.anchored(player)
                && rotp20cb$within(dx, rotp20cb$drift.x) && rotp20cb$within(dy, rotp20cb$drift.y)
                && rotp20cb$within(dz, rotp20cb$drift.z)) {
            rotp20cb$drift = rotp20cb$drift.subtract(dx, dy, dz);
            return false;
        }
        rotp20cb$forget();
        listener.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        return true;
    }

    @Unique
    private boolean rotp20cb$step(double dx, double dy, double dz) {
        // Walking climbs onto a slab or a stair, never higher than a step. A rise that lands on nothing is a jump.
        if (dy <= 0 || dy > player.maxUpStep() + 1.0E-6) {
            return false;
        }
        AABB to = player.getBoundingBox().move(dx, dy, dz);
        return player.level().noCollision(player, to) && !player.level().noCollision(player, to.move(0, -1.0E-3, 0));
    }

    @WrapOperation(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"))
    private boolean rotp20cb$holdMount(ServerGamePacketListenerImpl listener, Operation<Boolean> original) {
        boolean pending = original.call(listener);
        if (pending || !TwentiethCenturyBoyAddon.locked(player)) {
            return pending;
        }
        Entity mount = player.getRootVehicle();
        if (mount != player && mount == lastVehicle && mount.getControllingPassenger() == player) {
            listener.send(new ClientboundMoveVehiclePacket(mount));
        }
        return true;
    }
}
