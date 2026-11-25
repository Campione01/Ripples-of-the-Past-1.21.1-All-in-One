package rotp.core.api.creature;

import java.util.Objects;

import javax.annotation.Nullable;

import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;

/**
 * One controller per slot of a mob (target, movement, look), so that no two pieces of code drive the same mob at once:
 * a request names its slot and its band, the strongest band wins (the newest request within it), and when it is
 * released the one beneath takes over again. The core runs the winner through goals of its own at priority -1 (and
 * through the brain's memories for brain-driven mobs), so the mob's own goals that need the slot wait while it lives and
 * come back after. With no request, the mob's own goals and brain act as always.
 * <p>
 * Server only. A request made from inside the mob's own AI step takes effect from its next tick.
 */
public final class MobControl {
	private MobControl() {}

	/**
	 * Asks for a slot.
	 *
	 * @param band ROUTINE, STAND_COMBAT, ORDER or LEASE
	 * @param key  who asks, for {@link #releaseAll}
	 */
	public static ControlHandle request(Mob mob, ControlSlot slot, ControlBand band, Directive directive,
			ResourceLocation key) {
		Objects.requireNonNull(mob, "mob");
		Objects.requireNonNull(slot, "slot");
		Objects.requireNonNull(band, "band");
		Objects.requireNonNull(directive, "directive");
		Objects.requireNonNull(key, "key");
		if (!band.isRequestable()) {
			throw new IllegalArgumentException("A request cannot take the band " + band);
		}
		if (directive.slot() != slot) {
			throw new IllegalArgumentException("A " + directive.slot() + " directive asked for the " + slot + " slot");
		}
		if (mob.level().isClientSide()) {
			throw new IllegalStateException("MobControl is server only");
		}
		return MobControlState.get(mob).add(slot, band, directive, key);
	}

	/**
	 * Puts the core's goals on the mob now (they are put on at the first request otherwise). Call it outside of the
	 * mob's own AI step.
	 */
	public static void ensureInstalled(Mob mob) {
		if (!mob.level().isClientSide()) {
			MobControlState.get(mob).install();
		}
	}

	public static boolean isInstalled(Mob mob) {
		MobControlState state = MobControlState.existing(mob);
		return state != null && state.isInstalled();
	}

	/** The directive driving the slot now, null when the mob's own AI has it. */
	@Nullable
	public static Directive current(Mob mob, ControlSlot slot) {
		MobControlState state = MobControlState.existing(mob);
		ControlHandle winner = state != null ? state.winner(slot) : null;
		return winner != null ? winner.directive() : null;
	}

	/** The band driving the slot now, NATIVE when no request holds it. */
	public static ControlBand currentBand(Mob mob, ControlSlot slot) {
		MobControlState state = MobControlState.existing(mob);
		ControlHandle winner = state != null ? state.winner(slot) : null;
		return winner != null ? winner.band() : ControlBand.NATIVE;
	}

	/** Releases every request this key holds on the mob. */
	public static void releaseAll(Mob mob, ResourceLocation key) {
		MobControlState state = MobControlState.existing(mob);
		if (state != null) {
			state.releaseAll(key);
		}
	}
}
