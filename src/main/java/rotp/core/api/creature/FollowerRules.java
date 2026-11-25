package rotp.core.api.creature;

/**
 * A profile's numbers for its followers' standing settings (CommanderProfile.Builder#followerRules): which settings its
 * owner may switch on, and how far they reach. The settings act under every order and only while the creature is
 * bonded.
 *
 * @param follow       whether its owner may set it to follow him
 * @param fight        whether its owner may set it to FIGHT: take on his foes near him
 * @param pickup       whether its owner may set it to PICKUP: gather drops into its backpack (a creature with one)
 * @param followNear   following, it stops this near its owner (blocks)
 * @param followFar    following, it sets off when farther (blocks)
 * @param fightRadius  in FIGHT, how near its owner a foe must be (blocks)
 * @param pickupRadius in PICKUP, how far from it a drop may lie (blocks, at most 16)
 */
public record FollowerRules(boolean follow, boolean fight, boolean pickup, double followNear, double followFar,
		double fightRadius, double pickupRadius) {
	public static final double MAX_PICKUP_RADIUS = 16.0D;
	/** Every setting, at the core's numbers. */
	public static final FollowerRules DEFAULT = new FollowerRules(true, true, true, 3.0D, 6.0D, 12.0D, 8.0D);
	/** None: its creatures take orders only (Gold Experience: every order of its has a time). */
	public static final FollowerRules NONE = new FollowerRules(false, false, false, 3.0D, 6.0D, 12.0D, 8.0D);

	public FollowerRules {
		if (!(followNear >= 0.0D) || !(followFar >= followNear) || !(fightRadius >= 0.0D) || !(pickupRadius >= 0.0D)
				|| pickupRadius > MAX_PICKUP_RADIUS || Double.isInfinite(followFar) || Double.isInfinite(fightRadius)) {
			throw new IllegalArgumentException("Bad follower rules: " + followNear + ", " + followFar + ", " + fightRadius
					+ ", " + pickupRadius);
		}
	}

	public boolean allows(FollowerMode mode) {
		return switch (mode) {
			case IDLE -> true;
			case FIGHT -> fight;
			case PICKUP -> pickup;
		};
	}
}
