package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import rotp.core.api.control.ClientFlightTransit;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerFlightTransitMixin {
	// The packet is on the game thread here and vanilla has yet to read the player pose.
	@ModifyVariable(method = "handleMovePlayer", argsOnly = true, ordinal = 0, require = 1,
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getDeltaMovement()Lnet/minecraft/world/phys/Vec3;"))
	private ClientboundPlayerPositionPacket jojo_ripples$resolveFlightTeleport(ClientboundPlayerPositionPacket packet) {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null || player.connection != (Object) this) return packet;
		return ClientFlightTransit.beforeTeleport(player, client.gameRenderer.getMainCamera(), packet);
	}

	@Inject(method = "handleMovePlayer", at = @At("RETURN"), require = 1)
	private void jojo_ripples$flightTeleportReceived(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && player.connection == (Object) this) {
			ClientFlightTransit.afterTeleport(player, packet.getId());
		}
	}
}
