package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.core.subsystems.mobcontrol.MobStandAIState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * What a mob Stand AI (an add-on's press goal: Stand-Bearing Creatures') asks of the mob at its own think, so that other
 * code steers it without a scan or a tick of its own. Each setting is the mob's, under its setter's key (none is
 * saved: a setter sets it again when the mob is loaded):
 * <ul>
 * <li>{@link #setUse}: whether its Stands may be summoned and pressed at all (DENY over ALLOW over PASS); under DENY
 * the AI puts them away and nothing else is asked;</li>
 * <li>{@link #setCombat}: STAND_ONLY, its Stands fight but the mob itself is never moved or turned
 * (StandCombatControl#engage answers NATIVE and asks for no MOVE or LOOK), so its own AI keeps every choice;</li>
 * <li>{@link #setTargetSupplier}: whom its Stands fight, asked before {@code mob.getTarget()} and never written into
 * its target or its brain;</li>
 * <li>{@link #setCombatMove}: a move of the setter's own, offered the target before the AI picks a press, which may take
 * the turn (its action runs, the presses wait while it {@linkplain CombatMove#busy reports busy}).</li>
 * </ul>
 * The AI calls {@link #think} where it picks a press, {@link #target} for whom it fights and {@link #busy} before each
 * press; under DENY it asks nothing else (a Stand's own tactic of the AI's included). Server only.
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
		/** Under DENY: put the Stands away, press nothing. */
		DENIED,
		/** A move holds the turn: press nothing now. */
		BUSY,
		/** Go on and pick a press. */
		PRESS
	}

	/** A move of an add-on's for one mob (Maid in Heaven: her Whitesnake takes an enemy's disc). */
	public interface CombatMove {
		/** Offered the target its Stand AI fights, before it picks a press; true to take this turn. */
		boolean claim(Mob mob, LivingEntity target);

		/** Whether the action it took the turn for still runs; the presses wait while it does. */
		default boolean busy(Mob mob) {
			return false;
		}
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
		Map<ResourceLocation, Combat> combats = MobStandAIState.get(mob).combats();
		if (combat == Combat.PASS) {
			combats.remove(owner);
		}
		else {
			combats.put(owner, combat);
		}
	}

	/** Whether a setter keeps the mob itself out of its Stands' fight (StandCombatControl never moves or turns it). */
	public static boolean standOnly(Mob mob) {
		MobStandAIState state = MobStandAIState.existing(mob);
		return state != null && state.combats().containsValue(Combat.STAND_ONLY);
	}

	/** Sets (null: takes back) whom the mob's Stands fight, asked before its own target. */
	public static void setTargetSupplier(Mob mob, ResourceLocation owner, @Nullable Function<Mob, LivingEntity> supplier) {
		Objects.requireNonNull(owner, "owner");
		Map<ResourceLocation, Function<Mob, LivingEntity>> targets = MobStandAIState.get(mob).targets();
		if (supplier == null) {
			targets.remove(owner);
		}
		else {
			targets.put(owner, supplier);
		}
	}

	/** Whom the mob's Stands fight: the first living target a supplier gives, else the mob's own. */
	@Nullable
	public static LivingEntity target(Mob mob) {
		MobStandAIState state = MobStandAIState.existing(mob);
		if (state != null) {
			for (Function<Mob, LivingEntity> supplier : state.targets().values()) {
				LivingEntity target = supplier.apply(mob);
				if (target != null && target.isAlive()) {
					return target;
				}
			}
		}
		return mob.getTarget();
	}

	/** Sets (null: takes back) the setter's move for this mob. */
	public static void setCombatMove(Mob mob, ResourceLocation owner, @Nullable CombatMove move) {
		Objects.requireNonNull(owner, "owner");
		Map<ResourceLocation, CombatMove> moves = MobStandAIState.get(mob).moves();
		if (move == null) {
			moves.remove(owner);
		}
		else {
			moves.put(owner, move);
		}
	}

	/** Takes back every setting of this setter on the mob. */
	public static void clear(Mob mob, ResourceLocation owner) {
		MobStandAIState state = MobStandAIState.existing(mob);
		if (state != null) {
			state.clear(owner);
		}
	}

	/**
	 * The Stand AI's think, where it would pick a press for the mob: DENIED under a DENY policy (nothing
	 * else is asked, and the AI asks nothing of its own either: no tactic); BUSY while what took the turn before still
	 * runs, or when a move of the mob's (offered the target) takes it now; else PRESS, and the AI goes on with its own
	 * choices.
	 */
	public static Think think(Mob mob, @Nullable LivingEntity target) {
		if (use(mob) == Use.DENY) {
			MobStandAIState state = MobStandAIState.existing(mob);
			if (state != null) {
				state.claimedBy(null);
			}
			return Think.DENIED;
		}
		MobStandAIState state = MobStandAIState.existing(mob);
		if (state != null && state.busy(mob)) {
			return Think.BUSY;
		}
		if (target != null && state != null) {
			for (CombatMove move : state.moves().values()) {
				if (move.claim(mob, target)) {
					state.claimedBy(move::busy);
					return Think.BUSY;
				}
			}
		}
		return Think.PRESS;
	}

	/** Whether a move that took the turn still runs (the presses wait); false under DENY. */
	public static boolean busy(Mob mob) {
		MobStandAIState state = MobStandAIState.existing(mob);
		return state != null && use(mob) != Use.DENY && state.busy(mob);
	}
}
