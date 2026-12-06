package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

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

	@WrapOperation(method = "handleMoveEntity", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/entity/Entity;lerpTo(DDDFFI)V"), require = 1)
	private void jojo_ripples$placeRelative(Entity entity, double x, double y, double z, float yRot, float xRot,
			int steps, Operation<Void> original, ClientboundMoveEntityPacket packet) {
		// Vanilla has already advanced the packet codec base. Only the applied entity position can be kept.
		if (ClientEntityTimeFlow.keepPrediction(entity, x, y, z, packet.isOnGround())) {
			original.call(entity, entity.getX(), entity.getY(), entity.getZ(), yRot, xRot, steps);
		}
		else {
			original.call(entity, x, y, z, yRot, xRot, steps);
		}
	}

	@WrapOperation(method = "handleTeleportEntity", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/entity/Entity;lerpTo(DDDFFI)V"), require = 1)
	private void jojo_ripples$placeAbsolute(Entity entity, double x, double y, double z, float yRot, float xRot,
			int steps, Operation<Void> original, ClientboundTeleportEntityPacket packet) {
		// An entity more than eight blocks from the tracker's last base is sent whole, not relative to it: every quick projectile.
		if (ClientEntityTimeFlow.keepPrediction(entity, x, y, z, packet.isOnGround())) {
			original.call(entity, entity.getX(), entity.getY(), entity.getZ(), yRot, xRot, steps);
		}
		else {
			original.call(entity, x, y, z, yRot, xRot, steps);
		}
	}

	@Inject(method = "handleMoveEntity", at = @At("TAIL"), require = 1)
	private void jojo_ripples$noteTrackedMove(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
		Entity entity = level != null && packet.hasPosition() ? packet.getEntity(level) : null;
		if (entity != null) {
			ClientEntityTimeFlow.onTrackerPosition(entity.getId(), false);
		}
	}

	@Inject(method = "handleTeleportEntity", at = @At("TAIL"), require = 1)
	private void jojo_ripples$noteTrackedPlace(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
		ClientEntityTimeFlow.onTrackerPosition(packet.getId(), true);
	}
}
