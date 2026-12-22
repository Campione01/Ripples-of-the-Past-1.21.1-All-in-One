package rotp.core.client.ui;

/**
 * The R775 wheel names the hovered ability inside its ring's hollow, with no box under it: the bar's power icon over the
 * name's lines, all of it above the crosshair and inside the band's inner edge. Lengths are unscaled GUI units from the
 * wheel's centre, y down. Kept free of client classes so that a test can lay it out.
 */
public final class WheelHollowReadout {
	/** Everything keeps inside this radius: the band's inner ink is at 62 (WheelRingArt.INNER_RADIUS). */
	public static final int CLEAR_RADIUS = 58;
	/** Vanilla's 15 px crosshair, drawn from the screen's middle less 8 (or 7): kept free with a pixel of air round it. */
	public static final int CROSSHAIR_HALF = 8;
	public static final int AIR = 1;
	public static final int ICON_SIZE = 16;
	public static final int ICON_GAP = 2;
	public static final int MAX_LINES = 3;
	/** What a name is wrapped to: the bottom line's room, which the lines above it may not have. */
	public static final int WRAP_WIDTH = 100;
	public static final int NO_ICON = Integer.MIN_VALUE;

	private WheelHollowReadout() {}

	/** Where each line's top and the icon's top go (the icon {@link #NO_ICON} where it does not fit). */
	public record Layout(int[] lineTops, int iconTop) {}

	/**
	 * Lays out lines of these widths (drawn with their shadow, a pixel wider) from the bottom up, the last one just above
	 * the crosshair, and the icon over them when {@code icon} and it fits; null where the lines do not fit, or would lie
	 * on the crosshair at ({@code crossX}, {@code crossY}) from the centre: the wheel then names it in its paper tooltip.
	 */
	public static Layout layout(int[] widths, int lineHeight, boolean icon, double crossX, double crossY) {
		return layout(widths, lineHeight, icon, crossX, crossY, 1);
	}

	/**
	 * The same for a wheel drawn at {@code scale}: the crosshair is the screen's, so on a wheel drawn smaller it takes more
	 * of the wheel's units.
	 */
	public static Layout layout(int[] widths, int lineHeight, boolean icon, double crossX, double crossY, float scale) {
		int lines = widths.length;
		if (lines == 0 || lines > MAX_LINES) {
			return null;
		}
		double half = (CROSSHAIR_HALF + AIR) / Math.min(1.0, scale > 0 ? scale : 1.0);
		int[] tops = new int[lines];
		int bottomTop = -(int) Math.ceil(half) - lineHeight;
		for (int i = 0; i < lines; i++) {
			int top = bottomTop - (lines - 1 - i) * lineHeight;
			int left = -widths[i] / 2;
			int right = left + widths[i] + 1;
			if (!inside(left, top, right, top + lineHeight)
					|| onCrosshair(left, top, right, top + lineHeight, crossX, crossY, half)) {
				return null;
			}
			tops[i] = top;
		}
		int iconTop = NO_ICON;
		if (icon) {
			int top = tops[0] - ICON_GAP - ICON_SIZE;
			int left = -ICON_SIZE / 2;
			if (inside(left, top, left + ICON_SIZE, top + ICON_SIZE)
					&& !onCrosshair(left, top, left + ICON_SIZE, top + ICON_SIZE, crossX, crossY, half)) {
				iconTop = top;
			}
		}
		return new Layout(tops, iconTop);
	}

	/**
	 * The tops of the lines under the name, for an entry that has some: from the crosshair's foot down, as the name's go up
	 * from its head. Null where they do not fit.
	 */
	public static int[] below(int[] widths, int lineHeight, double crossX, double crossY, float scale) {
		if (widths.length > MAX_LINES) {
			return null;
		}
		double half = (CROSSHAIR_HALF + AIR) / Math.min(1.0, scale > 0 ? scale : 1.0);
		int[] tops = new int[widths.length];
		for (int i = 0; i < widths.length; i++) {
			int top = (int) Math.ceil(half) + i * lineHeight;
			int left = -widths[i] / 2;
			int right = left + widths[i] + 1;
			if (!inside(left, top, right, top + lineHeight)
					|| onCrosshair(left, top, right, top + lineHeight, crossX, crossY, half)) {
				return null;
			}
			tops[i] = top;
		}
		return tops;
	}

	/** Whether the box's four corners lie within {@link #CLEAR_RADIUS}. */
	static boolean inside(int left, int top, int right, int bottom) {
		double x = Math.max(Math.abs(left), Math.abs(right));
		double y = Math.max(Math.abs(top), Math.abs(bottom));
		return Math.hypot(x, y) <= CLEAR_RADIUS;
	}

	static boolean onCrosshair(int left, int top, int right, int bottom, double crossX, double crossY, double half) {
		return left < crossX + half && crossX - half < right && top < crossY + half && crossY - half < bottom;
	}
}
