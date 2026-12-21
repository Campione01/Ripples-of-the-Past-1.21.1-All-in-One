package rotp.core.client.ui;

import java.util.ArrayList;
import java.util.List;

import rotp.core.client.input.controlscheme.WheelExtraRowRules;

/**
 * The ability wheel's ring and the add-on row's arc in the R775 look (antique bronze, 12-20), painted texel by texel at the
 * wheel's scale so that every edge stays one pixel wide: an ink edge and a basalt rim run evenly round both sides of each
 * band, over a translucent warm charcoal body in a one pixel checker. Bronze clasps sit on the ring's outer and inner edges
 * at the four compass points (none on the arc). Thin dividers part the sectors; the hovered sector is rimmed in sunk gold
 * with its body under the glow, the current one in bronze, and a clasp in either gives way to its rim. Layers are counted
 * in city-block steps in from the band's edge, which keeps each of them an unbroken line of single pixels. Kept free of
 * client classes so that a test can paint it.
 */
public final class WheelRingArt {
	/** The ring's band, round the icons at WheelPlacementRules.ICON_RADIUS: their 20 pixel frames sit in it. */
	public static final double INNER_RADIUS = 62;
	public static final double OUTER_RADIUS = 86;

	public static final int INK = 0xFF120F0C;
	public static final int RIM = 0xFF524B43;
	public static final int RIM_CURRENT = 0xFF8C7245;
	public static final int RIM_HOVERED = 0xFFC99E3F;
	public static final int DIVIDER = 0xE6443D36;
	/** The body's checker of warm charcoal, 83 % opaque: dark on a day sky, still told from a night one. */
	public static final int BODY = 0xD4231F1B;
	public static final int BODY_ALT = 0xD42D2823;
	/** A clasp: a light bronze pair on the rim, dark bronze round it, four pixels wide and three deep. */
	public static final int CLASP = 0xFF755E38;
	public static final int CLASP_LIGHT = 0xFF917748;
	/** The hovered body in the second image, in the checker's two steps, drawn in the glow's tint. */
	public static final int GLOW = 0x70FFFFFF;
	public static final int GLOW_ALT = 0x58E0DCD8;

	private static final int OUTSIDE = 0;
	private static final int RING = 1;
	private static final int ARC = 2;
	private static final int NO_CLASP = -1;
	// a pixel centre this close to half a pixel off a divider's line lies beside it (the axes run between two pixels)
	private static final double BESIDE_LINE = 1.0E-6;
	private static final double DIVIDER_HALF_WIDTH = 0.5 + 1.0E-9;

	private WheelRingArt() {}

	/**
	 * What the ring shows: its sectors, counted counter-clockwise from the top as the wheel counts them, with the hovered and
	 * the current one (-1 for none), and the row's arc with its slots (0 for no arc), hovered and current slot.
	 */
	public record Ring(int sectors, int hovered, int current, int arcSlots, int arcHovered, int arcCurrent) {}

	/** The images' side for a wheel at this scale: even, the wheel's centre at the middle texel corner. */
	public static int size(float scale) {
		return 2 * ((int) Math.ceil(WheelExtraRowRules.OUTER_RADIUS * scale) + 2);
	}

