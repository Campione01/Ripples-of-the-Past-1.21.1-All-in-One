package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.damagesource.DamageSource;
import rotp.core.api.damage.LimitBreakingHits;

@Pseudo
@Mixin(targets = "dev.xkmc.youkaishomecoming.content.entity.foundation.DamageClampEntity", remap = false)
abstract class YoukaiStandHitMixin {
	// shouldIgnore asks about the causing entity before DamageRefactorEntity.hurt.
	@WrapMethod(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", require = 0)
	private boolean jojo_ripples$youkaiHit(DamageSource source, float amount, Operation<Boolean> original) {
		return LimitBreakingHits.withStandVisibility(source, () -> original.call(source, amount));
	}
}
