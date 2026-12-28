package rotp.core.client.ui.hud_layout;

/**
 * Anchors, stored offsets and scale. A placed element is stored as its pivot's offset from its anchor point in GUI
 * pixels, and a scale; this turns that into the box it is drawn in, and a box back into the offset. The scale drawn is
 * a whole number of screen pixels per sprite pixel, so sprites and the font stay crisp.
 */
public final class HudPlacementMath {
	public static final float MIN_SCALE = 0.5F;
	public static final float MAX_SCALE = 2.0F;
	/** Stored offsets are kept within this many GUI pixels of the anchor. */
	public static final int MAX_OFFSET = 4096;

	private HudPlacementMath() {}

	/** The player's scale as steps of 1/G: k with k / G the scale drawn, between ceil(G/2) and 2G. */
	public static int scaleSteps(float scale, int guiScale) {
		int g = Math.max(1, guiScale);
		float s = Float.isFinite(scale) ? Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale)) : 1.0F;
		int k = Math.round(s * g);
		return Math.max(Math.max(1, (g + 1) / 2), Math.min(2 * g, k));
	}

	public static float effectiveScale(float scale, int guiScale) {
		return scaleSteps(scale, guiScale) / (float) Math.max(1, guiScale);
	}

	/** A length at {@code steps} / G, in the whole GUI pixels that hold all of it. */
	public static int scaled(int length, int steps, int guiScale) {
		return Math.ceilDiv(length * steps, Math.max(1, guiScale));
	}

	/** Whether an outward anchor sits left of the hotbar this frame, where x runs the other way. */
	public static boolean mirrored(HudAnchor anchor, HudFrame frame) {
		if (!anchor.outward()) {
			return false;
		}
		return switch (anchor.ref()) {
			case HOTBAR_MAIN -> !frame.mainArmRight();
			case HOTBAR_OFF -> frame.mainArmRight();
			default -> false;
		};
	}

	public static int anchorX(HudAnchor anchor, HudBox ref, boolean mirrored) {
		float fraction = mirrored ? 1 - anchor.refX() : anchor.refX();
		return ref.x() + Math.round(fraction * ref.w());
	}

	public static int anchorY(HudAnchor anchor, HudBox ref) {
		return ref.y() + Math.round(anchor.refY() * ref.h());
	}

	public static int pivotX(HudAnchor anchor, int width, boolean mirrored) {
		float fraction = mirrored ? 1 - anchor.pivotX() : anchor.pivotX();
		return Math.round(fraction * width);
	}

	public static int pivotY(HudAnchor anchor, int height) {
		return Math.round(anchor.pivotY() * height);
	}

	/** The stored offset {dx, dy} of a box drawn at {@code box}: its pivot less the anchor point, x outward when mirrored. */
	public static int[] offsetOf(HudAnchor anchor, HudFrame frame, HudBox box) {
		boolean mirrored = mirrored(anchor, frame);
		HudBox ref = frame.ref(anchor.ref());
		int dx = box.x() + pivotX(anchor, box.w(), mirrored) - anchorX(anchor, ref, mirrored);
		int dy = box.y() + pivotY(anchor, box.h()) - anchorY(anchor, ref);
		return new int[] {mirrored ? -dx : dx, dy};
	}

	/** The box of size {@code width} x {@code height} whose pivot is at the stored offset, before clamping. */
	public static HudBox target(HudAnchor anchor, HudFrame frame, int dx, int dy, int width, int height) {
		boolean mirrored = mirrored(anchor, frame);
		HudBox ref = frame.ref(anchor.ref());
		int pivotX = anchorX(anchor, ref, mirrored) + (mirrored ? -dx : dx);
		int pivotY = anchorY(anchor, ref) + dy;
		return new HudBox(pivotX - pivotX(anchor, width, mirrored), pivotY - pivotY(anchor, height), width, height);
	}

	/** Shifted fully onto the screen; a box larger than the screen on an axis is pinned to its top or left edge. */
	public static HudBox clamp(HudBox box, int screenWidth, int screenHeight) {
		int x = box.w() >= screenWidth ? 0 : Math.max(0, Math.min(screenWidth - box.w(), box.x()));
		int y = box.h() >= screenHeight ? 0 : Math.max(0, Math.min(screenHeight - box.h(), box.y()));
		return box.at(x, y);
	}

	/** Keeps a stored offset within {@link #MAX_OFFSET}. */
	public static int clampOffset(int offset) {
		return Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, offset));
	}

	/**
	 * Scale from a corner: the box {@code steps} / G times {@code base}'s size whose corner opposite the dragged one stays
	 * where it is in {@code current}. {@code cornerRight} and {@code cornerBottom} name the dragged corner.
	 */
	public static HudBox scaledFromCorner(HudBox current, HudBox base, int steps, int guiScale, boolean cornerRight, boolean cornerBottom) {
		int width = scaled(base.w(), steps, guiScale);
		int height = scaled(base.h(), steps, guiScale);
		int x = cornerRight ? current.x() : current.right() - width;
		int y = cornerBottom ? current.y() : current.bottom() - height;
		return new HudBox(x, y, width, height);
	}

	/** The scale steps whose box, scaled from a corner, has its dragged corner nearest the pointer. */
	public static int stepsToReach(HudBox current, HudBox base, double pointerX, double pointerY, boolean cornerRight,
			boolean cornerBottom, int guiScale) {
		int g = Math.max(1, guiScale);
		int best = scaleSteps(MIN_SCALE, g);
		double nearest = Double.MAX_VALUE;
		for (int k = best; k <= scaleSteps(MAX_SCALE, g); k++) {
			HudBox box = scaledFromCorner(current, base, k, g, cornerRight, cornerBottom);
			double dx = (cornerRight ? box.right() : box.x()) - pointerX;
			double dy = (cornerBottom ? box.bottom() : box.y()) - pointerY;
			if (dx * dx + dy * dy < nearest) {
				nearest = dx * dx + dy * dy;
				best = k;
			}
		}
		return best;
	}
}
