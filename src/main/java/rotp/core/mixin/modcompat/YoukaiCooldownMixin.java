package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.damage.LimitBreakingHits;

@Pseudo
@Mixin(targets = "dev.xkmc.youkaishomecoming.content.entity.foundation.DamageClampEntity", remap = false)
abstract class YoukaiCooldownMixin {
	@ModifyExpressionValue(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", require = 0, at = @At(value = "INVOKE",
			target = "Ldev/xkmc/youkaishomecoming/content/entity/youkai/YoukaiFeatureSet;damageCoolDown()Z"))
	private boolean jojo_ripples$useCooldown(boolean enabled, DamageSource source, float amount) {
		return enabled && !LimitBreakingHits.active((LivingEntity) (Object) this, source);
	}
}
