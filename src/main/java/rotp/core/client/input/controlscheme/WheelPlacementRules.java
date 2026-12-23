package rotp.core.client.input.controlscheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import rotp.core.client.ui.WheelRingStyle;

/**
 * Where and at what scale the ability selection wheel is drawn, how hover/click targets respect mouse-ignore state,
 * and when cursor re-centering runs. Whenever the original unscaled placement stays on screen and clears the HUD skill
 * bar (including the extra-row radial arc band), its exact centre and full size (1.0) are kept. When it would leave the
 * viewport or cover the skill bar, an in-viewport full-size clear centre is tried next, and otherwise the wheel shrinks
 * uniformly into the largest clear region around the skill bar (down to 320x240).
 */
public final class WheelPlacementRules {
	public static final double ICON_RADIUS = 75;
	public static final double DIGIT_RADIUS = 90;
	public static final int ICON_SIZE = 16;
	/** Radius of the opaque radial disc (64.52 px in ability_wheel.png) at the hovered sector's 1.1x scale. */
	public static final int DISC_RADIUS = 71;
	/** Where the add-on row's key labels sit, past the arc's outer edge. */
	public static final double EXTRA_LABEL_RADIUS = WheelExtraRowRules.OUTER_RADIUS + 12;
	/** Clearance kept around the skill bar and, when scaled, inside the viewport edges. */
	public static final int MARGIN = 2;
	private static final int ARC_SLICES_PER_SLOT = 4;
	/**
	 * Down to this scale the R775 look draws its icons and numbers at their full size, so that their pixels stay whole: the
	 * bands still hold them.
	 */
	private static final float FULL_SIZE_PARTS_FROM = WheelRingStyle.SMALL_SCALE_TWO_RINGS;
	/** Between the wheel and the line over the hotbar that names what is pointed at. */
	private static final int LINE_AIR = 2;

	private WheelPlacementRules() {}

	/** A rectangle in GUI units; relative to the wheel's centre for the ring/row, on the screen for the bar and placement bounds. */
	public record Box(int x, int y, int width, int height) {
		public int right() {
			return x + width;
		}

		public int bottom() {
			return y + height;
		}

		public boolean overlaps(Box other) {
			return overlaps(other, 0);
		}

		public boolean overlaps(Box other, int margin) {
			return x - margin < other.x + other.width && other.x - margin < x + width
					&& y - margin < other.y + other.height && other.y - margin < y + height;
		}

		Box moved(int dx, int dy) {
			return new Box(x + dx, y + dy, width, height);
		}
	}

	/** Chosen centre, uniform scale (1.0 at normal sizes), full screen-space bounds, and whether R773's placement applied unchanged. */
	public record Placement(int centreX, int centreY, float scale, Box bounds, boolean keepsOriginal) {
		public Placement(int centreX, int centreY, float scale, Box bounds) {
			this(centreX, centreY, scale, bounds, false);
		}
	}

	/** Resolved wheel selection for both hover rendering and mouse-click commit: at most one of {@code slotIndex} or {@code extraSlot} is non-negative. */
	public record Target(int slotIndex, int extraSlot) {}

	/**
	 * Resolves which main-wheel or extra-row slot is active at the pointer. While {@code ignoreMouse} holds (until the pointer
	 * actually moves), both rendering and mouse clicks keep the current shown selection instead of sampling the new coordinates.
	 */
	public static Target resolveTarget(boolean ignoreMouse, int currentMainSlot, boolean[] selectableMainSlots,
			int extraSlots, boolean extraFocused, int currentExtraSlot,
			int pointerExtraSlot, int pointerMainSlot) {
		if (ignoreMouse) {
			if (extraSlots > 0 && extraFocused && currentExtraSlot >= 0 && currentExtraSlot < extraSlots) {
				return new Target(-1, currentExtraSlot);
			}
			if (currentMainSlot >= 0 && currentMainSlot < selectableMainSlots.length && selectableMainSlots[currentMainSlot]) {
				return new Target(currentMainSlot, -1);
			}
			return new Target(-1, -1);
		}
		if (extraSlots > 0 && pointerExtraSlot >= 0 && pointerExtraSlot < extraSlots) {
			return new Target(-1, pointerExtraSlot);
		}
		if (pointerMainSlot >= 0 && pointerMainSlot < selectableMainSlots.length && selectableMainSlots[pointerMainSlot]) {
			return new Target(pointerMainSlot, -1);
		}
		return new Target(-1, -1);
	}

