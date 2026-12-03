package rotp.core.mixin.client.timestop;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.client.timeflow.ClientEntityTimeFlow;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

@Mixin(ClientLevel.class)
public class ClientLevelTimeStopTickMixin {

	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$cancelClientEntityTickInTimeStop(Entity entity, CallbackInfo ci) {
		// after stopped time, which an entity's own time rate never overrides
		if (TimeStopState.shouldFreezeClientEntity(entity) || !ClientEntityTimeFlow.beginTick(entity)) {
			ci.cancel();
		}
	}
}
