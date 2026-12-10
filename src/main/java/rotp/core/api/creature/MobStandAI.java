package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.mobcontrol.MobStandAIState;
import rotp.core.subsystems.mobcontrol.MobStandAIState.TargetSupplier;
import rotp.core.subsystems.mobcontrol.StandCombatEngine;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;

/**
 * What a mob Stand AI (an add-on's press goal: Stand-Bearing Creatures') asks of the mob at its own think, so that other
 * code steers it without a scan or a tick of its own. Each setting is the mob's, under its setter's key (none is
 * saved: a setter sets it again when the mob is loaded):
 * <ul>
 * <li>{@link #setUse}: whether its Stands may be summoned and pressed at all (DENY over ALLOW over PASS); under DENY
 * the AI puts them away and asks nothing else, a Stand's own tactic of the AI's included;</li>
 * <li>{@link #setCombat}: STAND_ONLY, its Stands fight but the mob itself is never moved or turned
 * (StandCombatControl#engage answers NATIVE and asks for no MOVE or LOOK), so its own AI keeps every choice; its
 * Stands aim on their own at its {@link #target}, stand toward it and strike only what {@link #mayStandStrike}
 * allows;</li>
 * <li>{@link #setTargetSupplier}: whom its Stands fight, asked before {@code mob.getTarget()} and never written into
 * its target or its brain. {@link #setTargetOverride} also suppresses the native fallback.</li>
 * </ul>
 * The AI calls {@link #think} where it picks a press, {@link #target} for whom it fights and {@link #maySummon} before
 * it summons. Server only.
 */
public final class MobStandAI {
	public enum Use {
		/** Never summon or press its Stands; summoned ones are put away. */
		DENY,
		/** Its Stands may be used (where the AI would leave them, e.g. a creature of someone's). */
		ALLOW,
		/** No opinion. */
		PASS
	}

	public enum Combat {
		/** Its Stands fight, aimed at its target on their own; the mob is never moved or turned for it. */
		STAND_ONLY,
		PASS
	}

	public enum Think {
		/** Under DENY: put the Stands away, press nothing, ask nothing else. */
		DENIED,
		/**
		 * The mob cannot use its Stand now ({@link #canUseStand}): summon, press and put away nothing, leave a summoned
		 * Stand as it is, ask nothing else, a Stand's own tactic of the AI's included.
		 */
		HELD,
		/** Go on: the AI's own tactic, then its pick. */
		PRESS
	}

	private MobStandAI() {}

	/** Sets (PASS: takes back) the setter's use policy for the mob's Stands. */
	public static void setUse(Mob mob, ResourceLocation owner, Use use) {
		Objects.requireNonNull(owner, "owner");
		Map<ResourceLocation, Use> uses = MobStandAIState.get(mob).uses();
		if (use == Use.PASS) {
			uses.remove(owner);
		}
		else {
			uses.put(owner, use);
		}
	}

	/** DENY when any setter denies, else ALLOW when any allows, else PASS. */
	public static Use use(Mob mob) {
		MobStandAIState state = MobStandAIState.existing(mob);
		if (state == null || state.uses().isEmpty()) {
			return Use.PASS;
		}
		return state.uses().containsValue(Use.DENY) ? Use.DENY : Use.ALLOW;
	}

	public static void setCombat(Mob mob, ResourceLocation owner, Combat combat) {
		Objects.requireNonNull(owner, "owner");
		boolean before = standOnly(mob);
		Map<ResourceLocation, Combat> combats = MobStandAIState.get(mob).combats();
		if (combat == Combat.PASS) {
			combats.remove(owner);
		}
		else {
			combats.put(owner, combat);
		}
		resetChangedCombat(mob, before);
	}

	/** Whether a setter keeps the mob itself out of its Stands' fight (StandCombatControl never moves or turns it). */
	public static boolean standOnly(Mob mob) {
		MobStandAIState state = MobStandAIState.existing(mob);
		return state != null && state.combats().containsValue(Combat.STAND_ONLY);
	}

	/** Sets (null: takes back) whom the mob's Stands fight, asked before its own target. */
	public static void setTargetSupplier(Mob mob, ResourceLocation owner, @Nullable Function<Mob, LivingEntity> supplier) {
		setTargetSupplier(mob, owner, supplier, true);
	}

	/**
	 * Sets a Stand target supplier that also suppresses the mob's own target as a fallback.
	 * Other registered suppliers can still give a valid target. Passing null removes this owner's setting.
	 */
	public static void setTargetOverride(Mob mob, ResourceLocation owner, @Nullable Function<Mob, LivingEntity> supplier) {
		setTargetSupplier(mob, owner, supplier, false);
	}