	/**
	 * Whether opening or resizing the wheel screen moves the OS cursor to {@code (placement.centreX(), placement.centreY())}.
	 * On initial open, any off-middle wheel centre moves the newly released middle cursor there; on resize, R773's cursor move
	 * is kept wherever the original unscaled placement still applies, and skipped where fallback shifting/scaling took over.
	 */
	public static boolean shouldMoveCursorToCentre(boolean firstOpen, Placement placement, int screenWidth, int screenHeight) {
		if (placement.centreX() == screenWidth / 2 && placement.centreY() == screenHeight / 2) {
			return false;
		}
		return firstOpen || placement.keepsOriginal();
	}

	/** Scaled quad dimension for the wheel's radial textures. */
	public static float scaledSize(float unscaledSize, float scale) {
		return unscaledSize * scale;
	}

	/** The point of a sector at a distance from the centre: the wheel's angle, 0 straight up, the first sector's middle first. */
	public static double[] sectorOffset(int index, int count, double distance, boolean counterClockwise) {
		double angle = (index + 0.5) * 2 * Math.PI / count;
		if (counterClockwise) {
			angle = 2 * Math.PI - angle;
		}
		return new double[] { Math.sin(angle) * distance, -Math.cos(angle) * distance };
	}

	/** Screen-space anchor of a sector element (icon, key label or cursor target) at {@code unscaledDistance * scale}. */
	public static int[] sectorPos(int centreX, int centreY, float scale,
			int index, int count, double unscaledDistance, boolean counterClockwise) {
		double[] offset = sectorOffset(index, count, unscaledDistance * (double) scale, counterClockwise);
		return new int[] { centreX + (int) Math.floor(offset[0]), centreY + (int) Math.floor(offset[1]) };
	}

	/** The scale of the R775 look's icons and numbers on a wheel of this scale. */
	public static float partScale(float wheelScale) {
		return wheelScale >= FULL_SIZE_PARTS_FROM ? 1.0F : wheelScale;
	}

	/** The point at an angle (0 straight up, clockwise) and an unscaled distance from the centre, on the nearest pixel corner. */
	public static int[] pointAt(int centreX, int centreY, float scale, double angle, double unscaledDistance) {
		return new int[] { centreX + (int) Math.round(Math.sin(angle) * unscaledDistance * scale),
				centreY - (int) Math.round(Math.cos(angle) * unscaledDistance * scale) };
	}

	/** Screen-space bounding box of an element drawn at local offset {@code (localLeft, localTop)} from {@code (anchorX, anchorY)} and scaled around that anchor. */
	public static Box scaledAnchorBox(int anchorX, int anchorY, int localLeft, int localTop,
			int unscaledWidth, int unscaledHeight, float scale) {
		if (scale == 1.0F) {
			return new Box(anchorX + localLeft, anchorY + localTop, unscaledWidth, unscaledHeight);
		}
		int left = anchorX + (int) Math.floor(localLeft * (double) scale);
		int right = anchorX + (int) Math.ceil((localLeft + unscaledWidth) * (double) scale);
		int top = anchorY + (int) Math.floor(localTop * (double) scale);
		int bottom = anchorY + (int) Math.ceil((localTop + unscaledHeight) * (double) scale);
		return new Box(left, top, right - left, bottom - top);
	}

	/** Screen-space bounding box of sector {@code index}'s icon as drawn at {@code (centreX, centreY, scale)}. */
	public static Box sectorIconBox(int centreX, int centreY, float scale,
			int index, int count, boolean counterClockwise) {
		int[] pos = sectorPos(centreX, centreY, scale, index, count, ICON_RADIUS, counterClockwise);
		return scaledAnchorBox(pos[0], pos[1], -ICON_SIZE / 2, -ICON_SIZE / 2, ICON_SIZE, ICON_SIZE, scale);
	}

	/** Screen-space bounding box of sector {@code index}'s key label as drawn at {@code (centreX, centreY, scale)}. */
	public static Box sectorLabelBox(int centreX, int centreY, float scale,
			int index, int count, int labelWidth, int lineHeight, boolean counterClockwise) {
		int[] pos = sectorPos(centreX, centreY, scale, index, count, DIGIT_RADIUS, counterClockwise);
		return scaledAnchorBox(pos[0], pos[1], -labelWidth / 2, -lineHeight / 2, labelWidth + 1, lineHeight + 1, scale);
	}

	/** Screen-space anchor of an extra-row element (icon, key label or cursor target) at {@code unscaledDistance * scale}. */
	public static int[] extraSlotPos(int centreX, int centreY, float scale, int slot, int slots, double unscaledDistance) {
		double[] at = WheelExtraRowRules.slotPoint(slot, slots, unscaledDistance * (double) scale);
		return new int[] { centreX + (int) Math.floor(at[0]), centreY + (int) Math.floor(at[1]) };
	}

