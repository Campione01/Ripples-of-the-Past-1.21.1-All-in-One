package rotp.core.client.ui.hud_power;

/**
 * Where the paper menus' slot frames of the R775 look sit in {@link #TEXTURE} (256 x 96): antique bronze frames (12-20), the
 * same on all four sides, their corners cut. Kept free of client classes so that the tests can read the texture by it.
 */
public final class SlotFrameAtlas {
	public static final String TEXTURE = "textures/gui/frames/slot_frames.png";
	public static final int TEXTURE_WIDTH = 256;
	public static final int TEXTURE_HEIGHT = 96;
	public static final int PAPER_CELL = 18;
	/** The icon a frame holds: 16 px at (+1, +1). */
	public static final int ICON = 16;

	public enum Sprite {
		PADLOCK_PAPER(8, 44, 7, 8);

		public final int u;
		public final int v;
		public final int width;
		public final int height;

		Sprite(int u, int v, int width, int height) {
			this.u = u;
			this.v = v;
			this.width = width;
			this.height = height;
		}
	}

	/** The paper menus' 18 px slots, the icon at (+1, +1). */
	public enum Paper {
		NORMAL, CHOSEN, DROP, HIDDEN, LOCKED, COOLDOWN, EDITED;

		public int u() {
			return ordinal() * PAPER_CELL;
		}

		public int v() {
			return 56;
		}
	}

	/** Drawn again over a paper slot's icon, so that a full-bleed icon keeps the state's ring: and the hidden slot's strike. */
	public enum PaperOverlay {
		CHOSEN, DROP, EDITED, STRIKE;

		public int u() {
			return ordinal() * PAPER_CELL;
		}

		public int v() {
			return 74;
		}
	}

	private SlotFrameAtlas() {}

	/** How many of a 16 px icon's rows the cooldown still to run covers, from the bottom. */
	public static int veilRows(float ratio) {
		float clamped = Math.max(0.0F, Math.min(1.0F, ratio));
		return (int) Math.ceil(ICON * clamped);
	}
}
