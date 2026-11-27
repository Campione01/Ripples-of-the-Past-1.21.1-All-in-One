package rotp.core.mixin.statuseffect;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.effect.MobEffectInstance;
import rotp.core.subsystems.nullification.StandStatusOrigins;

@Mixin(MobEffectInstance.class)
public abstract class MobEffectInstanceOriginsMixin {
	@Inject(method = "tickDownDuration", at = @At("RETURN"))
	private void jojo_ripples$tickDownStandEffectOrigins(CallbackInfoReturnable<Integer> cir) {
		StandStatusOrigins.tickDown((MobEffectInstance) (Object) this);
	}
}
