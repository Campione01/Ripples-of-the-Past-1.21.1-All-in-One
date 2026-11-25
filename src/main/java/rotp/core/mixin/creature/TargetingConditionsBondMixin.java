package rotp.core.mixin.creature;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureDisguise;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

/**
 * Friend and foe where vanilla picks targets: every target goal and brain sensor asks TargetingConditions, so a bonded
 * creature never picks its owner or a friend (nor, in the Defensive or Passive stance, what the stance refuses), and
 * nobody picks a creature hiding in a disguise.
 */
@Mixin(TargetingConditions.class)
public abstract class TargetingConditionsBondMixin {
	@Shadow @Final private boolean isCombat;

	@Inject(method = "test", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$bondedTargeting(@Nullable LivingEntity attacker, LivingEntity target,
			CallbackInfoReturnable<Boolean> cir) {
		if (!isCombat || target.level().isClientSide()) {
			return;
		}
		if (CreatureDisguise.isDisguised(target)
				|| attacker instanceof Mob creature && attacker != target && CreatureBonds.refusesTarget(creature, target)) {
			cir.setReturnValue(false);
		}
	}
}
