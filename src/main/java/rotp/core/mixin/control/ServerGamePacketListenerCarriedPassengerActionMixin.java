package rotp.core.mixin.control;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.api.control.CarriedPassengerActionHooks;
import rotp.core.api.time.EntityTimeRates;

import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerCarriedPassengerActionMixin {
	@Shadow public ServerPlayer player;

	@Inject(
			method = "handlePlayerAction",
			at = @At(value = "INVOKE", shift = At.Shift.AFTER,
					target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V"),
			cancellable = true)
	private void jojo_ripples$handleCarriedPassengerAction(
			ServerboundPlayerActionPacket packet,
			CallbackInfo ci) {
		if (!EntityTimeRates.isPersonallyFrozen(player) && CarriedPassengerActionHooks.handle(
				player, packet.getAction())) {
			int selected = player.getInventory().selected;
			player.connection.send(
					new ClientboundContainerSetSlotPacket(
							-2,
							0,
							selected,
							player.getInventory().getItem(selected)));
			ci.cancel();
		}
	}
}
