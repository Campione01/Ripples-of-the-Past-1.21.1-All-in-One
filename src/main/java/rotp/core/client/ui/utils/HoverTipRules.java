package rotp.core.client.ui.utils;

import java.util.Objects;

import javax.annotation.Nullable;

/**
 * The hover box's numbers and timing (R773 text rules): it shows once the pointer has rested 1.5 s on an item's small
 * text, beside the pointer, on the page's own colour. Kept apart from the drawing so it can be checked without a game.
 */
public final class HoverTipRules {
	public static final long DELAY_MILLIS = 1500L;
	public static final int MAX_WIDTH = 160;
	public static final int PADDING = 4;
	public static final int BORDER = 1;
	public static final int OFFSET = 8;
	public static final int BACKGROUND_ALPHA = 0xC8;
	public static final int LINE_HEIGHT = 10;
	/** The widest a line of text may be inside the box. */
	public static final int TEXT_WIDTH = MAX_WIDTH - 2 * (PADDING + BORDER);

	private HoverTipRules() {}

	/** The page's colour at the box's opacity. */
	public static int background(int pageColor) {
		return BACKGROUND_ALPHA << 24 | pageColor & 0xFFFFFF;
	}

	public static int boxWidth(int widestLine) {
		return Math.min(widestLine, TEXT_WIDTH) + 2 * (PADDING + BORDER);
	}

	public static int boxHeight(int lines) {
		return lines * LINE_HEIGHT - 1 + 2 * (PADDING + BORDER);
	}

	/**
	 * One axis of the box's corner: {@link #OFFSET} past the pointer, or before it when the box would leave the screen
	 * there; never off the screen's near edge.
	 */
	public static int place(int pointer, int size, int screen) {
		int at = pointer + OFFSET;
		if (at + size > screen) {
			at = pointer - OFFSET - size;
		}
		return Math.max(0, Math.min(at, screen - size));
	}

	/**
	 * When the box shows. Leaving the item starts the count again; a click, a scroll or a drag hides the box until the
	 * pointer has left the item.
	 */
	public static final class Timer {
		@Nullable private Object on;
		private long since;
		private boolean cancelled;

		/** The item under the pointer this frame (null for none); whether its box shows now. */
		public boolean step(@Nullable Object item, long now) {
			if (!Objects.equals(item, on)) {
				on = item;
				since = now;
				cancelled = false;
			}
			return on != null && !cancelled && now - since >= DELAY_MILLIS;
		}

		public void cancel() {
			cancelled = true;
		}
	}
}