	private static void setTargetSupplier(Mob mob, ResourceLocation owner, @Nullable Function<Mob, LivingEntity> supplier,
			boolean useNativeFallback) {
		Objects.requireNonNull(owner, "owner");
		Map<ResourceLocation, TargetSupplier> targets = MobStandAIState.get(mob).targets();
		if (supplier == null) {
			targets.remove(owner);
		}
		else {
			targets.put(owner, new TargetSupplier(supplier, useNativeFallback));
		}
	}

	/** Whom the mob's Stands fight: the first valid supplied target, else the mob's own if fallback is allowed. */
	@Nullable
	public static LivingEntity target(Mob mob) {
		MobStandAIState state = MobStandAIState.existing(mob);
		boolean useNativeFallback = true;
		if (state != null) {
			for (TargetSupplier supplier : state.targets().values()) {
				LivingEntity target = supplier.select().apply(mob);
				if (target != null && target != mob && !target.isRemoved() && target.isAlive() && target.level() == mob.level()) {
					return target;
				}
				useNativeFallback &= supplier.useNativeFallback();
			}
		}
		return useNativeFallback ? mob.getTarget() : null;
	}

	/** Takes back every setting of this setter on the mob. */
	public static void clear(Mob mob, ResourceLocation owner) {
		MobStandAIState state = MobStandAIState.existing(mob);
		if (state != null) {
			boolean before = standOnly(mob);
			state.clear(owner);
			resetChangedCombat(mob, before);
		}
	}

	private static void resetChangedCombat(Mob mob, boolean before) {
		if (before != standOnly(mob)) {
			StandCombatEngine.resetForModeChange(mob);
		}
	}

	/**
	 * The Stand AI's think, where it would pick a press for the mob: DENIED under a DENY policy, else HELD while the mob
	 * cannot use its Stand ({@link #canUseStand}), else PRESS.
	 */
	public static Think think(Mob mob) {
		if (use(mob) == Use.DENY) {
			return Think.DENIED;
		}
		return canUseStand(mob) ? Think.PRESS : Think.HELD;
	}

	/**
	 * Whether the mob may act with its Stand at all now: it is not stunned, and its Stand, if it has one, could be
	 * summoned as {@link #maySummon} judges (a summoned one too: a blocker that refuses the summon key, as a D4C vessel's
	 * unconsciousness does, stands for a user who cannot use his Stand).
	 */
	public static boolean canUseStand(Mob mob) {
		if (ModStatusEffects.isStunned(mob)) {
			return false;
		}
		StandPower power = StandPower.get(mob);
		return power == null || !power.hasPower() || summonAllowed(mob, power);
	}

	/**
	 * Whether a mob's Stand AI, or other code acting for the mob, may summon this Stand of the mob's (its own, or one in
	 * a slot of StandSlots) now, by the judgement of a player's summon key: its power can be used, no
	 * StandSummonCommandBlockers blocker refuses the summon, and the mob is not stunned. A stunned mob's AI does not run,
	 * but a stun given again only every so often lapses between two.
	 */
	public static boolean maySummon(Mob mob, @Nullable StandPower power) {
		return power != null && power.hasPower() && !ModStatusEffects.isStunned(mob) && summonAllowed(mob, power);
	}

	private static boolean summonAllowed(Mob mob, StandPower power) {
		return power.canUsePower() && !mob.level().isClientSide()
				&& !StandSummonCommandBlockers.isRefused(mob, power, true);
	}

	/**
	 * Whether the Stands of a Stand-only mob ({@link #standOnly}), which aim on their own at its AI's target
	 * (StandEntity#isAimedByMobAI), may strike the being, a Stand standing for its user: the AI's target, a being
	 * HOSTILE to the mob's bond (it fought the mob, its owner or a friend lately, is its owner's fight, or is a monster
	 * after them; CreatureBonds#relation), and any other monster that is no friend. Never its owner or his friends, a
	 * player who never fought them, a creature of a player its owner may not harm (CreatureBonds#isProtectedCreature,
	 * which with PvP off lets them fight back one that hurt them), even its target, nor a neutral being such as an animal
	 * or a villager, whatever the blow. A client, where every
	 * relation is NEUTRAL, lets only monsters be struck.
	 */
	public static boolean mayStandStrike(Mob mob, LivingEntity being) {
		LivingEntity user = being instanceof StandEntity stand && stand.getUser() != null ? stand.getUser() : being;
		if (CreatureBonds.isProtectedCreature(mob, user)) {
			return false;
		}
		LivingEntity target = target(mob);
		if (target != null && (being == target || user == target)) {
			return true;
		}
		Relation relation = CreatureBonds.relation(mob, user);
		return relation == Relation.HOSTILE || user instanceof Enemy && !relation.isFriendly();
	}
}
