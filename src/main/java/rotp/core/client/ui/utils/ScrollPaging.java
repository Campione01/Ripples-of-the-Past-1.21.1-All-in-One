package rotp.core.client.ui.utils;

/**
 * The arithmetic of the menu's scroll bars, shared by the paper lists and the bars drawn over a {@link Scrolling}: the
 * thumb's size and place, a page, where a key or a click on the track takes the list, and a drag. Amounts run from 0 (the
 * top) to {@code max}.
 */
public final class ScrollPaging {
	// GLFW's key codes, so that this class needs no client library
	public static final int KEY_PAGE_UP = 266;
	public static final int KEY_PAGE_DOWN = 267;
	public static final int KEY_HOME = 268;
	public static final int KEY_END = 269;

	private ScrollPaging() {}

	public static double clamp(double value, double min, double max) {
		return value < min ? min : value > max ? max : value;
	}

	/** The thumb's height on a track: the share of the content in sight, never under {@code minThumb}. */
	public static int thumb(int track, double viewport, double content, int minThumb) {
		if (track <= 0) {
			return 0;
		}
		if (content <= viewport) {
			return track;
		}
		int size = (int) (track * viewport / content);
		return Math.min(track, Math.max(minThumb, size));
	}

	/** The thumb's top, from the track's top. */
	public static int thumbTop(int track, int thumb, double amount, double max) {
		if (max <= 0) {
			return 0;
		}
		return (int) ((track - thumb) * clamp(amount, 0, max) / max);
	}

	/** A page is what is in sight: the list's own height, whatever its rows (a grid's row may hold six). */
	public static double page(double viewport) {
		return Math.max(1, viewport);
	}

	/**
	 * Where a key takes the list: Page Up and Page Down a page, Home and End either end, these two only when no text field
	 * takes them. NaN for any other key.
	 */
	public static double keyTarget(int key, double amount, double max, double page, boolean homeAndEnd) {
		return switch (key) {
			case KEY_PAGE_UP -> clamp(amount - page, 0, max);
			case KEY_PAGE_DOWN -> clamp(amount + page, 0, max);
			case KEY_HOME -> homeAndEnd ? 0 : Double.NaN;
			case KEY_END -> homeAndEnd ? max : Double.NaN;
			default -> Double.NaN;
		};
	}

	public static boolean isPagingKey(int key) {
		return key == KEY_PAGE_UP || key == KEY_PAGE_DOWN || key == KEY_HOME || key == KEY_END;
	}

	/** A click on the track {@code trackY} below its top: a page toward the click, or NaN on the thumb itself (a drag). */
	public static double trackClick(double trackY, int thumbTop, int thumb, double amount, double max, double page) {
		if (trackY < thumbTop) {
			return clamp(amount - page, 0, max);
		}
		if (trackY >= thumbTop + thumb) {
			return clamp(amount + page, 0, max);
		}
		return Double.NaN;
	}

	/** The amount after the mouse moved {@code dy} since the thumb was taken at {@code startAmount}: the thumb follows it. */
	public static double drag(double startAmount, double dy, int track, int thumb, double max) {
		int room = track - thumb;
		if (room <= 0 || max <= 0) {
			return clamp(startAmount, 0, Math.max(0, max));
		}
		return clamp(startAmount + dy * max / room, 0, max);
	}
}
