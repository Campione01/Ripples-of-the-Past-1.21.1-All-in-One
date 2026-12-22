package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.damage.LimitBreakingHits;

/** The Winefox books her health herself. Her cap and all her other cuts lie between the interval check and restore. */
@Pseudo
@Mixin(targets = "com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.WinefoxBossHealthController", remap = false)
abstract class WinefoxHealthMixin {
	@ModifyExpressionValue(method = "write(Lcom/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/MagicalWinefoxBossEntity;F)V", require = 0, at = @At(value = "INVOKE",
			target = "Lcom/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/WinefoxBossHealthController;isWithinHitInterval(Lcom/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/MagicalWinefoxBossEntity;)Z"))
	private static boolean jojo_ripples$betweenHits(boolean within, @Coerce Object boss, float requested) {
		return within && !LimitBreakingHits.breaksBooking((LivingEntity) boss);
	}

	@WrapOperation(method = "write(Lcom/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/MagicalWinefoxBossEntity;F)V", require = 0, at = @At(value = "INVOKE",
			target = "Lcom/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/WinefoxBossHealthController;restore(Lcom/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/MagicalWinefoxBossEntity;FFLcom/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/WinefoxBossHealthController$Cause;)V"))
	private static void jojo_ripples$bookTheHit(@Coerce Object boss, float health, float previous, @Coerce Object cause,
			Operation<Void> original, @Local(argsOnly = true) float requested) {
		original.call(boss, LimitBreakingHits.booked((LivingEntity) boss, requested, health), previous, cause);
	}
}
