package rotp.core.mixin.mrpresident;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.api.time.EntityTimeRates;

import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerCocoCarryMixin {
	@Shadow public ServerPlayer player;

	@Inject(method = "handlePlayerAction", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
			target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V"), cancellable = true)
	private void jojo_ripples$dropCarriedCocoJumbo(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
		if (!EntityTimeRates.isPersonallyFrozen(player)
				&& packet.getAction() == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
			for (Entity passenger : player.getPassengers()) {
				if (CocoJumboTurtleEntity.isCarriedTurtle(passenger, player)) {
					passenger.stopRiding();
					ci.cancel();
					return;
				}
			}
		}
	}
}
