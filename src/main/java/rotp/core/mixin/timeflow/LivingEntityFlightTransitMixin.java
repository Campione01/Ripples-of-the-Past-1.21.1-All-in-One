package rotp.core.mixin.timeflow;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.core.api.control.PlayerFlightTransit;

@Mixin(LivingEntity.class)
public abstract class LivingEntityFlightTransitMixin {
	@Inject(method = "kill", at = @At("HEAD"))
	private void jojo_ripples$leaveFlightForForcedDeath(CallbackInfo ci) {
		PlayerFlightTransit.forceDeath((LivingEntity) (Object) this);
	}
}
