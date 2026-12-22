package rotp.core.mixin.soul;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.network.s2c.SoulSpawnPacket;
import rotp.core.subsystems.soul.SoulRespawnHold;

import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.neoforge.network.PacketDistributor;

/** A dead player's own request to respawn waits for their soul's end; the client hears that the soul still rises. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerSoulRespawnMixin {
	@Shadow public ServerPlayer player;

	@Inject(method = "handleClientCommand", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V"),
			cancellable = true)
	private void jojo_ripples$respawnAfterTheSoul(ServerboundClientCommandPacket packet, CallbackInfo ci) {
		if (packet.getAction() == ServerboundClientCommandPacket.Action.PERFORM_RESPAWN
				&& SoulRespawnHold.refusesRespawn(player)) {
			player.resetLastActionTime();
			PacketDistributor.sendToPlayer(player, SoulSpawnPacket.spawnFlag(true));
			ci.cancel();
		}
	}
}
