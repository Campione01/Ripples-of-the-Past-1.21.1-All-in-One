package rotp.core.api.stand;

/** The Stand chart's power and speed scale. Index zero denotes an empty stat. */
public enum StandStatRank {
	E, D, C, B, A;

	public int index() {
		return ordinal() + 1;
	}

	public static double converted(double stat) {
		return stat > 0 ? (stat + 1) / 3 : 0;
	}

	public static int fromConverted(double value) {
		if (value >= 2) return Math.min((int) Math.floor(value), A.index());
		return value > 0 ? E.index() : 0;
	}

	public static int index(double stat) {
		return fromConverted(converted(stat));
	}
}
