package rotp.core.api.creature;

/**
 * Who asks a mob to act, weakest first. Within a slot the strongest band wins, and the newest request within it; when
 * it ends, the one beneath takes over again. NATIVE is the mob's own goals and brain, which run whenever no request
 * holds the slot; FORCED is a stop of the mob's whole AI (MobAiPause, puppet control, stopped time), under which no
 * request does anything until it ends.
 */
public enum ControlBand {
	NATIVE,
	/** A follower's standing settings (follow, fight, pick up): under every order and a Stand's fighting. */
	ROUTINE,
	/** A Stand's fighting: approach and face the target. */
	STAND_COMBAT,
	/** A creature order. */
	ORDER,
	/** A lease over the mob (an ability that commands it outright). */
	LEASE,
	FORCED;

	public boolean outranks(ControlBand other) {
		return ordinal() > other.ordinal();
	}

	/** Whether requests may name this band ({@link MobControl#request}). */
	public boolean isRequestable() {
		return this == ROUTINE || this == STAND_COMBAT || this == ORDER || this == LEASE;
	}
}
