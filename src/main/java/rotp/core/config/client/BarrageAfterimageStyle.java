package rotp.core.config.client;

/** How a barrage's afterimage arms look. */
public enum BarrageAfterimageStyle {
	/** As in 1.16: every afterimage at the same opacity, its arm as the clip poses it. */
	CLASSIC,
	/** As in the official port: an afterimage fades in and out with its swing, and its arm closes toward the punch line. */
	OFFICIAL;

	/** The owner's choice (12-15): the official look, with the 1.16 one as the alternative. */
	public static final BarrageAfterimageStyle DEFAULT = OFFICIAL;
}
