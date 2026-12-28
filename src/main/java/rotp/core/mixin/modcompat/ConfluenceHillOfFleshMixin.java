package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import rotp.core.api.damage.LimitBreakingHits;

/** HillOfFlesh calls BaseBoss.canAttack before reaching the common living damage entry. */
@Pseudo
@Mixin(targets = "org.confluence.mod.common.entity.boss.HillOfFlesh", remap = false)
abstract class ConfluenceHillOfFleshMixin {
	@WrapMethod(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", require = 0)
	private boolean jojo_ripples$hillHit(DamageSource source, float amount, Operation<Boolean> original) {
		return LimitBreakingHits.withStandVisibility(source, () -> original.call(source, amount));
	}
}