	/** Screen-space Y coordinate of the extra-row title at {@code scale}. */
	public static int extraTitleY(int centreY, float scale, boolean hasDigits, int lineHeight, double highlightScale) {
		return centreY + Math.round(extraTitleOffset(hasDigits, lineHeight, highlightScale) * scale);
	}

	/**
	 * The extra-row title's top below the centre, unscaled: under the arc, grown by {@code highlightScale}, and under the key
	 * labels, of which a row with an odd number of slots hangs one straight down.
	 */
	static int extraTitleOffset(boolean hasDigits, int lineHeight, double highlightScale) {
		return (int) Math.ceil(WheelExtraRowRules.OUTER_RADIUS * highlightScale) + (hasDigits ? lineHeight + 4 : 3);
	}

	/** Unscaled centre-relative boxes tiling the extra-row radial arc band (ability_wheel_ring.png, including hovered expansion). */
	public static List<Box> extraRowArcBoxes(int slots, double highlightScale) {
		return arcBoxes(slots, WheelExtraRowRules.INNER_RADIUS - 0.5, WheelExtraRowRules.OUTER_RADIUS * Math.max(1.0, highlightScale));
	}

	private static List<Box> arcBoxes(int slots, double innerRadius, double outerRadius) {
		if (slots <= 0) {
			return List.of();
		}
		double midRadius = 0.5 * (innerRadius + outerRadius);
		List<Box> boxes = new ArrayList<>(slots * ARC_SLICES_PER_SLOT * 2);
		for (int i = 0; i < slots; i++) {
			double slotStart = WheelExtraRowRules.slotStartAngle(i, slots);
			double step = WheelExtraRowRules.SLOT_SPAN / ARC_SLICES_PER_SLOT;
			for (int s = 0; s < ARC_SLICES_PER_SLOT; s++) {
				double a0 = slotStart + s * step;
				double a1 = a0 + step;
				boxes.add(annularWedgeBox(innerRadius, midRadius, a0, a1));
				boxes.add(annularWedgeBox(midRadius, outerRadius, a0, a1));
			}
		}
		return boxes;
	}

	/** Screen-space boxes covering the extra-row radial arc band as drawn at {@code (centreX, centreY, scale)}. */
	public static List<Box> extraArcBoxes(int centreX, int centreY, float scale, int slots, double highlightScale) {
		List<Box> local = extraRowArcBoxes(slots, highlightScale);
		List<Box> scaled = new ArrayList<>(local.size());
		for (Box box : local) {
			scaled.add(scaledBox(box, centreX, centreY, scale));
		}
		return scaled;
	}

	private static Box annularWedgeBox(double r0, double r1, double a0, double a1) {
		double s0 = Math.sin(a0);
		double c0 = -Math.cos(a0);
		double s1 = Math.sin(a1);
		double c1 = -Math.cos(a1);
		double minX = Math.min(Math.min(s0 * r0, s0 * r1), Math.min(s1 * r0, s1 * r1));
		double maxX = Math.max(Math.max(s0 * r0, s0 * r1), Math.max(s1 * r0, s1 * r1));
		double minY = Math.min(Math.min(c0 * r0, c0 * r1), Math.min(c1 * r0, c1 * r1));
		double maxY = Math.max(Math.max(c0 * r0, c0 * r1), Math.max(c1 * r0, c1 * r1));
		for (int k = -4; k <= 8; k++) {
			double cardinal = k * (Math.PI / 2.0);
			if (cardinal > a0 && cardinal < a1) {
				double sx = Math.sin(cardinal) * r1;
				double cy = -Math.cos(cardinal) * r1;
				minX = Math.min(minX, sx);
				maxX = Math.max(maxX, sx);
				minY = Math.min(minY, cy);
				maxY = Math.max(maxY, cy);
			}
		}
		int left = (int) Math.floor(minX);
		int right = (int) Math.ceil(maxX);
		int top = (int) Math.floor(minY);
		int bottom = (int) Math.ceil(maxY);
		return new Box(left, top, right - left, bottom - top);
	}

	/**
	 * What the ring draws, from its centre: an icon per sector and, where the sector has a key label, its label.
	 * {@code labelWidths[i]} is the label's width, or -1 for a sector with none.
	 */
	public static List<Box> ring(int sectors, int[] labelWidths, int lineHeight, boolean counterClockwise) {
		return ring(sectors, labelWidths, lineHeight, counterClockwise, ICON_RADIUS, DIGIT_RADIUS);
	}

