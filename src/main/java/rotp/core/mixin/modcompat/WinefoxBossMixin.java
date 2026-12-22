package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.damage.LimitBreakingHits;

/** Applied together with {@link WinefoxHealthMixin} or not at all: see the guard in the mixin plugin. */
@Pseudo
@Mixin(targets = "com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.MagicalWinefoxBossEntity", remap = false)
abstract class WinefoxBossMixin implements LimitBreakingHits.CombatHistory {
	@Shadow public abstract boolean isPhaseTwo();
	@Shadow public abstract boolean isTransitioning();

	@Override
	public boolean jojo_ripples$changingPhase() {
		return isTransitioning();
	}

	@Override
	public boolean jojo_ripples$phaseToCome() {
		return !isPhaseTwo();
	}

	@ModifyExpressionValue(method = "hurtGuarded(Lnet/minecraft/world/damagesource/DamageSource;F)Z", require = 0, at = @At(value = "INVOKE",
			target = "Lcom/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/WinefoxBossHealthController;wouldBlockHitInterval(Lcom/github/yimeng261/maidspell/compat/irons_spellbooks/entity/winefox/MagicalWinefoxBossEntity;)Z"))
	private boolean jojo_ripples$betweenHits(boolean blocked, DamageSource source, float amount) {
		return blocked && !LimitBreakingHits.breaksRefusal((LivingEntity) (Object) this, source);
	}
}
