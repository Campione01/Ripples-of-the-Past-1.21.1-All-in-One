package rotp.core.client.ui.hud_layout;

/** A rectangle in GUI pixels: its left, top, width and height. The right and bottom edges are exclusive. */
public record HudBox(int x, int y, int w, int h) {
	public static final HudBox EMPTY = new HudBox(0, 0, 0, 0);

	public HudBox {
		w = Math.max(0, w);
		h = Math.max(0, h);
	}

	public static HudBox ofEdges(int left, int top, int right, int bottom) {
		return new HudBox(left, top, right - left, bottom - top);
	}

	public int right() {
		return x + w;
	}

	public int bottom() {
		return y + h;
	}

	public int centreX() {
		return x + w / 2;
	}

	public int centreY() {
		return y + h / 2;
	}

	public boolean isEmpty() {
		return w <= 0 || h <= 0;
	}

	/** Whether the two share a pixel; an empty box shares none. */
	public boolean overlaps(HudBox other) {
		return !isEmpty() && !other.isEmpty()
				&& x < other.right() && other.x < right() && y < other.bottom() && other.y < bottom();
	}

	public boolean contains(double px, double py) {
		return px >= x && py >= y && px < right() && py < bottom();
	}

	/** The smallest box holding both; an empty one adds nothing. */
	public HudBox union(HudBox other) {
		if (other.isEmpty()) {
			return this;
		}
		if (isEmpty()) {
			return other;
		}
		return ofEdges(Math.min(x, other.x), Math.min(y, other.y), Math.max(right(), other.right()), Math.max(bottom(), other.bottom()));
	}

	public HudBox moved(int dx, int dy) {
		return dx == 0 && dy == 0 ? this : new HudBox(x + dx, y + dy, w, h);
	}

	public HudBox at(int left, int top) {
		return new HudBox(left, top, w, h);
	}
}
