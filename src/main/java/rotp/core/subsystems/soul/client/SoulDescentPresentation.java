package rotp.core.subsystems.soul.client;

import rotp.core.api.client.soul.SoulDescentStyles.Style;

/**
 * What a client shows of a descending body: exactly one of the realistic look, the pixel look or the body itself. The
 * realistic look falls back to the pixel one when it cannot be drawn, the pixel look to the body shown at once; never
 * two looks, never nothing.
 */
public enum SoulDescentPresentation {
	REALISTIC,
	PIXEL,
	/** No look: the body is drawn as it is. */
	BODY;

	public static SoulDescentPresentation choose(Style style, boolean realisticReady, boolean pixelReady) {
		if (style == Style.REALISTIC && realisticReady) {
			return REALISTIC;
		}
		return pixelReady ? PIXEL : BODY;
	}

	/** Whether the body is hidden while its soul comes down. */
	public boolean hidesBody() {
		return this != BODY;
	}
}
