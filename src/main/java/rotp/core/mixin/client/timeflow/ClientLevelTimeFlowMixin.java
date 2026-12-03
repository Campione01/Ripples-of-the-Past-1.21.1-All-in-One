package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

import rotp.core.client.timeflow.ClientEntityTimeFlow;

/**
 * The client level's side of the entity rates the server tells it: the ticks an entity waits are refused in
 * ClientLevelTimeStopTickMixin, after stopped time, and the ticks it takes again in the same client tick run here.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelTimeFlowMixin {
	@Inject(method = "tickEntities", at = @At("HEAD"), require = 1)
	private void jojo_ripples$countEntityTick(CallbackInfo ci) {
		ClientEntityTimeFlow.beginLevelTick((ClientLevel) (Object) this);
	}

	@Inject(method = "tickNonPassenger", at = @At("TAIL"), require = 1)
	private void jojo_ripples$runFurtherEntityTicks(Entity entity, CallbackInfo ci) {
		ClientEntityTimeFlow.endTick(entity);
	}
}
