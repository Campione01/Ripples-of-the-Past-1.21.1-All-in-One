package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.subsystems.mobcontrol.MobStandAIState;
import rotp.core.subsystems.mobcontrol.MobStandAIState.TargetSupplier;
import rotp.core.subsystems.mobcontrol.StandCombatEngine;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * What a mob Stand AI (an add-on's press goal: Stand-Bearing Creatures') asks of the mob at its own think, so that other
 * code steers it without a scan or a tick of its own. Each setting is the mob's, under its setter's key (none is
 * saved: a setter sets it again when the mob is loaded):
 * <ul>
 * <li>{@link #setUse}: whether its Stands may be summoned and pressed at all (DENY over ALLOW over PASS); under DENY
 * the AI puts them away and asks nothing else, a Stand's own tactic of the AI's included;</li>
 * <li>{@link #setCombat}: STAND_ONLY, its Stands fight but the mob itself is never moved or turned
 * (StandCombatControl#engage answers NATIVE and asks for no MOVE or LOOK), so its own AI keeps every choice;</li>
 * <li>{@link #setTargetSupplier}: whom its Stands fight, asked before {@code mob.getTarget()} and never written into
 * its target or its brain. {@link #setTargetOverride} also suppresses the native fallback.</li>
 * </ul>
 * The AI calls {@link #think} where it picks a press and {@link #target} for whom it fights. Server only.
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
		/** Its Stands fight; the mob is never moved or turned for it. */
		STAND_ONLY,
		PASS
	}

	public enum Think {
		/** Under DENY: put the Stands away, press nothing, ask nothing else. */
		DENIED,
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

	/** The Stand AI's think, where it would pick a press for the mob: DENIED under a DENY policy, else PRESS. */
	public static Think think(Mob mob) {
		return use(mob) == Use.DENY ? Think.DENIED : Think.PRESS;
	}
}
