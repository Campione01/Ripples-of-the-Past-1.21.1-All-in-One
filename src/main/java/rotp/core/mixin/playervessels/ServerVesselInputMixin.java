package rotp.core.mixin.playervessels;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.core.api.entity.PlayerVessels;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerVesselInputMixin {
    private static final String CHECK_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread"
            + "(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @Shadow public ServerPlayer player;
    @Shadow public abstract void teleport(double x, double y, double z, float yaw, float pitch);

    // The first coordinate clamp is reached only after validation and the pending teleport check.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clampHorizontal(D)D"),
            cancellable = true)
    private void jojo_ripples$keepVesselPosition(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        if (!PlayerVessels.isBound(player)) return;
        if (packet.hasRotation()) {
            player.setYRot(Mth.wrapDegrees(packet.getYRot(player.getYRot())));
            player.setXRot(Mth.clamp(packet.getXRot(player.getXRot()), -90, 90));
        }
        if (!player.isPassenger() && packet.hasPosition()
                && (packet.getX(player.getX()) != player.getX() || packet.getY(player.getY()) != player.getY()
                        || packet.getZ(player.getZ()) != player.getZ())) {
            teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        }
        callback.cancel();
    }

    // This is the tracked vehicle's first coordinate read, after native validation and controller checks.
    @Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/entity/Entity;getX()D"), cancellable = true)
    private void jojo_ripples$keepVesselVehiclePosition(ServerboundMoveVehiclePacket packet, CallbackInfo callback,
            @Local Entity vehicle) {
        if (!PlayerVessels.isBound(player)) return;
        ((ServerGamePacketListenerImpl) (Object) this).send(new ClientboundMoveVehiclePacket(vehicle));
        callback.cancel();
    }

    @Inject(method = { "handlePlayerInput", "handleTeleportToEntityPacket", "handleInteract",
            "handleUseItemOn", "handleUseItem", "handlePlayerAction", "handleContainerClick", "handleContainerButtonClick" },
            at = @At(value = "INVOKE", target = CHECK_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void jojo_ripples$refuseVesselInput(CallbackInfo callback) {
        if (PlayerVessels.isBound(player)) callback.cancel();
    }
}
