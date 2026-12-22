package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.damage.LimitBreakingHits;

@Pseudo
@Mixin(targets = "dev.xkmc.youkaishomecoming.content.entity.foundation.DamageClampEntity", remap = false)
abstract class YoukaiDamageClampMixin {
	// shouldIgnore asks about the causing entity before DamageRefactorEntity.hurt.
	@WrapMethod(method = "hurt", require = 0)
	private boolean jojo_ripples$youkaiHit(DamageSource source, float amount, Operation<Boolean> original) {
		return LimitBreakingHits.withStandVisibility(source, () -> original.call(source, amount));
	}

	@ModifyExpressionValue(method = "hurt", require = 0, at = @At(value = "INVOKE",
			target = "Ldev/xkmc/youkaishomecoming/content/entity/youkai/YoukaiFeatureSet;damageCoolDown()Z"))
	private boolean jojo_ripples$useCooldown(boolean enabled, DamageSource source, float amount) {
		return enabled && !LimitBreakingHits.active((LivingEntity) (Object) this, source);
	}

	@WrapOperation(method = "hurtFinal", require = 0, at = @At(value = "INVOKE",
			target = "Ldev/xkmc/youkaishomecoming/content/entity/foundation/DamageClampEntity;clampDamage(Lnet/minecraft/world/damagesource/DamageSource;F)F"))
	private float jojo_ripples$clamp(@Coerce Object self, DamageSource source, float amount, Operation<Float> original) {
		return LimitBreakingHits.active((LivingEntity) self, source) ? amount : original.call(self, source, amount);
	}
}
