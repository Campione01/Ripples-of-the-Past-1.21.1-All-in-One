package rotp.core.client.input.controlscheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import rotp.core.client.ui.WheelRingStyle;
import rotp.core.client.ui.hud_power.SkillSprite;

/**
 * Where and at what scale the ability selection wheel is drawn, how hover/click targets respect mouse-ignore state,
 * and when the cursor goes to its centre. In both looks the wheel stands in the middle of the screen, over the crosshair; the
 * skill bar is not drawn while it is open and takes no room from it. Where the wheel would leave the screen there, or lie on
 * the line over the hotbar, it moves by the least it can, and it shrinks only where no place holds its full size.
 */
public final class WheelPlacementRules {
	public static final double ICON_RADIUS = 75;
	public static final double DIGIT_RADIUS = 90;
	public static final int ICON_SIZE = 16;
	/** Radius of the opaque radial disc (64.52 px in ability_wheel.png) at the hovered sector's 1.1x scale. */
	public static final int DISC_RADIUS = 71;
	/** Where the add-on row's key labels sit, past the arc's outer edge. */
	public static final double EXTRA_LABEL_RADIUS = WheelExtraRowRules.OUTER_RADIUS + 12;
	/** Clearance kept inside the viewport edges by a wheel that had to shrink. */
	public static final int MARGIN = 2;
	private static final int ARC_SLICES_PER_SLOT = 4;
	/** Between the wheel and the line over the hotbar that names what is pointed at. */
	private static final int LINE_AIR = 2;
	/** The same under what is read on an add-on's ring in the classic look, where the screen has the room. */
	private static final int CLASSIC_RING_LINE_AIR = 4;
	/** From an icon's middle to the far edge of the padlock over its corner. */
	private static final int PADLOCK_REACH = SkillSprite.PADLOCK_X + SkillSprite.PADLOCK.width - SkillSprite.ICON_OFFSET - ICON_SIZE / 2;

	private WheelPlacementRules() {}

	/** A rectangle in GUI units; relative to the wheel's centre for the ring/row, on the screen for the placement's bounds. */
	public record Box(int x, int y, int width, int height) {
		public int right() {
			return x + width;
		}

		public int bottom() {
			return y + height;
		}

		Box moved(int dx, int dy) {
			return new Box(x + dx, y + dy, width, height);
		}
	}

