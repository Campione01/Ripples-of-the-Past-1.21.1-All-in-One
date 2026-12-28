package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Keep the boss's player and retaliation rules. Only substitute the subject of the eligibility check. */
@Pseudo
@Mixin(targets = "org.confluence.mod.common.entity.boss.BaseBoss", remap = false)
abstract class ConfluenceBossMixin {
	@ModifyVariable(method = "canAttack(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"),
			argsOnly = true, ordinal = 0, require = 0)
	private LivingEntity jojo_ripples$checkAttackingUser(LivingEntity target) {
		if (target instanceof StandEntity stand) {
			LivingEntity user = LimitBreakingHits.attackingUser(stand);
			if (user != null) return user;
		}
		return target;
	}
}
