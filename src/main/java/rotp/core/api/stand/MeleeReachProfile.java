package rotp.core.api.stand;

import java.util.Objects;

/**
 * Which melee rule a Stand's punches, heavy punches (the charged one too), barrages, opted-in melee specials and, for the
 * first two groups, its remote movement and remote weakening follow (owner, 2026-12-17), with its full-strength range F
 * and farthest reach M in blocks at normal size. NaN takes the default: F is the Stand's max range, M its base reach (the
 * larger of F and its user's reach) plus a quarter of it, half of it under remote control. A given M holds in both.
 *
 * <p>A Stand entity names its own with {@code StandEntity#getMeleeReachProfile}, which wins over the core's rows;
 * {@link StandMeleeReachQuery} answers which one is in force.</p>
 */
public record MeleeReachProfile(Group group, double fullStrengthRange, double farthestReach) {
	public enum Group {
		/** Not melee: its range belongs to control or an ability; 1.16's rules, no melee settings apply. */
		NONE,
		/** Group 1: a close-range Stand (CLOSE_RANGE_DIRECT or HYBRID_FORM control). */
		CLOSE_RANGE,
		/** Group 2: a Stand whose attack distance a row gives. */
		ATTACK_DISTANCE,
		/** Group 3: punches reach as far as its user does; its own range is not an attack distance. */
		HOLDER_REACH_ONLY;

		public boolean isMelee() {
			return this != NONE;
		}

		/** Groups 1 and 2: also their remote movement and weakening follow the melee rule. */
		public boolean usesStandRange() {
			return this == CLOSE_RANGE || this == ATTACK_DISTANCE;
		}
	}

	public static final MeleeReachProfile NOT_MELEE = new MeleeReachProfile(Group.NONE, Double.NaN, Double.NaN);
	public static final MeleeReachProfile CLOSE_RANGE = new MeleeReachProfile(Group.CLOSE_RANGE, Double.NaN, Double.NaN);
	public static final MeleeReachProfile HOLDER_REACH_ONLY =
			new MeleeReachProfile(Group.HOLDER_REACH_ONLY, Double.NaN, Double.NaN);

	public MeleeReachProfile {
		Objects.requireNonNull(group, "group");
		boolean ownDistance = group.usesStandRange();
		if (!ownDistance && (!Double.isNaN(fullStrengthRange) || !Double.isNaN(farthestReach))) {
			throw new IllegalArgumentException(group + " takes no full-strength range or farthest reach");
		}
		if (!Double.isNaN(fullStrengthRange) && !(fullStrengthRange > 0 && Double.isFinite(fullStrengthRange))) {
			throw new IllegalArgumentException("Full-strength range must be positive and finite: " + fullStrengthRange);
		}
		if (!Double.isNaN(farthestReach) && !(farthestReach > 0 && Double.isFinite(farthestReach))) {
			throw new IllegalArgumentException("Farthest reach must be positive and finite: " + farthestReach);
		}
		if (!Double.isNaN(fullStrengthRange) && !Double.isNaN(farthestReach) && farthestReach < fullStrengthRange) {
			throw new IllegalArgumentException("Farthest reach " + farthestReach + " is short of the full-strength range "
					+ fullStrengthRange);
		}
	}

	/** Group 2 with the default F and M. */
	public static MeleeReachProfile attackDistance() {
		return new MeleeReachProfile(Group.ATTACK_DISTANCE, Double.NaN, Double.NaN);
	}

	/** Group 2 with its own full-strength range and the default farthest reach. */
	public static MeleeReachProfile attackDistance(double fullStrengthRange) {
		return new MeleeReachProfile(Group.ATTACK_DISTANCE, fullStrengthRange, Double.NaN);
	}

	/** Group 2 with its own full-strength range and farthest reach. */
	public static MeleeReachProfile attackDistance(double fullStrengthRange, double farthestReach) {
		return new MeleeReachProfile(Group.ATTACK_DISTANCE, fullStrengthRange, farthestReach);
	}

	public boolean hasFullStrengthRange() {
		return !Double.isNaN(fullStrengthRange);
	}

	public boolean hasFarthestReach() {
		return !Double.isNaN(farthestReach);
	}
}
