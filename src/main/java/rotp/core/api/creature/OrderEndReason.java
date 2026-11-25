package rotp.core.api.creature;

import java.util.Locale;

/** Why an order ended. */
public enum OrderEndReason {
	/** Its time ran out. */
	EXPIRED,
	/** Its issuer took it back, or Clear. */
	CANCELLED,
	/** A new order of its group took its place. */
	REPLACED,
	/** It did what it was for (arrived). */
	COMPLETED,
	/** Its target died, left, or stayed out of reach. */
	TARGET_LOST,
	/** Its target became the owner's or a friend. */
	TARGET_FRIENDLY,
	/** The creature is no longer its issuer's. */
	UNBONDED,
	/** The issuer may no longer give it (lost his Stand, the profile is gone). */
	ISSUER_LOST,
	/** No way leads where it was sent. */
	UNREACHABLE,
	/** A disguise was sprung by a foe passing by. */
	TRIGGERED,
	/** A disguise's hiding place is gone. */
	PLACE_LOST,
	/** A Stand nullification met the creature, and its issuer's Stand kept the order up. */
	NULLIFIED;

	public String translationKey() {
		return "jojo_ripples.order.end." + name().toLowerCase(Locale.ROOT);
	}
}
