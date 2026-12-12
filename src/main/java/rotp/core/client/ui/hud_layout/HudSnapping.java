package rotp.core.client.ui.hud_layout;

import java.util.List;

import javax.annotation.Nullable;

/**
 * Snapping for the layout editor's drag. A box let go near a line goes onto it: the screen's edges, its 2 px margin and its
 * centre; the edges and centres of vanilla's boxes and of the other elements; 1 px beside another element; the element's
 * own default place. Each axis snaps on its own, to its nearest line within the threshold, and only where the box stays
 * on the screen.
 */
public final class HudSnapping {
	public static final int SCREEN_MARGIN = 2;
	public static final int ADJACENT_GAP = 1;
	/** Screen pixels within which a box snaps, whatever the GUI scale. */
	public static final int REACH = 12;

	/** The box after snapping, and the column ({@code guideX}) and row ({@code guideY}) it snapped to; -1 for none. */
	public record Result(HudBox box, int guideX, int guideY) {}

	private HudSnapping() {}

	/** ceil(12 screen px / G) GUI px, at least 2: 2 at G 6, 3 at G 5, 6 at G 2. */
	public static int threshold(int guiScale) {
		int g = Math.max(1, guiScale);
		return Math.max(2, (REACH + g - 1) / g);
	}

	public static Result snap(HudBox box, int width, int height, List<HudBox> references, List<HudBox> others,
			@Nullable HudBox home, int threshold) {
		Axis x = new Axis(box.x(), box.w(), width, threshold);
		Axis y = new Axis(box.y(), box.h(), height, threshold);
		x.screen();
		y.screen();
		for (HudBox reference : references) {
			if (!reference.isEmpty()) {
				x.box(reference.x(), reference.right());
				y.box(reference.y(), reference.bottom());
			}
		}
		for (HudBox other : others) {
			if (!other.isEmpty()) {
				x.box(other.x(), other.right());
				y.box(other.y(), other.bottom());
				x.beside(other.x(), other.right());
				y.beside(other.y(), other.bottom());
			}
		}
		if (home != null && !home.isEmpty()) {
			x.home(home.x(), home.right());
			y.home(home.y(), home.bottom());
		}
		return new Result(box.at(x.best, y.best), x.guide, y.guide);
	}

	/** One axis: where the box starts, its size, and the nearest line found so far. */
	private static final class Axis {
		private final int start;
		private final int size;
		private final int extent;
		private final int threshold;
		private int best;
		private int guide = -1;
		private int distance;

		Axis(int start, int size, int extent, int threshold) {
			this.start = start;
			this.size = size;
			this.extent = extent;
			this.threshold = threshold;
			this.best = start;
			this.distance = threshold + 1;
		}

		void screen() {
			line(0);
			line(SCREEN_MARGIN);
			line(extent / 2);
			line(extent - SCREEN_MARGIN);
			line(extent);
		}

		/** A box's two edges and its centre. */
		void box(int low, int high) {
			line(low);
			line(low + (high - low) / 2);
			line(high);
		}

		/** Next to a box with a 1 px gap, on either side. */
		void beside(int low, int high) {
			offer(high + ADJACENT_GAP, high);
			offer(low - ADJACENT_GAP - size, low - 1);
		}

		void home(int low, int high) {
			offer(low, low);
			offer(high - size, high - 1);
		}

		/** The box's start, its end or its centre on the line. */
		void line(int at) {
			offer(at, at);
			offer(at - size, at - 1);
			offer(at - size / 2, at);
		}

		void offer(int position, int guideAt) {
			if (position < 0 || position > Math.max(0, extent - size)) {
				return;
			}
			int away = Math.abs(position - start);
			if (away <= threshold && away < distance) {
				distance = away;
				best = position;
				guide = Math.max(0, Math.min(extent - 1, guideAt));
			}
		}
	}
}
