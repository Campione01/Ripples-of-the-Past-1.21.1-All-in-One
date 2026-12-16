package rotp.core.client.ui;

import java.util.ArrayList;
import java.util.List;

import rotp.core.client.input.controlscheme.WheelExtraRowRules;

/**
 * The dotted line the wheel draws where the pointer passes from the ring to the add-on's arc: the arc takes the pointer at
 * {@link WheelExtraRowRules#REACH_RADIUS}, a little inside its drawn band, so without a mark the switch comes early.
 */
public final class WheelReachCue {
	/** GUI units between two dots along the line, before the wheel's scale. */
	public static final double DOT_SPACING = 4;
	/**
	 * The R775 look's dots are 3 px pluses (SlotFrameAtlas.Sprite.REACH_DOT), drawn unscaled: this far apart on the screen
	 * at any wheel scale, so that each stays apart from the next.
	 */
	public static final double DOT_SPACING_R775 = 6;

	private WheelReachCue() {}

	/** Top-left pixels of the 1x1 dots over the arc's slots, for a wheel centred at (centreX, centreY) drawn at scale. */
	public static List<int[]> dots(int centreX, int centreY, float scale, int slots) {
		return dots(centreX, centreY, scale, slots,
				Math.max(2, (int) Math.floor(WheelExtraRowRules.REACH_RADIUS * (slots * WheelExtraRowRules.SLOT_SPAN) / DOT_SPACING)));
	}

	/** The centres of the R775 look's pluses, {@link #DOT_SPACING_R775} screen pixels apart along the line. */
	public static List<int[]> plusCentres(int centreX, int centreY, float scale, int slots) {
		return dots(centreX, centreY, scale, slots, Math.max(2,
				(int) Math.floor(WheelExtraRowRules.REACH_RADIUS * scale * (slots * WheelExtraRowRules.SLOT_SPAN) / DOT_SPACING_R775)));
	}

	private static List<int[]> dots(int centreX, int centreY, float scale, int slots, int count) {
		List<int[]> dots = new ArrayList<>();
		if (slots <= 0) {
			return dots;
		}
		double radius = WheelExtraRowRules.REACH_RADIUS * scale;
		double span = slots * WheelExtraRowRules.SLOT_SPAN;
		double first = WheelExtraRowRules.CENTRE_ANGLE - span / 2;
		for (int i = 0; i <= count; i++) {
			double angle = first + span * i / count;
			dots.add(new int[] { centreX + (int) Math.floor(Math.sin(angle) * radius),
					centreY + (int) Math.floor(-Math.cos(angle) * radius) });
		}
		return dots;
	}
}