	/** {@link #ring(int, int[], int, boolean)} for a look whose icons and labels sit at these radii. */
	public static List<Box> ring(int sectors, int[] labelWidths, int lineHeight, boolean counterClockwise, double iconRadius,
			double digitRadius) {
		List<Box> boxes = new ArrayList<>();
		for (int i = 0; i < sectors; i++) {
			double[] icon = sectorOffset(i, sectors, iconRadius, counterClockwise);
			boxes.add(new Box((int) Math.floor(icon[0]) - ICON_SIZE / 2, (int) Math.floor(icon[1]) - ICON_SIZE / 2, ICON_SIZE, ICON_SIZE));
			if (labelWidths[i] >= 0) {
				double[] label = sectorOffset(i, sectors, digitRadius, counterClockwise);
				boxes.add(new Box((int) Math.floor(label[0]) - labelWidths[i] / 2, (int) Math.floor(label[1]) - lineHeight / 2,
						labelWidths[i] + 1, lineHeight + 1));
			}
		}
		return boxes;
	}

	/** What an add-on's row draws under the ring: its radial arc band, icons, key labels and title (WheelExtraRowRules), from the centre. */
	public static List<Box> extraRow(int slots, int[] labelWidths, int titleWidth, int lineHeight, double highlightScale) {
		List<Box> boxes = new ArrayList<>(extraRowArcBoxes(slots, highlightScale));
		boolean labels = addExtraSlots(boxes, slots, labelWidths, lineHeight, WheelExtraRowRules.ICON_RADIUS, EXTRA_LABEL_RADIUS);
		int titleY = extraTitleOffset(labels, lineHeight, highlightScale);
		boxes.add(new Box(-titleWidth / 2, titleY, titleWidth + 1, lineHeight + 1));
		return boxes;
	}

	/** The same in the R775 look: the arc in the outer band as far as its hovered slot grows, its icons and numbers, no title. */
	public static List<Box> extraRowR775(int slots, int[] labelWidths, int lineHeight) {
		List<Box> boxes = new ArrayList<>(arcBoxes(slots, WheelRingStyle.OUTER_FROM,
				WheelRingStyle.OUTER_TO + WheelRingStyle.HOVERED_GROWTH));
		addExtraSlots(boxes, slots, labelWidths, lineHeight, WheelRingStyle.OUTER_ICONS, WheelRingStyle.OUTER_NUMBERS);
		return boxes;
	}

	/**
	 * Where the R775 look's wheel stands and which of its numbers have room.
	 *
	 * @param innerNumbers how far from the centre the abilities' numbers are, at scale 1
	 * @param outerNumbers whether the outer band's are drawn
	 * @param overSkillBar whether it lies over the skill bar, which is not drawn meanwhile: on a small screen only
	 */
	public record R775Placement(Placement placement, double innerNumbers, boolean outerNumbers, boolean overSkillBar) {}

	/**
	 * Places the R775 look's wheel: at its full size in the screen's middle, off the skill bar and above the line over the
	 * hotbar, further up or smaller where that has no room; on a screen under {@link WheelRingStyle#SMALL_SCREEN_HEIGHT} at
	 * {@link WheelRingStyle#SMALL_SCALE} or {@link WheelRingStyle#SMALL_SCALE_TWO_RINGS} over the crosshair, wherever the bar is.
	 *
	 * @param lineTop    the top of the line over the hotbar (HotbarLine)
	 * @param numbers    for each ability the width of its number, -1 for none
	 * @param arcNumbers the same for each slot of the bar's extra row
	 * @param secondRing whether an add-on's ring is shown
	 * @param lineHeight the font's
	 */
	public static R775Placement placeR775(int screenWidth, int screenHeight, int lineTop, List<Box> bars, int[] numbers,
			int[] arcNumbers, boolean secondRing, int lineHeight) {
		boolean outerBand = secondRing || arcNumbers.length > 0;
		if (screenHeight < WheelRingStyle.SMALL_SCREEN_HEIGHT) {
			return placeSmallR775(screenWidth, screenHeight, lineTop, bars, numbers, outerBand, lineHeight);
		}
		double innerNumbers = outerBand ? WheelRingStyle.INNER_NUMBERS_IN_HOLLOW : WheelRingStyle.INNER_NUMBERS;
		int foot = lineTop - LINE_AIR;
		List<Box> ring = ring(numbers.length, numbers, lineHeight, true, WheelRingStyle.INNER_ICONS, innerNumbers);
		Placement placement = place(screenWidth, screenHeight, foot, bars, ring, extraRowR775(arcNumbers.length, arcNumbers, lineHeight),
				secondRing ? WheelRingRules.R775.discRadius() : (int) WheelRingStyle.REACH);
		boolean outerNumbers = placement.scale() == 1.0F;
		if (!outerNumbers && outerBand) {
			// larger without the outer band's numbers
			int[] none = new int[arcNumbers.length];
			Arrays.fill(none, -1);
			placement = place(screenWidth, screenHeight, foot, bars, ring, extraRowR775(none.length, none, lineHeight),
					secondRing ? (int) WheelRingStyle.OUTER_TO + WheelRingStyle.HOVERED_GROWTH : (int) WheelRingStyle.REACH);
		}
		return new R775Placement(placement, innerNumbers, outerNumbers, false);
	}

