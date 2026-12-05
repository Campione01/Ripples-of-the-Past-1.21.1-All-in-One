package rotp.core.client.input.controlscheme;

import java.util.ArrayList;
import java.util.List;

/**
 * R773 KEY-7-V: where the ability selection wheel puts its centre. The wheel sits on the middle of the screen, but its icons
 * (radius 75) and key labels (radius 90) must not lie on the skill bar the HUD shows, which a long bar (TWOH, GER) reaches. When
 * they would, the centre moves to the nearest point that holds the whole ring clear of the bar and no further out of the screen
 * than the middle was. Drawing, the pointer's direction, the cursor and the scroll's pointer all take the one centre. Kept free
 * of client classes so a check can run it.
 */
public final class WheelPlacementRules {
	public static final double ICON_RADIUS = 75;
	public static final double DIGIT_RADIUS = 90;
	public static final int ICON_SIZE = 16;
	/** What the ring keeps free around the bar, for the pixel the sector point is rounded by. */
	public static final int MARGIN = 2;

	private WheelPlacementRules() {}

	/** A rectangle in GUI units; relative to the wheel's centre for the ring, on the screen for the bar. */
	public record Box(int x, int y, int width, int height) {
		boolean overlaps(Box other, int margin) {
			return x - margin < other.x + other.width && other.x - margin < x + width
					&& y - margin < other.y + other.height && other.y - margin < y + height;
		}

		Box moved(int dx, int dy) {
			return new Box(x + dx, y + dy, width, height);
		}
	}

	/** The point of a sector at a distance from the centre: the wheel's angle, 0 straight up, the first sector's middle first. */
	public static double[] sectorOffset(int index, int count, double distance, boolean counterClockwise) {
		double angle = (index + 0.5) * 2 * Math.PI / count;
		if (counterClockwise) {
			angle = 2 * Math.PI - angle;
		}
		return new double[] { Math.sin(angle) * distance, -Math.cos(angle) * distance };
	}

	/**
	 * What the ring draws, from its centre: an icon per sector and, where the sector has a key label, its label.
	 * {@code labelWidths[i]} is the label's width, or -1 for a sector with none.
	 */
	public static List<Box> ring(int sectors, int[] labelWidths, int lineHeight, boolean counterClockwise) {
		List<Box> boxes = new ArrayList<>();
		for (int i = 0; i < sectors; i++) {
			double[] icon = sectorOffset(i, sectors, ICON_RADIUS, counterClockwise);
			boxes.add(new Box((int) Math.floor(icon[0]) - ICON_SIZE / 2, (int) Math.floor(icon[1]) - ICON_SIZE / 2, ICON_SIZE, ICON_SIZE));
			if (labelWidths[i] >= 0) {
				double[] label = sectorOffset(i, sectors, DIGIT_RADIUS, counterClockwise);
				boxes.add(new Box((int) Math.floor(label[0]) - labelWidths[i] / 2, (int) Math.floor(label[1]) - lineHeight / 2,
						labelWidths[i] + 1, lineHeight + 1));
			}
		}
		return boxes;
	}

	/** What an add-on's row draws under the ring: its icons, key labels and title (WheelExtraRowRules), from the centre. */
	public static List<Box> extraRow(int slots, int[] labelWidths, int titleWidth, int lineHeight, double highlightScale) {
		List<Box> boxes = new ArrayList<>();
		boolean labels = false;
		for (int i = 0; i < slots; i++) {
			double[] icon = WheelExtraRowRules.slotPoint(i, slots, WheelExtraRowRules.ICON_RADIUS);
			boxes.add(new Box((int) Math.floor(icon[0]) - ICON_SIZE / 2, (int) Math.floor(icon[1]) - ICON_SIZE / 2,
					ICON_SIZE, ICON_SIZE));
			if (labelWidths[i] >= 0) {
				labels = true;
				double[] at = WheelExtraRowRules.slotPoint(i, slots, WheelExtraRowRules.OUTER_RADIUS + 12);
				boxes.add(new Box((int) Math.floor(at[0]) - labelWidths[i] / 2, (int) Math.floor(at[1]) - lineHeight / 2,
						labelWidths[i] + 1, lineHeight + 1));
			}
		}
		int titleY = (int) Math.ceil(WheelExtraRowRules.OUTER_RADIUS * highlightScale) + (labels ? lineHeight + 4 : 3);
		boxes.add(new Box(-titleWidth / 2, titleY, titleWidth + 1, lineHeight + 1));
		return boxes;
	}

