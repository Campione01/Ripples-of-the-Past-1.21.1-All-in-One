package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import rotp.core.api.damage.LimitBreakingHits;

/** Ritual clones ask their master about the attacker and discard without calling super.hurt. */
@Pseudo
@Mixin(targets = "org.confluence.mod.common.entity.boss.LunaticCultistClone", remap = false)
abstract class ConfluenceCultistCloneMixin {
	@WrapMethod(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", require = 0)
	private boolean jojo_ripples$cloneHit(DamageSource source, float amount, Operation<Boolean> original) {
		return LimitBreakingHits.withStandVisibility(source, () -> original.call(source, amount));
	}
}