	/** The small wheel: its icons and numbers keep above the line over the hotbar, the sectors' translucent edge may go under it. */
	private static R775Placement placeSmallR775(int screenWidth, int screenHeight, int lineTop, List<Box> bars, int[] numbers,
			boolean outerBand, int lineHeight) {
		float scale = outerBand ? WheelRingStyle.SMALL_SCALE_TWO_RINGS : WheelRingStyle.SMALL_SCALE;
		int middleY = screenHeight / 2;
		int numbersBottom = bottom(numberBoxes(numbers, WheelRingStyle.SMALL_INNER_NUMBERS, lineHeight));
		boolean hollow = outerBand || middleY + numbersBottom - lineTop > WheelRingStyle.SMALL_MOST_RISE;
		int iconsBottom = (int) Math.ceil((outerBand ? WheelRingStyle.OUTER_ICONS : WheelRingStyle.INNER_ICONS) * scale) + ICON_SIZE / 2;
		int legible = hollow ? iconsBottom : Math.max(iconsBottom, numbersBottom);
		int disc = (int) Math.ceil((outerBand ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) * scale + WheelRingStyle.HOVERED_GROWTH
				+ WheelRingStyle.LINE_PIXELS);
		int centreX = screenWidth / 2;
		int centreY = Math.max(disc, middleY - Math.max(0, middleY + legible - lineTop));
		Placement placement = new Placement(centreX, centreY, scale, new Box(centreX - disc, centreY - disc, 2 * disc, 2 * disc));
		double drawn = hollow ? disc : WheelRingStyle.SMALL_INNER_NUMBERS + WheelRingStyle.NUMBER_HALF;
		return new R775Placement(placement,
				hollow ? WheelRingStyle.INNER_NUMBERS_IN_HOLLOW : WheelRingStyle.SMALL_INNER_NUMBERS / scale, false,
				covers(centreX, centreY, drawn, bars));
	}

	/**
	 * Places the classic look's wheel with an add-on's ring round it: over the crosshair, wherever the skill bar is, and up
	 * from there only as far as what is read needs to keep above the line over the hotbar. Without room for that at full size
	 * it is as large as it can be above that line.
	 *
	 * @param lineTop  the top of the line over the hotbar (HotbarLine)
	 * @param ringFoot the lower edge of the add-on's lowest icon or number, from the centre at scale 1
	 * @param row      the bar's extra row ({@link #extraRow}), empty for none
	 */
	public static Placement placeClassicWithRing(int screenWidth, int screenHeight, int lineTop, int ringFoot, List<Box> ring,
			List<Box> row) {
		int disc = WheelRingRules.CLASSIC.discRadius();
		int centreX = screenWidth / 2;
		int middleY = screenHeight / 2;
		int centreY = middleY - Math.max(0, middleY + Math.max(ringFoot, Math.max(bottom(ring), bottom(row))) - lineTop);
		if (centreX >= disc && centreY >= disc) {
			return new Placement(centreX, centreY, 1.0F, new Box(centreX - disc, centreY - disc, 2 * disc, 2 * disc));
		}
		return place(screenWidth, screenHeight, lineTop - LINE_AIR, List.of(), ring, row, disc);
	}

	/** Whether a wheel that goes {@code reach} GUI units of the screen from its centre lies over the skill bar. */
	public static boolean covers(int centreX, int centreY, double reach, List<Box> bars) {
		return !clear(centreX, centreY, bars, reach, List.of());
	}

