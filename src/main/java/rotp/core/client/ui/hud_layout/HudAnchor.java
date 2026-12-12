package rotp.core.client.ui.hud_layout;

/**
 * Where an element hangs: the anchor point is the fraction ({@code refX}, {@code refY}) of a reference box, and the
 * element's pivot is the fraction ({@code pivotX}, {@code pivotY}) of its own box. A placed element is stored as the
 * pivot's offset from the anchor point. With {@code outward} (the hotbar's side slots) x runs away from the hotbar, so
 * the same offset holds for either main arm.
 */
public record HudAnchor(HudRef ref, float refX, float refY, float pivotX, float pivotY, boolean outward) {
	public static final HudAnchor TOP_LEFT = screen(0, 0);
	public static final HudAnchor TOP_CENTRE = screen(0.5F, 0);
	public static final HudAnchor TOP_RIGHT = screen(1, 0);
	public static final HudAnchor CENTRE_LEFT = screen(0, 0.5F);
	public static final HudAnchor CENTRE = screen(0.5F, 0.5F);
	public static final HudAnchor CENTRE_RIGHT = screen(1, 0.5F);
	public static final HudAnchor BOTTOM_LEFT = screen(0, 1);
	public static final HudAnchor BOTTOM_CENTRE = screen(0.5F, 1);
	public static final HudAnchor BOTTOM_RIGHT = screen(1, 1);

	/** A screen anchor whose pivot is the same fraction of the element: the nine usual corners, edges and centre. */
	public static HudAnchor screen(float fx, float fy) {
		return new HudAnchor(HudRef.SCREEN, fx, fy, fx, fy, false);
	}

	/** Centred on the reference box's centre. */
	public static HudAnchor centreOf(HudRef ref) {
		return new HudAnchor(ref, 0.5F, 0.5F, 0.5F, 0.5F, false);
	}

	/** Under the reference box, centred on it. */
	public static HudAnchor below(HudRef ref) {
		return new HudAnchor(ref, 0.5F, 1, 0.5F, 0, false);
	}

	/** Over the reference box, centred on it. */
	public static HudAnchor above(HudRef ref) {
		return new HudAnchor(ref, 0.5F, 0, 0.5F, 1, false);
	}

	/** Right of the reference box, centred on its height. */
	public static HudAnchor rightOf(HudRef ref) {
		return new HudAnchor(ref, 1, 0.5F, 0, 0.5F, false);
	}

	/** Left of the reference box, centred on its height. */
	public static HudAnchor leftOf(HudRef ref) {
		return new HudAnchor(ref, 0, 0.5F, 1, 0.5F, false);
	}

	/**
	 * In a hotbar side slot ({@link HudRef#HOTBAR_MAIN} or {@link HudRef#HOTBAR_OFF}): the element's inner edge on the
	 * slot's inner edge, bottoms level; x is measured away from the hotbar.
	 */
	public static HudAnchor outward(HudRef ref) {
		return new HudAnchor(ref, 0, 1, 0, 1, true);
	}
}
