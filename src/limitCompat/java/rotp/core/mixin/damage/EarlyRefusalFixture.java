package rotp.core.mixin.damage;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class EarlyRefusalFixture {
	@Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
	private void limitCompat$refuse(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
		if (((LivingEntity) (Object) this).getTags().contains("limit_compat_first") &&
				!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			((LivingEntity) (Object) this).removeTag("limit_compat_first");
			ci.setReturnValue(false);
		}
	}
}