	/**
	 * The wheel's centre: the middle of the screen while the ring and the row's boxes clear the bars, else the point nearest to
	 * it that clears them and is no further out of the screen than the middle was, else the middle. The ring is kept off the
	 * bars as a circle round its centre (the farthest corner of its icons and labels), the row's boxes one by one.
	 */
	public static int[] centre(int screenWidth, int screenHeight, List<Box> bars, List<Box> ring, List<Box> row) {
		int middleX = screenWidth / 2;
		int middleY = screenHeight / 2;
		double radius = radius(ring);
		if (bars.isEmpty() || ring.isEmpty() && row.isEmpty() || clear(middleX, middleY, bars, radius, row)) {
			return new int[] { middleX, middleY };
		}
		int minX = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxY = Integer.MIN_VALUE;
		List<Box> all = new ArrayList<>(ring);
		all.addAll(row);
		for (Box box : all) {
			minX = Math.min(minX, box.x);
			maxX = Math.max(maxX, box.x + box.width);
			minY = Math.min(minY, box.y);
			maxY = Math.max(maxY, box.y + box.height);
		}
		int middleOverX = outside(middleX, minX, maxX, screenWidth);
		int middleOverY = outside(middleY, minY, maxY, screenHeight);
		long bestDistance = Long.MAX_VALUE;
		int bestX = middleX;
		int bestY = middleY;
		for (int cx = 0; cx <= screenWidth; cx++) {
			if (outside(cx, minX, maxX, screenWidth) > middleOverX) {
				continue;
			}
			for (int cy = 0; cy <= screenHeight; cy++) {
				long dx = cx - middleX;
				long dy = cy - middleY;
				long distance = dx * dx + dy * dy;
				if (distance >= bestDistance || outside(cy, minY, maxY, screenHeight) > middleOverY
						|| !clear(cx, cy, bars, radius, row)) {
					continue;
				}
				bestDistance = distance;
				bestX = cx;
				bestY = cy;
			}
		}
		return new int[] { bestX, bestY };
	}

	/** The distance from the centre to the farthest corner of the ring's icons and labels. */
	public static double radius(List<Box> ring) {
		double radius = 0;
		for (Box box : ring) {
			double x = Math.max(Math.abs(box.x), Math.abs(box.x + box.width));
			double y = Math.max(Math.abs(box.y), Math.abs(box.y + box.height));
			radius = Math.max(radius, Math.hypot(x, y));
		}
		return radius;
	}

	/** Whether the ring's circle and the row's boxes, with the centre at the point, lie off every bar. */
	public static boolean clear(int centreX, int centreY, List<Box> bars, double radius, List<Box> row) {
		double keep = radius + MARGIN;
		for (Box bar : bars) {
			double dx = Math.max(Math.max(bar.x - centreX, 0), centreX - (bar.x + bar.width));
			double dy = Math.max(Math.max(bar.y - centreY, 0), centreY - (bar.y + bar.height));
			if (radius > 0 && dx * dx + dy * dy < keep * keep) {
				return false;
			}
			for (Box box : row) {
				if (box.moved(centreX, centreY).overlaps(bar, MARGIN)) {
					return false;
				}
			}
		}
		return true;
	}

	// how far the ring's extent, from this centre, lies outside 0..size
	private static int outside(int centre, int low, int high, int size) {
		return Math.max(0, -(centre + low)) + Math.max(0, centre + high - size);
	}
}
