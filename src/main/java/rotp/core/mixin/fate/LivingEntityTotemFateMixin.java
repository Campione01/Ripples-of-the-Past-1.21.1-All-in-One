package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.subsystems.fate.FateRuntime;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * A death that a fate's blow carries is one death: a totem does not undo it (fate's own death bypasses totems too), and
 * no totem is used up or shown for it.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityTotemFateMixin {

	@Inject(method = "checkTotemDeathProtection", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$fatedDeathKeepsNoTotem(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
		if (FateRuntime.guarding && FateRuntime.carriesDeath((LivingEntity) (Object) this)) {
			cir.setReturnValue(false);
		}
	}
}
