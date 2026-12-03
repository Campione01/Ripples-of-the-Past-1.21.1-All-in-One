package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.Entity;

import rotp.core.client.timeflow.ClientEntityTimeFlow;

/**
 * Tells the entity rates that the server's tracker sent an entity's position: a new entity waits for that before
 * its first step. Each handler leaves the network thread by an exception before its tail, so these run on the
 * client thread only.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerTimeFlowEntityMixin {
	@Shadow private ClientLevel level;

	@Inject(method = "handleMoveEntity", at = @At("TAIL"), require = 1)
	private void jojo_ripples$noteTrackedMove(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
		Entity entity = level != null && packet.hasPosition() ? packet.getEntity(level) : null;
		if (entity != null) {
			ClientEntityTimeFlow.onTrackerPosition(entity.getId());
		}
	}

	@Inject(method = "handleTeleportEntity", at = @At("TAIL"), require = 1)
	private void jojo_ripples$noteTrackedPlace(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
		ClientEntityTimeFlow.onTrackerPosition(packet.getId());
	}
}
