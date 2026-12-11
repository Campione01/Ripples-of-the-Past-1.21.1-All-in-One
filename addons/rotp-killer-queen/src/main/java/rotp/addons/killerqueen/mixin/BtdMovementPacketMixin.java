package rotp.addons.killerqueen.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.killerqueen.btd.BitesTheDustService;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class BtdMovementPacketMixin {
    @Shadow public ServerPlayer player;
    @Shadow private Entity lastVehicle;

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"),
            require = 1, allow = 1)
    private boolean rotp_zkq$holdPlayerMove(ServerGamePacketListenerImpl listener, Operation<Boolean> original,
            ServerboundMovePlayerPacket packet) {
        // Keep the native teleport check and return path, including other add-ons' return hooks.
        boolean awaiting = original.call(listener);
        if (awaiting || !packet.hasPosition() || !BitesTheDustService.isHeldStill(player.getServer())) {
            return awaiting;
        }
        if (packet.getX(player.getX()) != player.getX() || packet.getY(player.getY()) != player.getY()
                || packet.getZ(player.getZ()) != player.getZ()) {
            listener.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        }
        return true;
    }

    @WrapOperation(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"),
            require = 1, allow = 1)
    private boolean rotp_zkq$holdVehicleMove(ServerGamePacketListenerImpl listener, Operation<Boolean> original,
            ServerboundMoveVehiclePacket packet) {
        boolean awaiting = original.call(listener);
        if (awaiting || !BitesTheDustService.isHeldStill(player.getServer())) {
            return awaiting;
        }
        Entity vehicle = player.getRootVehicle();
        if (vehicle != player && vehicle == lastVehicle && vehicle.getControllingPassenger() == player) {
            listener.send(new ClientboundMoveVehiclePacket(vehicle));
        }
        return true;
    }
}
