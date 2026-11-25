package rotp.core.api.creature;

/** When an order may be given: any time, at birth only (a birth order, chosen before the creature is made), or both. */
public enum OrderTiming {
	ANY_TIME,
	AT_BIRTH,
	BOTH;

	public boolean anyTime() {
		return this != AT_BIRTH;
	}

	public boolean atBirth() {
		return this != ANY_TIME;
	}
}
