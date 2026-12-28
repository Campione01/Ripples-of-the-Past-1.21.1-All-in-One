package rotp.core.client.ui.hud_layout;

import net.minecraft.client.gui.navigation.ScreenRectangle;

/**
 * An element's place for one draw: open it around the draw code, which keeps drawing at its default coordinates, and
 * close it after. While open it holds the pose that maps the default box to where the element is shown.
 *
 * <pre>
 * try (Placement placement = HudLayout.place(graphics, ID, box)) {
 *     if (!placement.shown()) return;
 *     // draw at the default coordinates
 * }
 * </pre>
 */
public interface Placement extends AutoCloseable {
	/** False for an element that lost the XP slot this frame, and for all while a screen hides the HUD: it draws nothing. */
	boolean shown();

	/** Whether the player placed it (a saved entry, or the editor's draft). */
	boolean moved();

	/** The scale it is drawn at. */
	float scale();

	/** Where it is on the screen this pass, for hit tests and for others to keep off. */
	HudBox screenBox();

	/** The default box it draws in. */
	HudBox defaultBox();

	/** A screen point in the element's own (default) coordinates: for its hover tests. */
	double localX(double screenX);

	double localY(double screenY);

	/** A rectangle of the element's own coordinates on the screen: for tooltips, scissors and other code that avoids it. */
	ScreenRectangle toScreen(ScreenRectangle local);

	HudBox toScreen(HudBox local);

	/** Pops the pose if this placement pushed one. */
	@Override
	void close();

	/** No transform: an element drawn where its code puts it. */
	Placement IDENTITY = new Fixed(true, false, HudBox.EMPTY, HudBox.EMPTY, 1);

	/** A loser of the XP slot, or any element under a screen that hides the HUD. */
	Placement HIDDEN = new Fixed(false, false, HudBox.EMPTY, HudBox.EMPTY, 1);

	/** A placement that pushes nothing: the mapping from {@code from} to {@code to} at {@code scale}, without a pose. */
	record Fixed(boolean shown, boolean moved, HudBox defaultBox, HudBox screenBox, float scale) implements Placement {
		@Override
		public double localX(double screenX) {
			return defaultBox.x() + (screenX - screenBox.x()) / scale;
		}

		@Override
		public double localY(double screenY) {
			return defaultBox.y() + (screenY - screenBox.y()) / scale;
		}

		@Override
		public ScreenRectangle toScreen(ScreenRectangle local) {
			HudBox box = toScreen(new HudBox(local.left(), local.top(), local.width(), local.height()));
			return new ScreenRectangle(box.x(), box.y(), box.w(), box.h());
		}

		// every pixel the scaled rectangle touches: its near edges floored, its far edges ceiled (an empty one stays empty)
		@Override
		public HudBox toScreen(HudBox local) {
			int x = (int) Math.floor(screenX(local.x()) + EDGE_SLACK);
			int y = (int) Math.floor(screenY(local.y()) + EDGE_SLACK);
			int right = local.w() > 0 ? (int) Math.ceil(screenX(local.right()) - EDGE_SLACK) : x;
			int bottom = local.h() > 0 ? (int) Math.ceil(screenY(local.bottom()) - EDGE_SLACK) : y;
			return new HudBox(x, y, Math.max(0, right - x), Math.max(0, bottom - y));
		}

		// the float scale (2/3 is 0.6666667) must not push an edge that falls on a pixel line onto the next pixel
		private static final double EDGE_SLACK = 1.0E-4;

		private double screenX(int localX) {
			return screenBox.x() + (localX - defaultBox.x()) * (double) scale;
		}

		private double screenY(int localY) {
			return screenBox.y() + (localY - defaultBox.y()) * (double) scale;
		}

		@Override
		public void close() {
		}
	}
}
