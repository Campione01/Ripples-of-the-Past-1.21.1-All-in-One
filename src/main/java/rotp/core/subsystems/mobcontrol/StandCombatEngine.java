package rotp.core.subsystems.mobcontrol;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.Bond;
import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.Directive;
import rotp.core.api.creature.LookDirective;
import rotp.core.api.creature.MobCombatStyle;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.creature.StandCombatControl.Decision;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.stand.StandUserSize;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.PowerClass;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

@ApiStatus.Internal
public final class StandCombatEngine {
	public static final ResourceLocation KEY = JojoMod.resLoc("stand_combat");
	private static final int FORGET_AFTER_TICKS = 40;
	private static final double APPROACH_SPEED = 1.2D;
	private static final double RETREAT_NEAR = 2.0D;
	private static final double RETREAT_FAR = 4.0D;

	private StandCombatEngine() {}

	public static Decision engage(Mob mob, LivingEntity target, boolean longRangeStand, boolean standUsable) {
		try (var scope = PowerAbilityScope.open(mob, PowerClass.STAND, KEY, mob)) {
			return engageScoped(mob, target, longRangeStand, standUsable);
		}
	}

	private static Decision engageScoped(Mob mob, LivingEntity target, boolean longRangeStand, boolean standUsable) {
		MobControlState state = MobControlState.get(mob);
		StandCombatState combat = state.standCombat;
		int now = mob.tickCount;
		combat.lastCall = now;
		// its Stands fight, the mob keeps its own AI (a maid at her job): never moved, turned or sent back
		if (MobStandAI.standOnly(mob)) {
			combat.releaseAll();
			return Decision.NATIVE;
		}
		float health = mob.getMaxHealth() > 0.0F ? mob.getHealth() / mob.getMaxHealth() : 0.0F;
		boolean wanted = combat.engaged ? health >= StandCombatControl.RETREAT_HEALTH
				: health >= StandCombatControl.ENGAGE_HEALTH;
		if (wanted != combat.engaged && (combat.lastSwitch == Integer.MIN_VALUE
				|| now - combat.lastSwitch >= StandCombatControl.DWELL_TICKS)) {
			combat.engaged = wanted;
			combat.lastSwitch = now;
		}
		if (!combat.engaged) {
			combat.releaseApproach();
			retreat(mob, state, combat);
			return Decision.RETREAT;
		}
		combat.releaseRetreat();
		MobCombatStyle style = state.combatStyle();
		boolean approach = !longRangeStand
				&& (style == MobCombatStyle.NO_NATIVE_ATTACK || style == MobCombatStyle.RANGED_NATIVE && standUsable);
		boolean face = !approach && longRangeStand && style != MobCombatStyle.MELEE_NATIVE;
		if (approach) {
			combat.approach = hold(mob, combat.approach, ControlSlot.MOVE, MoveDirective.follow(target, APPROACH_SPEED,
					StandCombatControl.approachStopDistance(mob), StandCombatControl.approachDistance(mob)));
			combat.look = hold(mob, combat.look, ControlSlot.LOOK, LookDirective.at(target));
			return Decision.APPROACH;
		}
		if (face) {
			if (combat.approach != null) {
				combat.approach.release();
				combat.approach = null;
			}
			combat.look = hold(mob, combat.look, ControlSlot.LOOK, LookDirective.at(target));
			return Decision.FACE;
		}
		combat.releaseApproach();
		return Decision.NATIVE;
	}

	public static void disengage(Mob mob) {
		MobControlState state = MobControlState.existing(mob);
		if (state != null) {
			state.standCombat.releaseAll();
			if (state.standCombat.engaged) {
				state.standCombat.engaged = false;
				state.standCombat.lastSwitch = mob.tickCount;
			}
		}
	}

	public static boolean isEngaged(Mob mob) {
		MobControlState state = MobControlState.existing(mob);
		return state != null && state.standCombat.engaged;
	}

	public static void resetForModeChange(Mob mob) {
		MobControlState state = MobControlState.existing(mob);
		if (state != null) {
			StandCombatState combat = state.standCombat;
			combat.releaseAll();
			combat.engaged = false;
			combat.lastSwitch = Integer.MIN_VALUE;
			combat.lastCall = Integer.MIN_VALUE;
		}
	}

	/** A Stand AI that stopped asking lets go of the mob. */
	static void afterTick(Mob mob, MobControlState state) {
		StandCombatState combat = state.standCombat;
		if ((combat.approach != null || combat.look != null || combat.retreat != null)
				&& mob.tickCount - combat.lastCall > FORGET_AFTER_TICKS) {
			combat.releaseAll();
		}
	}

	// a bonded creature falls back to its owner; prey runs as its kind does
	private static void retreat(Mob mob, MobControlState state, StandCombatState combat) {
		Bond bond = CreatureBonds.bondOf(mob);
		LivingEntity owner = bond != null && mob.level() instanceof ServerLevel level
				? CreatureBonds.ownerEntity(level, bond.owner()) : null;
		if (owner == null || owner.level() != mob.level()) {
			combat.releaseRetreat();
			return;
		}
		double reachScale = StandUserSize.stand(mob).reachScale();
		combat.retreat = hold(mob, combat.retreat, ControlSlot.MOVE,
				MoveDirective.follow(owner, APPROACH_SPEED, RETREAT_NEAR * reachScale, RETREAT_FAR * reachScale));
	}

	private static ControlHandle hold(Mob mob, @javax.annotation.Nullable ControlHandle handle, ControlSlot slot,
			Directive directive) {
		if (handle != null && handle.isLive()) {
			if (!sameAim(handle.directive(), directive)) {
				handle.update(directive);
			}
			return handle;
		}
		MobControlState state = MobControlState.get(mob);
		return state.add(slot, ControlBand.STAND_COMBAT, directive, KEY);
	}

	private static boolean sameAim(Directive held, Directive asked) {
		if (held instanceof MoveDirective heldMove && asked instanceof MoveDirective askedMove) {
			return heldMove.entity() != null && heldMove.entity() == askedMove.entity()
					&& heldMove.near() == askedMove.near() && heldMove.far() == askedMove.far();
		}
		if (held instanceof LookDirective heldLook && asked instanceof LookDirective askedLook) {
			return heldLook.entity() != null && heldLook.entity() == askedLook.entity();
		}
		return false;
	}
}