	/** Two ARGB images of {@link #size} squared, rows first: the ring and the arc, then the hovered body for the glow. */
	public static int[][] paint(Ring ring, float scale) {
		int side = size(scale);
		int half = side / 2;
		int[] region = new int[side * side];
		int[] part = new int[side * side];
		double ringIn = INNER_RADIUS * scale;
		double ringOut = OUTER_RADIUS * scale;
		double arcIn = WheelExtraRowRules.INNER_RADIUS * scale;
		double arcOut = WheelExtraRowRules.OUTER_RADIUS * scale;
		for (int y = 0; y < side; y++) {
			double dy = y + 0.5 - half;
			for (int x = 0; x < side; x++) {
				double dx = x + 0.5 - half;
				double r = Math.sqrt(dx * dx + dy * dy);
				int i = y * side + x;
				if (ring.sectors() > 0 && r >= ringIn && r < ringOut) {
					region[i] = RING;
					part[i] = sectorAt(dx, dy, ring.sectors());
				}
				else if (ring.arcSlots() > 0 && r >= arcIn && r < arcOut) {
					int slot = arcSlotAt(dx, dy, ring.arcSlots());
					if (slot >= 0) {
						region[i] = ARC;
						part[i] = slot;
					}
				}
			}
		}
		int[] depth = depth(region, side);
		List<Divider> dividers = dividers(ring);
		double middle = (ringIn + ringOut) / 2;
		int[] clasp = new int[side * side];
		boolean[] givesWay = new boolean[8];
		for (int y = 0; y < side; y++) {
			double dy = y + 0.5 - half;
			for (int x = 0; x < side; x++) {
				int i = y * side + x;
				double dx = x + 0.5 - half;
				clasp[i] = region[i] == RING ? claspAt(dx, dy, depth[i] - 1, Math.sqrt(dx * dx + dy * dy) > middle) : NO_CLASP;
				if (clasp[i] != NO_CLASP && (part[i] == ring.hovered() || part[i] == ring.current())) {
					givesWay[clasp[i]] = true;
				}
			}
		}
		int[] art = new int[side * side];
		int[] glow = new int[side * side];
		for (int y = 0; y < side; y++) {
			double dy = y + 0.5 - half;
			for (int x = 0; x < side; x++) {
				int i = y * side + x;
				if (region[i] == OUTSIDE) {
					continue;
				}
				double dx = x + 0.5 - half;
				boolean arc = region[i] == ARC;
				int hovered = arc ? ring.arcHovered() : ring.hovered();
				int current = arc ? ring.arcCurrent() : ring.current();
				int layer = depth[i] - 1;
				if (clasp[i] != NO_CLASP && !givesWay[clasp[i]]) {
					art[i] = layer == 1 && Math.min(Math.abs(dx), Math.abs(dy)) < 1 ? CLASP_LIGHT : CLASP;
					continue;
				}
				if (layer == 0) {
					art[i] = INK;
					continue;
				}
				boolean isHovered = part[i] == hovered;
				boolean isCurrent = !isHovered && part[i] == current;
				Divider divider = dividerAt(dividers, region[i], dx, dy);
				boolean hoveredEdge = isHovered;
				boolean currentEdge = isCurrent;
				// split by side, a slanted line's pixels would outline either sector in dots, and the rim would cut it off
				if (divider != null && divider.shared(dx, dy)) {
					hoveredEdge = divider.borders(hovered);
					currentEdge = divider.borders(current);
				}
				if (layer == 1) {
					art[i] = hoveredEdge ? RIM_HOVERED : currentEdge ? RIM_CURRENT : RIM;
					continue;
				}
				if (divider != null) {
					art[i] = hoveredEdge ? RIM_HOVERED : currentEdge ? RIM_CURRENT : DIVIDER;
					continue;
				}
				// counted from the axes, the checker is the same on every side of the wheel: it doubles along them
				boolean alt = (((int) Math.abs(dx) + (int) Math.abs(dy)) & 1) != 0;
				art[i] = alt ? BODY_ALT : BODY;
				if (isHovered) {
					// the glow lies over the hovered body's own dark, which keeps its colour deep on a bright sky
					glow[i] = alt ? GLOW_ALT : GLOW;
				}
			}
		}
		return new int[][] { art, glow };
	}

	/**
	 * Which of the ring's eight clasps a pixel is in, NO_CLASP for none: at each compass point one on the outer edge (an even
	 * number) and one on the inner edge (the odd one after it). By its {@code layer} (0 the edge), a clasp takes two pixels
	 * either side of the axis on the rim and one on the ink and on the body.
	 */
	static int claspAt(double dx, double dy, int layer, boolean outer) {
		double ax = Math.abs(dx);
		double ay = Math.abs(dy);
		double across;
		int point;
		if (ax < 2 && ay > ax) {
			across = ax;
			point = dy < 0 ? 0 : 2;
		}
		else if (ay < 2 && ax > ay) {
			across = ay;
			point = dx > 0 ? 1 : 3;
		}
		else {
			return NO_CLASP;
		}
		boolean in = layer == 1 ? across < 2 : (layer == 0 || layer == 2) && across < 1;
		return in ? point * 2 + (outer ? 0 : 1) : NO_CLASP;
	}