	/** The abilities' numbers as the R775 look draws them, their letters' shadow included, from the centre. */
	private static List<Box> numberBoxes(int[] widths, double distance, int lineHeight) {
		List<Box> boxes = new ArrayList<>(widths.length);
		for (int i = 0; i < widths.length; i++) {
			if (widths[i] >= 0) {
				int[] middle = pointAt(0, 0, 1.0F, WheelRingRules.abilitySector(i, widths.length).middle(), distance);
				boxes.add(new Box(middle[0] - widths[i] / 2, middle[1] - lineHeight / 2, widths[i] + 1, lineHeight - 1));
			}
		}
		return boxes;
	}

	private static int bottom(List<Box> boxes) {
		int bottom = 0;
		for (Box box : boxes) {
			bottom = Math.max(bottom, box.bottom());
		}
		return bottom;
	}

	/** Adds the icons and the key labels of the row's slots; gives whether a slot has a label. */
	private static boolean addExtraSlots(List<Box> boxes, int slots, int[] labelWidths, int lineHeight, double iconRadius,
			double labelRadius) {
		boolean labels = false;
		for (int i = 0; i < slots; i++) {
			double[] icon = WheelExtraRowRules.slotPoint(i, slots, iconRadius);
			boxes.add(new Box((int) Math.floor(icon[0]) - ICON_SIZE / 2, (int) Math.floor(icon[1]) - ICON_SIZE / 2,
					ICON_SIZE, ICON_SIZE));
			if (labelWidths[i] >= 0) {
				labels = true;
				double[] at = WheelExtraRowRules.slotPoint(i, slots, labelRadius);
				boxes.add(new Box((int) Math.floor(at[0]) - labelWidths[i] / 2, (int) Math.floor(at[1]) - lineHeight / 2,
						labelWidths[i] + 1, lineHeight + 1));
			}
		}
		return labels;
	}

	/** Union bounding rectangle of a non-empty list of boxes, or an empty box at the origin. */
	public static Box envelope(List<Box> boxes) {
		if (boxes.isEmpty()) {
			return new Box(0, 0, 0, 0);
		}
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		for (Box box : boxes) {
			minX = Math.min(minX, box.x);
			minY = Math.min(minY, box.y);
			maxX = Math.max(maxX, box.x + box.width);
			maxY = Math.max(maxY, box.y + box.height);
		}
		return new Box(minX, minY, maxX - minX, maxY - minY);
	}

	/**
	 * Places and scales the wheel so it stays within the viewport and never overlaps the skill bar.
	 * Keeps the original unscaled placement as the first candidate whenever it stays on screen and clears the bar;
	 * otherwise tries an in-viewport unscaled clear placement, and only shrinks on small viewports where full size cannot fit.
	 */
	public static Placement place(int screenWidth, int screenHeight, List<Box> bars, List<Box> ring, List<Box> row) {
		return place(screenWidth, screenHeight, bars, ring, row, DISC_RADIUS);
	}

	/** {@link #place(int, int, List, List, List)} for a look whose ring fills a disc of {@code discRadius}. */
	public static Placement place(int screenWidth, int screenHeight, List<Box> bars, List<Box> ring, List<Box> row,
			int discRadius) {
		return place(screenWidth, screenHeight, screenHeight, bars, ring, row, discRadius);
	}

