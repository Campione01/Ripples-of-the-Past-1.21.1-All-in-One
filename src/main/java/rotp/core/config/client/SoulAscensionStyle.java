package rotp.core.config.client;

/** How a soul's golden ascension looks: its clouds, the light at their opening, the shafts and the motes. */
public enum SoulAscensionStyle {
	/** Pixel art: clouds of fine gold grains, a stepped light. */
	PIXEL,
	/** Volumetric gold clouds lit from within, in the same scene and timeline. */
	REALISTIC;

	/** The owner's choice (12-17): pixel art by default, the realistic look as the alternative. */
	public static final SoulAscensionStyle DEFAULT = PIXEL;
}