	/** The wheel's sector at an offset from the centre (y down), as AbilitySelectionWheel#getSlotIndexAt reads it. */
	static int sectorAt(double dx, double dy, int sectors) {
		double angle = Math.atan2(dx, -dy);
		if (angle < 0) {
			angle += 2 * Math.PI;
		}
		double counterClockwise = 2 * Math.PI - angle;
		int sector = (int) Math.floor(sectors * counterClockwise / (2 * Math.PI));
		return Math.floorMod(sector, sectors);
	}

	/** The arc's slot at an offset from the centre, -1 off its span; a pixel centre on an end's line is in. */
	static int arcSlotAt(double dx, double dy, int slots) {
		double angle = Math.atan2(dx, -dy);
		if (angle < 0) {
			angle += 2 * Math.PI;
		}
		double fromLeft = WheelExtraRowRules.CENTRE_ANGLE + slots * WheelExtraRowRules.SLOT_SPAN / 2 - angle;
		double span = slots * WheelExtraRowRules.SLOT_SPAN;
		if (fromLeft < -1.0E-9 || fromLeft > span + 1.0E-9) {
			return -1;
		}
		return Math.max(0, Math.min(slots - 1, (int) Math.floor(fromLeft / WheelExtraRowRules.SLOT_SPAN)));
	}

	/** City-block steps from each band pixel to the nearest pixel outside its band: 1 on the edge. */
	private static int[] depth(int[] region, int side) {
		int[] depth = new int[region.length];
		int far = side * 2;
		for (int y = 0; y < side; y++) {
			for (int x = 0; x < side; x++) {
				int i = y * side + x;
				if (region[i] == OUTSIDE) {
					continue;
				}
				int best = far;
				best = Math.min(best, x > 0 ? depth[i - 1] + 1 : 1);
				best = Math.min(best, y > 0 ? depth[i - side] + 1 : 1);
				depth[i] = best;
			}
		}
		for (int y = side - 1; y >= 0; y--) {
			for (int x = side - 1; x >= 0; x--) {
				int i = y * side + x;
				if (region[i] == OUTSIDE) {
					continue;
				}
				int best = depth[i];
				best = Math.min(best, x < side - 1 ? depth[i + 1] + 1 : 1);
				best = Math.min(best, y < side - 1 ? depth[i + side] + 1 : 1);
				depth[i] = best;
			}
		}
		return depth;
	}

	/** A line from the centre between two sectors or slots, at the wheel's angle (0 up, clockwise on the screen). */
	private record Divider(int region, double sin, double cos, int before, int after) {
		static Divider at(int region, double angle, int before, int after) {
			return new Divider(region, Math.sin(angle), Math.cos(angle), before, after);
		}

		double offset(double dx, double dy) {
			return dx * cos + dy * sin;
		}

		boolean covers(double dx, double dy) {
			return dx * sin - dy * cos > 0 && Math.abs(offset(dx, dy)) <= DIVIDER_HALF_WIDTH;
		}

		/**
		 * Whether a pixel it covers is the line itself, an edge of both sides: any but those of a line that runs between two
		 * pixels, as the axes through the centre's texel corner do, where each of the two keeps to its own side.
		 */
		boolean shared(double dx, double dy) {
			return Math.abs(Math.abs(offset(dx, dy)) - 0.5) > BESIDE_LINE;
		}

		boolean borders(int part) {
			return part >= 0 && (part == before || part == after);
		}
	}

	private static List<Divider> dividers(Ring ring) {
		List<Divider> dividers = new ArrayList<>();
		int sectors = ring.sectors();
		if (sectors > 1) {
			for (int k = 0; k < sectors; k++) {
				// sector k starts k steps counter-clockwise from the top
				double angle = 2 * Math.PI - k * 2 * Math.PI / sectors;
				dividers.add(Divider.at(RING, angle, Math.floorMod(k - 1, sectors), k));
			}
		}
		for (int slot = 0; slot + 1 < ring.arcSlots(); slot++) {
			dividers.add(Divider.at(ARC, WheelExtraRowRules.slotStartAngle(slot, ring.arcSlots()), slot, slot + 1));
		}
		return dividers;
	}

	private static Divider dividerAt(List<Divider> dividers, int region, double dx, double dy) {
		for (Divider divider : dividers) {
			if (divider.region() == region && divider.covers(dx, dy)) {
				return divider;
			}
		}
		return null;
	}
}