	/**
	 * The same for a wheel that also keeps above {@code foot}, where the line over the hotbar names what is pointed at: with
	 * room it still stands in the middle of the whole screen.
	 */
	public static Placement place(int screenWidth, int screenHeight, int foot, List<Box> bars, List<Box> ring, List<Box> row,
			int discRadius) {
		int middleX = screenWidth / 2;
		int middleY = screenHeight / 2;
		if (ring.isEmpty() && row.isEmpty()) {
			return new Placement(middleX, middleY, 1.0F, new Box(middleX, middleY, 0, 0), true);
		}

		int minX = ring.isEmpty() ? Integer.MAX_VALUE : -discRadius;
		int maxX = ring.isEmpty() ? Integer.MIN_VALUE : discRadius;
		int minY = ring.isEmpty() ? Integer.MAX_VALUE : -discRadius;
		int maxY = ring.isEmpty() ? Integer.MIN_VALUE : discRadius;
		for (Box box : ring) {
			minX = Math.min(minX, box.x);
			maxX = Math.max(maxX, box.x + box.width);
			minY = Math.min(minY, box.y);
			maxY = Math.max(maxY, box.y + box.height);
		}
		for (Box box : row) {
			minX = Math.min(minX, box.x);
			maxX = Math.max(maxX, box.x + box.width);
			minY = Math.min(minY, box.y);
			maxY = Math.max(maxY, box.y + box.height);
		}
		double radius = ring.isEmpty() ? 0 : Math.max(discRadius, radius(ring));

		int[] legacy = legacyCentre(screenWidth, foot, middleY, bars, ring, row);
		Box legacyBounds = boundsAt(legacy[0], legacy[1], 1.0F, minX, maxX, minY, maxY);
		if (insideViewport(legacyBounds, screenWidth, foot, 0)
				&& clear(legacy[0], legacy[1], bars, radius, row)) {
			return new Placement(legacy[0], legacy[1], 1.0F, legacyBounds, true);
		}

		int loX = Math.max(0, -minX);
		int hiX = Math.min(screenWidth, screenWidth - maxX);
		int loY = Math.max(0, -minY);
		int hiY = Math.min(foot, foot - maxY);
		if (loX <= hiX && loY <= hiY) {
			if (bars.isEmpty()) {
				int cx = clamp(middleX, loX, hiX);
				int cy = clamp(middleY, loY, hiY);
				return new Placement(cx, cy, 1.0F, boundsAt(cx, cy, 1.0F, minX, maxX, minY, maxY), false);
			}
			long bestDistance = Long.MAX_VALUE;
			int bestX = middleX;
			int bestY = middleY;
			for (int cx = loX; cx <= hiX; cx++) {
				long dx = (long) cx - middleX;
				if (dx * dx >= bestDistance) {
					continue;
				}
				for (int cy = loY; cy <= hiY; cy++) {
					long dy = (long) cy - middleY;
					long distance = dx * dx + dy * dy;
					if (distance >= bestDistance) {
						continue;
					}
					if (clear(cx, cy, bars, radius, row)) {
						bestDistance = distance;
						bestX = cx;
						bestY = cy;
					}
				}
			}
			if (bestDistance < Long.MAX_VALUE) {
				return new Placement(bestX, bestY, 1.0F, boundsAt(bestX, bestY, 1.0F, minX, maxX, minY, maxY), false);
			}
		}

		Box barEnvelope = bars.isEmpty() ? null : envelope(bars);
		int edge = Math.min(MARGIN, Math.min(screenWidth, foot) / 8);
		int[][] regions = barEnvelope == null
				? new int[][] { { edge, edge, screenWidth - edge, foot - edge } }
				: new int[][] {
						{ barEnvelope.right() + MARGIN, edge, screenWidth - edge, foot - edge },
						{ edge, barEnvelope.bottom() + MARGIN, screenWidth - edge, foot - edge },
						{ edge, edge, barEnvelope.x() - MARGIN, foot - edge },
						{ edge, edge, screenWidth - edge, barEnvelope.y() - MARGIN }
				};

		Placement bestScaled = null;
		long bestScaledDistance = Long.MAX_VALUE;
		for (int[] region : regions) {
			int rLeft = region[0];
			int rTop = region[1];
			int rRight = region[2];
			int rBottom = region[3];
			if (rRight - rLeft < 4 || rBottom - rTop < 4) {
				continue;
			}
			float lo = 0.0F;
			float hi = 1.0F;
			Placement regionBest = null;
			for (int step = 0; step < 24; step++) {
				float mid = 0.5F * (lo + hi);
				Placement candidate = tryRegionAtScale(mid, rLeft, rTop, rRight, rBottom,
						screenWidth, foot, edge, middleX, middleY,
						minX, maxX, minY, maxY, radius, barEnvelope, bars, row);
				if (candidate != null) {
					regionBest = candidate;
					lo = mid;
				}
				else {
					hi = mid;
				}
			}
			if (regionBest != null) {
				long dx = (long) regionBest.centreX() - middleX;
				long dy = (long) regionBest.centreY() - middleY;
				long distance = dx * dx + dy * dy;
				if (bestScaled == null
						|| regionBest.scale() > bestScaled.scale() + 1.0e-4F
						|| Math.abs(regionBest.scale() - bestScaled.scale()) <= 1.0e-4F && distance < bestScaledDistance) {
					bestScaled = regionBest;
					bestScaledDistance = distance;
				}
			}
		}
		if (bestScaled != null) {
			return bestScaled;
		}
		return new Placement(middleX, middleY, 1.0F, boundsAt(middleX, middleY, 1.0F, minX, maxX, minY, maxY), true);
	}