	/** Chosen centre, uniform scale (1.0 at normal sizes) and full screen-space bounds. */
	public record Placement(int centreX, int centreY, float scale, Box bounds) {}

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
	 * Whether the wheel moves the OS cursor to its centre: when it opens off the screen's middle, where the game has just put
	 * the released cursor. A resize leaves the cursor where the player has it.
	 */
	public static boolean shouldMoveCursorToCentre(boolean firstOpen, Placement placement, int screenWidth, int screenHeight) {
		return firstOpen && (placement.centreX() != screenWidth / 2 || placement.centreY() != screenHeight / 2);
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

	/** The scale of the R775 look's numbers on a wheel of this scale: whole, so that their pixels stay whole, while the rings hold them. */
	public static float numberScale(float wheelScale) {
		return wheelScale >= WheelRingStyle.SMALL_SCALE_TWO_RINGS ? 1.0F : wheelScale;
	}

	/** The same for its icons, in one step down to what the narrow bands of two rings hold. */
	public static float iconScale(float wheelScale) {
		return wheelScale >= WheelRingStyle.SMALL_SCALE ? 1.0F
				: wheelScale >= WheelRingStyle.SMALL_SCALE_TWO_RINGS ? WheelRingStyle.SMALL_ICONS_TWO_RINGS / (float) ICON_SIZE : wheelScale;
	}

	/**
	 * How far the R775 look's padlock goes in over its icon on a place of the outer band, in GUI units: where the icons are
	 * larger than the wheel's own scale it would stand over the band's edge.
	 */
	public static int outerPadlockInset(float wheelScale) {
		return Math.round(PADLOCK_REACH * (iconScale(wheelScale) - wheelScale));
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
	 */
	public record R775Placement(Placement placement, double innerNumbers, boolean outerNumbers) {}

	/**
	 * Places the R775 look's wheel: at its full size over the crosshair and above the line over the hotbar, further up or
	 * smaller where that has no room; on a screen under {@link WheelRingStyle#SMALL_SCREEN_HEIGHT} at
	 * {@link WheelRingStyle#SMALL_SCALE} or {@link WheelRingStyle#SMALL_SCALE_TWO_RINGS}.
	 *
	 * @param lineTop    the top of the line over the hotbar (HotbarLine)
	 * @param numbers    for each ability the width of its number, -1 for none
	 * @param arcNumbers the same for each slot of the bar's extra row
	 * @param secondRing whether an add-on's ring is shown
	 * @param lineHeight the font's
	 */
	public static R775Placement placeR775(int screenWidth, int screenHeight, int lineTop, int[] numbers, int[] arcNumbers,
			boolean secondRing, int lineHeight) {
		boolean outerBand = secondRing || arcNumbers.length > 0;
		if (screenHeight < WheelRingStyle.SMALL_SCREEN_HEIGHT) {
			return placeSmallR775(screenWidth, screenHeight, lineTop, numbers, outerBand, lineHeight);
		}
		double innerNumbers = outerBand ? WheelRingStyle.INNER_NUMBERS_IN_HOLLOW : WheelRingStyle.INNER_NUMBERS;
		int foot = lineTop - LINE_AIR;
		List<Box> ring = ring(numbers.length, numbers, lineHeight, true, WheelRingStyle.INNER_ICONS, innerNumbers);
		Placement placement = place(screenWidth, screenHeight, foot, ring, extraRowR775(arcNumbers.length, arcNumbers, lineHeight),
				secondRing ? WheelRingRules.R775.discRadius() : (int) WheelRingStyle.REACH);
		boolean outerNumbers = placement.scale() == 1.0F;
		if (!outerNumbers && outerBand) {
			// larger without the outer band's numbers
			int[] none = new int[arcNumbers.length];
			Arrays.fill(none, -1);
			placement = place(screenWidth, screenHeight, foot, ring, extraRowR775(none.length, none, lineHeight),
					secondRing ? (int) WheelRingStyle.OUTER_TO + WheelRingStyle.HOVERED_GROWTH : (int) WheelRingStyle.REACH);
		}
		return new R775Placement(placement, innerNumbers, outerNumbers);
	}

	/** The small wheel: its icons and numbers keep above the line over the hotbar, the sectors' translucent edge may go under it. */
	private static R775Placement placeSmallR775(int screenWidth, int screenHeight, int lineTop, int[] numbers, boolean outerBand,
			int lineHeight) {
		float scale = outerBand ? WheelRingStyle.SMALL_SCALE_TWO_RINGS : WheelRingStyle.SMALL_SCALE;
		int middleY = screenHeight / 2;
		int numbersBottom = bottom(numberBoxes(numbers, WheelRingStyle.SMALL_INNER_NUMBERS, lineHeight));
		boolean hollow = outerBand || middleY + numbersBottom - lineTop > WheelRingStyle.SMALL_MOST_RISE;
		int iconsBottom = (int) Math.ceil((outerBand ? WheelRingStyle.OUTER_ICONS : WheelRingStyle.INNER_ICONS) * scale)
				+ (int) Math.ceil(ICON_SIZE * iconScale(scale) / 2);
		int legible = hollow ? iconsBottom : Math.max(iconsBottom, numbersBottom);
		int disc = (int) Math.ceil((outerBand ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) * scale + WheelRingStyle.HOVERED_GROWTH
				+ WheelRingStyle.LINE_PIXELS);
		int centreX = screenWidth / 2;
		int centreY = Math.max(disc, middleY - Math.max(0, middleY + legible - lineTop));
		Placement placement = new Placement(centreX, centreY, scale, new Box(centreX - disc, centreY - disc, 2 * disc, 2 * disc));
		return new R775Placement(placement,
				hollow ? WheelRingStyle.INNER_NUMBERS_IN_HOLLOW : WheelRingStyle.SMALL_INNER_NUMBERS / scale, false);
	}

	/**
	 * Places the classic look's wheel with an add-on's ring round it: over the crosshair, and up from there only as far as
	 * what is read needs to keep above the line over the hotbar, with some air as long as there is room for it. Without room
	 * at full size it is as large as it can be above that line.
	 *
	 * @param lineTop  the top of the line over the hotbar (HotbarLine)
	 * @param ringFoot the lower edge of the add-on's lowest icon or number, from the centre at scale 1
	 * @param row      the bar's extra row ({@link #extraRow}), empty for none
	 */
	public static Placement placeClassicWithRing(int screenWidth, int screenHeight, int lineTop, int ringFoot, List<Box> ring,
			List<Box> row) {
		int disc = WheelRingRules.CLASSIC.discRadius();
		int centreX = screenWidth / 2;
		int lowest = lineTop - Math.max(ringFoot, Math.max(bottom(ring), bottom(row)));
		int middleY = screenHeight / 2;
		if (centreX >= disc && Math.min(middleY, lowest) >= disc) {
			int centreY = Math.min(middleY, Math.max(disc, lowest - CLASSIC_RING_LINE_AIR));
			return new Placement(centreX, centreY, 1.0F, new Box(centreX - disc, centreY - disc, 2 * disc, 2 * disc));
		}
		return place(screenWidth, screenHeight, lineTop - LINE_AIR, ring, row, disc);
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

	/**
	 * Places the classic look's wheel, or one of its kind with an extra row: over the crosshair at full size, moved by the least
	 * it can where it would leave the screen, smaller only where the screen does not hold it.
	 */
	public static Placement place(int screenWidth, int screenHeight, List<Box> ring, List<Box> row) {
		return place(screenWidth, screenHeight, screenHeight, ring, row, DISC_RADIUS);
	}

	/**
	 * The same for a wheel that fills a disc of {@code discRadius} and keeps above {@code foot}, where the line over the hotbar
	 * names what is pointed at: with room it still stands in the middle of the whole screen.
	 */
	private static Placement place(int screenWidth, int screenHeight, int foot, List<Box> ring, List<Box> row, int discRadius) {
		int middleX = screenWidth / 2;
		int middleY = screenHeight / 2;
		if (ring.isEmpty() && row.isEmpty()) {
			return new Placement(middleX, middleY, 1.0F, new Box(middleX, middleY, 0, 0));
		}
		int minX = -discRadius;
		int maxX = discRadius;
		int minY = -discRadius;
		int maxY = discRadius;
		for (List<Box> drawn : List.of(ring, row)) {
			for (Box box : drawn) {
				minX = Math.min(minX, box.x);
				maxX = Math.max(maxX, box.right());
				minY = Math.min(minY, box.y);
				maxY = Math.max(maxY, box.bottom());
			}
		}
		float scale = 1.0F;
		int edge = 0;
		if (maxX - minX > screenWidth || maxY - minY > foot) {
			edge = MARGIN;
			// rounded outwards to whole units the wheel may be up to two larger
			float room = Math.min((screenWidth - 2 * edge - 2) / (float) (maxX - minX), (foot - 2 * edge - 2) / (float) (maxY - minY));
			if (room <= 0) {
				return new Placement(middleX, middleY, 1.0F, boundsAt(middleX, middleY, 1.0F, minX, maxX, minY, maxY));
			}
			scale = Math.min(room, 1.0F);
		}
		Box about = boundsAt(0, 0, scale, minX, maxX, minY, maxY);
		int centreX = clamp(middleX, edge - about.x, screenWidth - edge - about.right());
		int centreY = clamp(middleY, edge - about.y, foot - edge - about.bottom());
		return new Placement(centreX, centreY, scale, about.moved(centreX, centreY));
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

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
