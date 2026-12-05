package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;

import rotp.core.api.time.EntityTimeRates;

@Mixin(Leashable.class)
public interface LeashablePersonalTimeMixin {
	@Inject(method = "setLeashedTo(Lnet/minecraft/world/entity/Entity;Z)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$denyPersonalStopLeash(Entity holder, boolean broadcast, CallbackInfo ci) {
		if (EntityTimeRates.isPersonallyFrozen((Entity) this) || EntityTimeRates.isPersonallyFrozen(holder)) ci.cancel();
	}
}
