package rotp.core.client.input.controlscheme;

/**
 * R773 H1-D19: the ability selection wheel shows an add-on's row of the skill bar ({@link rotp.core.api.skillbar.SkillBarExtraRows})
 * as an arc under its own ring, picked like the ring by the pointer's direction, only further out: TWOH's ten slots took every
 * number key, so the row was out of reach with the wheel on. The radii here are the classic look's; the R775 look has the arc in
 * the band of WheelRingStyle. Angles are the wheel's: 0 straight up, growing clockwise on the
 * screen (x = sin, y = -cos), as BlitFloat.blitRadial and the ring's sectors use them. Lengths are GUI units from the wheel's
 * centre. Kept free of client classes so a GameTest can check it.
 */
public final class WheelExtraRowRules {
	/** The ring's icons sit at 75 and its digits at 90; past this the pointer is on the arc, within the arc's angles. */
	public static final double REACH_RADIUS = 100;
	public static final double INNER_RADIUS = 104;
	public static final double OUTER_RADIUS = 128;
	public static final double ICON_RADIUS = (INNER_RADIUS + OUTER_RADIUS) / 2;
	public static final double SLOT_SPAN = Math.PI / 8;
	/** The arc hangs under the ring, as the row hangs under the bar on the HUD. */
	public static final double CENTRE_ANGLE = Math.PI;

	private WheelExtraRowRules() {}

	/** The angle of a slot's middle; the first slot is on the left, as on the HUD. */
	public static double slotAngle(int slot, int slots) {
		return CENTRE_ANGLE + ((slots - 1) / 2.0 - slot) * SLOT_SPAN;
	}

	/** Where a slot's sector starts, for a radial blit that runs clockwise over {@link #SLOT_SPAN}. */
	public static double slotStartAngle(int slot, int slots) {
		return slotAngle(slot, slots) - SLOT_SPAN / 2;
	}

	/** The slot of the arc under the pointer (offset from the wheel's centre, y down), or -1 when the ring has it. */
	public static int slotAt(double xOffset, double yOffset, int slots) {
		return slotAt(xOffset, yOffset, slots, REACH_RADIUS);
	}

	/** {@link #slotAt(double, double, int)} for a look whose arc takes the pointer at {@code reach}. */
	public static int slotAt(double xOffset, double yOffset, int slots, double reach) {
		if (slots <= 0 || xOffset * xOffset + yOffset * yOffset < reach * reach) {
			return -1;
		}
		double angle = Math.atan2(xOffset, -yOffset);
		if (angle < 0) {
			angle += 2 * Math.PI;
		}
		double fromLeft = CENTRE_ANGLE + slots * SLOT_SPAN / 2 - angle;
		if (fromLeft < 0 || fromLeft >= slots * SLOT_SPAN) {
			return -1;
		}
		return Math.min(slots - 1, (int) Math.floor(fromLeft / SLOT_SPAN));
	}

	/** How far the hovered sector is lifted over its neighbours (the ring lifts its own by as much). */
	public static float highlightDepth() {
		return 10;
	}

	/**
	 * How far the arc's icons, cooldowns and digits are lifted. Unlike the ring's icons they sit inside the band, so they must
	 * lie above the lifted sector, or the depth test hides the hovered slot's icon.
	 */
	public static float iconDepth() {
		return 20;
	}

	/** Offsets from the centre to a point of a slot at a distance, for its icon, its digit or the pointer. */
	public static double[] slotPoint(int slot, int slots, double distance) {
		double angle = slotAngle(slot, slots);
		return new double[] { Math.sin(angle) * distance, -Math.cos(angle) * distance };
	}
}
