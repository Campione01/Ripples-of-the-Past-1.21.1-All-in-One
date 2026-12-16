package rotp.core.client.ui;

import java.util.ArrayList;
import java.util.List;

import rotp.core.client.input.controlscheme.WheelExtraRowRules;

/**
 * The ability wheel's ring and the add-on row's arc in the R775 v1 style (even-rim cold steel), painted texel by texel at
 * the wheel's scale so that every edge stays one pixel wide: an ink edge, a steel rim and a dark trench run evenly round both
 * sides of each band, then a two-step well. Thin dividers part the sectors; the hovered sector is outlined in gold with its
 * well left clear for the glow, the current one in light steel. Layers are counted in city-block steps in from the band's
 * edge, which keeps each of them an unbroken line of single pixels. Kept free of client classes so that a test can paint it.
 */
public final class WheelRingArt {
	/** The ring's band, round the icons at WheelPlacementRules.ICON_RADIUS: their 20 pixel frames sit in it. */
	public static final double INNER_RADIUS = 62;
	public static final double OUTER_RADIUS = 86;

	public static final int INK = 0xFF090B11;
	public static final int RIM = 0xFF7B8DA6;
	public static final int RIM_CURRENT = 0xFF9EB4CC;
	public static final int RIM_HOVERED = 0xFFF2C94C;
	public static final int TRENCH = 0xEB121620;
	public static final int TRENCH_HOVERED = 0xF04A310B;
	public static final int DIVIDER = 0xE12C364A;
	public static final int WELL_EDGE = 0xBC161B28;
	public static final int WELL = 0xBC1E2536;
	public static final int WELL_EDGE_CURRENT = 0xC41E283B;
	public static final int WELL_CURRENT = 0xC4253147;
	/** The hovered well in the second image, in the well's two steps, drawn in the glow's tint. */
	public static final int GLOW_EDGE = 0x87FFFFFF;
	public static final int GLOW = 0x66FFFFFF;

	private static final int OUTSIDE = 0;
	private static final int RING = 1;
	private static final int ARC = 2;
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

	/** Two ARGB images of {@link #size} squared, rows first: the ring and the arc, then the hovered well for the glow. */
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
				}
				else if (layer == 2) {
					art[i] = isHovered ? TRENCH_HOVERED : TRENCH;
				}
				else {
					// the glow lies over the hovered well's own dark, which keeps its colour deep on a bright sky
					art[i] = layer == 3 ? (isCurrent ? WELL_EDGE_CURRENT : WELL_EDGE) : (isCurrent ? WELL_CURRENT : WELL);
					if (isHovered) {
						glow[i] = layer == 3 ? GLOW_EDGE : GLOW;
					}
				}
			}
		}
		return new int[][] { art, glow };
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
