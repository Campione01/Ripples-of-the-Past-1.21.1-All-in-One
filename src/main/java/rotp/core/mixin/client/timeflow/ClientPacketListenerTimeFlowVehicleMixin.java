package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;

import rotp.core.client.timeflow.ClientVehicleTimeFlow;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerTimeFlowVehicleMixin {
	/**
	 * While a field moves the boat this client's player drives, the server sends this pose every tick. Vanilla would
	 * place the boat there at once and answer with its own pose; the boat follows the pose stream instead, and the
	 * server reads no boat pose from this client until it hands the boat back.
	 */
	@Inject(method = "handleMoveVehicle", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$fieldBoatFollowsPoseStream(ClientboundMoveVehiclePacket packet, CallbackInfo ci) {
		Minecraft minecraft = Minecraft.getInstance();
		// The network thread hands the packet over to the client thread, which comes through here again.
		if (minecraft.isSameThread() && minecraft.player != null
				&& ClientVehicleTimeFlow.isServerDriven(minecraft.player.getRootVehicle())) {
			ci.cancel();
		}
	}
}