	/** The wheel's centre coordinates from {@link #place(int, int, List, List, List)}. */
	public static int[] centre(int screenWidth, int screenHeight, List<Box> bars, List<Box> ring, List<Box> row) {
		Placement placement = place(screenWidth, screenHeight, bars, ring, row);
		return new int[] { placement.centreX(), placement.centreY() };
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

	private static int[] legacyCentre(int screenWidth, int screenHeight, int middleY, List<Box> bars, List<Box> ring, List<Box> row) {
		int middleX = screenWidth / 2;
		double radius = radius(ring);
		if (bars.isEmpty() || ring.isEmpty() && row.isEmpty() || clear(middleX, middleY, bars, radius, row)) {
			return new int[] { middleX, middleY };
		}
		int minX = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxY = Integer.MIN_VALUE;
		for (Box box : ring) {
			minX = Math.min(minX, box.x);
			maxX = Math.max(maxX, box.x + box.width);
			minY = Math.min(minY, box.y);
			maxY = Math.max(maxY, box.y + box.height);
		}
		for (Box box : row) {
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
				long dx = (long) cx - middleX;
				long dy = (long) cy - middleY;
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

	private static int outside(int centre, int low, int high, int size) {
		return Math.max(0, -(centre + low)) + Math.max(0, centre + high - size);
	}

	private static Placement tryRegionAtScale(float scale, int rLeft, int rTop, int rRight, int rBottom,
			int screenWidth, int screenHeight, int edge, int middleX, int middleY,
			int minX, int maxX, int minY, int maxY, double radius,
			Box barEnvelope, List<Box> bars, List<Box> row) {
		if (scale <= 0.0F) {
			return null;
		}
		int radPad = radius > 0 ? (int) Math.ceil(radius * (double) scale) : 0;
		int extLeft = Math.min((int) Math.floor(minX * (double) scale) - 1, -radPad);
		int extRight = Math.max((int) Math.ceil(maxX * (double) scale) + 1, radPad);
		int extTop = Math.min((int) Math.floor(minY * (double) scale) - 1, -radPad);
		int extBottom = Math.max((int) Math.ceil(maxY * (double) scale) + 1, radPad);
		int minCx = rLeft - extLeft;
		int maxCx = rRight - extRight;
		int minCy = rTop - extTop;
		int maxCy = rBottom - extBottom;
		if (minCx > maxCx || minCy > maxCy) {
			return null;
		}
		int cx = clamp(middleX, minCx, maxCx);
		int cy = clamp(middleY, minCy, maxCy);
		Box bounds = boundsAt(cx, cy, scale, minX, maxX, minY, maxY);
		if (!insideViewport(bounds, screenWidth, screenHeight, edge)
				|| !clearScaled(cx, cy, scale, bounds, barEnvelope, bars, radius, row)) {
			return null;
		}
		return new Placement(cx, cy, scale, bounds, false);
	}

	private static boolean clearScaled(int centreX, int centreY, float scale, Box wheelBounds,
			Box barEnvelope, List<Box> bars, double unscaledRadius, List<Box> row) {
		if (barEnvelope == null) {
			return true;
		}
		if (wheelBounds.overlaps(barEnvelope, MARGIN)) {
			return false;
		}
		double keep = unscaledRadius * (double) scale + MARGIN;
		for (Box bar : bars) {
			double dx = Math.max(Math.max(bar.x - centreX, 0), centreX - (bar.x + bar.width));
			double dy = Math.max(Math.max(bar.y - centreY, 0), centreY - (bar.y + bar.height));
			if (unscaledRadius > 0 && dx * dx + dy * dy < keep * keep) {
				return false;
			}
			for (Box box : row) {
				if (scaledBox(box, centreX, centreY, scale).overlaps(bar, MARGIN)) {
					return false;
				}
			}
		}
		return true;
	}

	private static Box boundsAt(int centreX, int centreY, float scale, int minX, int maxX, int minY, int maxY) {
		int left = centreX + (int) Math.floor(minX * (double) scale);
		int right = centreX + (int) Math.ceil(maxX * (double) scale);
		int top = centreY + (int) Math.floor(minY * (double) scale);
		int bottom = centreY + (int) Math.ceil(maxY * (double) scale);
		return new Box(left, top, right - left, bottom - top);
	}

	private static Box scaledBox(Box local, int centreX, int centreY, float scale) {
		int left = centreX + (int) Math.floor(local.x * (double) scale);
		int right = centreX + (int) Math.ceil((local.x + local.width) * (double) scale);
		int top = centreY + (int) Math.floor(local.y * (double) scale);
		int bottom = centreY + (int) Math.ceil((local.y + local.height) * (double) scale);
		return new Box(left, top, right - left, bottom - top);
	}

	private static boolean insideViewport(Box box, int screenWidth, int screenHeight, int edge) {
		return box.x >= edge && box.y >= edge
				&& box.x + box.width <= screenWidth - edge
				&& box.y + box.height <= screenHeight - edge;
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
