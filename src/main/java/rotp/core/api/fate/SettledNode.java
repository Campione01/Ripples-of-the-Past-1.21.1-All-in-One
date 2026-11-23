package rotp.core.api.fate;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * One node of a set an add-on settles itself ({@link FateLedger#settled}): a result that was decided and not dealt.
 *
 * @param subject  whom it will befall; null for a scene node, which needs a {@link SceneHandler}
 * @param kind     one of {@link FateKinds}, or a kind the add-on registered
 * @param offset   ticks after the landing of the rewind the set is carried through
 * @param payload  the result, in the kind's own form
 * @param cause    what brings it about
 * @param takeClip whether the subject's last 20 ticks up to now are kept with the node, for the phantom of the one
 *                 who remembers; for a subject who is in memory now
 */
public record SettledNode(@Nullable UUID subject, ResourceLocation kind, int offset, CompoundTag payload,
		@Nullable FateCause cause, boolean takeClip) {

	public SettledNode {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(payload, "payload");
	}

	/** A death that will come due at the offset. */
	public static SettledNode death(UUID subject, int offset, @Nullable FateCause cause, boolean takeClip) {
		return new SettledNode(Objects.requireNonNull(subject, "subject"), FateKinds.DEATH, offset, new CompoundTag(), cause,
				takeClip);
	}

	/** An injury that leaves the subject at this health, if he has more by then. */
	public static SettledNode injury(UUID subject, int offset, float healthAfter, float maxHealth, @Nullable FateCause cause,
			boolean takeClip) {
		CompoundTag payload = new CompoundTag();
		payload.putFloat("HealthAfter", healthAfter);
		payload.putFloat("MaxHealth", maxHealth);
		return new SettledNode(Objects.requireNonNull(subject, "subject"), FateKinds.INJURY, offset, payload, cause, takeClip);
	}

	/**
	 * The first attack on the subject from the attacker in the window, of any form, is evaded once ({@link
	 * FateKinds#ATTACK_EVADED}).
	 *
	 * @param flight ticks a matched shot stays harmless to him; 0 for an attack that is no shot
	 */
	public static SettledNode evaded(UUID subject, int offset, UUID attacker, int window, int flight, @Nullable FateCause cause) {
		CompoundTag payload = new CompoundTag();
		payload.putUUID("Attacker", Objects.requireNonNull(attacker, "attacker"));
		payload.putInt(FateKinds.WINDOW, window);
		if (flight > 0) {
			payload.putInt("Flight", flight);
		}
		return new SettledNode(Objects.requireNonNull(subject, "subject"), FateKinds.ATTACK_EVADED, offset, payload, cause, false);
	}

	/**
	 * This death, carried by the attacker's own blow in the window ({@link FateKinds#CARRIED_BY}): his blow is lethal.
	 */
	public SettledNode carriedBy(UUID attacker, int window) {
		if (!kind.equals(FateKinds.DEATH)) {
			throw new IllegalArgumentException("only a death is carried without a cap: " + kind);
		}
		CompoundTag carried = payload.copy();
		carried.putUUID(FateKinds.CARRIED_BY, Objects.requireNonNull(attacker, "attacker"));
		carried.putInt(FateKinds.WINDOW, window);
		return new SettledNode(subject, kind, offset, carried, cause, takeClip);
	}

	/**
	 * This injury as a cap on the attacker's attack in the window ({@link FateKinds#CARRIED_DAMAGE}): that one attack deals
	 * at most {@code damage}, never more than it would deal by itself; with no attack nothing happens.
	 *
	 * @param damage the damage the attack dealt in the vision: the health it took
	 */
	public SettledNode carriedBy(UUID attacker, int window, float damage) {
		if (!kind.equals(FateKinds.INJURY)) {
			throw new IllegalArgumentException("only an injury is capped: " + kind);
		}
		CompoundTag carried = payload.copy();
		carried.putUUID(FateKinds.CARRIED_BY, Objects.requireNonNull(attacker, "attacker"));
		carried.putInt(FateKinds.WINDOW, window);
		carried.putFloat(FateKinds.CARRIED_DAMAGE, Math.max(0.0F, damage));
		return new SettledNode(subject, kind, offset, carried, cause, takeClip);
	}

	/** A node with no subject, of a kind that has a {@link SceneHandler}. */
	public static SettledNode scene(ResourceLocation kind, int offset, CompoundTag payload, @Nullable FateCause cause) {
		return new SettledNode(null, kind, offset, payload, cause, false);
	}
}
