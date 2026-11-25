package rotp.core.subsystems.mobcontrol;

import rotp.core.api.creature.MobCombatStyle;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.RangedAttackMob;

final class MobCombatClassifier {
	private MobCombatClassifier() {}

	static MobCombatStyle classify(Mob mob) {
		if (mob instanceof RangedAttackMob || mob instanceof CrossbowAttackMob) {
			return MobCombatStyle.RANGED_NATIVE;
		}
		boolean melee = false;
		for (WrappedGoal wrapped : mob.goalSelector.getAvailableGoals()) {
			Goal goal = wrapped.getGoal();
			if (goal instanceof RangedAttackGoal || goal instanceof RangedBowAttackGoal<?>
					|| goal instanceof RangedCrossbowAttackGoal<?>) {
				return MobCombatStyle.RANGED_NATIVE;
			}
			if (goal instanceof MeleeAttackGoal || goal instanceof LeapAtTargetGoal) {
				melee = true;
			}
		}
		if (melee || mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			return MobCombatStyle.MELEE_NATIVE;
		}
		return MobCombatStyle.NO_NATIVE_ATTACK;
	}
}
