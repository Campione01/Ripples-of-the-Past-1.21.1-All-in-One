package rotp.core.mixin.playervessels;

import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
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

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = CHECK_THREAD, shift = At.Shift.AFTER),
            cancellable = true)
    private void jojo_ripples$keepVesselPosition(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        if (!PlayerVessels.isBound(player)) return;
        float yaw = packet.getYRot(player.getYRot());
        float pitch = packet.getXRot(player.getXRot());
        if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
            player.setYRot(Mth.wrapDegrees(yaw));
            player.setXRot(Mth.clamp(pitch, -90, 90));
        }
        callback.cancel();
    }

    @Inject(method = { "handleMoveVehicle", "handlePlayerInput", "handleTeleportToEntityPacket", "handleInteract",
            "handleUseItemOn", "handleUseItem", "handlePlayerAction", "handleContainerClick", "handleContainerButtonClick" },
            at = @At(value = "INVOKE", target = CHECK_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void jojo_ripples$refuseVesselInput(CallbackInfo callback) {
        if (PlayerVessels.isBound(player)) callback.cancel();
    }
}
