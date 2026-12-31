package rotp.core.config.client;

/** How the player's own Stand is drawn in first person while it stands in his view (ClassicStandObstruction). With each of them its body fades right at the camera (standFadeAtCamera). */
public enum StandInView {
	/** The whole Stand at its usual opacity; with standFadeInView on it fades instead of hiding what one fights. */
	TRANSLUCENT,
	/** The arms, and one line around the whole figure in the colour of its skin, as in 1.16. */
	OUTLINE,
	/** The arms alone. */
	ARMS_ONLY;

	/** The owner's choice (12-23). */
	public static final StandInView DEFAULT = TRANSLUCENT;

	public StandInView next() {
		return values()[(ordinal() + 1) % values().length];
	}
}
