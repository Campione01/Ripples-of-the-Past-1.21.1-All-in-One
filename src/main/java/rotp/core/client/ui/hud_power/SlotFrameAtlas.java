package rotp.core.client.ui.hud_power;

/**
 * Where the R775 slot frames sit in {@link #TEXTURE} (256 x 96), the even-rim cold steel frames of the wheel, the HUD's
 * skill bar and the paper menus: every frame is the same on all four sides, its corners cut, no light top-left and no dark
 * bottom-right. Kept free of client classes so that the tests can read the texture by it.
 */
public final class SlotFrameAtlas {
	public static final String TEXTURE = "textures/gui/frames/slot_frames.png";
	public static final int TEXTURE_WIDTH = 256;
	public static final int TEXTURE_HEIGHT = 96;
	/** The cells of the HUD and wheel frames: a 20 px frame sits in its cell at (+1, +1), a 22 px one fills it. */
	public static final int CELL = 22;
	public static final int PAPER_CELL = 18;
	/** The icon a frame holds: 16 px at (+2, +2) in a 20 px frame, (+3, +3) in a 22 px one, (+1, +1) on paper. */
	public static final int ICON = 16;

	/** The HUD and wheel frames: row 0 the 20 px ones, row 1 the 22 px ones of a hovered or picked slot. */
	public enum Frame {
		NORMAL(0, false), COOLDOWN(1, false), UNUSABLE(2, false), LOCKED(3, false), HELD(4, false), HELD_LIT(5, false),
		RECALLED(6, false), CURRENT(7, false),
		HOVERED(0, true), HOVERED_LIT(1, true),
		/** Only the rim and the trench: drawn over a slot whose well the bar already draws. */
		PICKED(2, true), PICKED_HELD(3, true), PICKED_TINT(4, true),
		/** The pick pulse: the 22 px frame's outer ink row alone, in pale gold. */
		PULSE(5, true),
		/** PICKED_HELD with its corner pins lit, the other frame of the held-ready pulse. */
		PICKED_HELD_LIT(6, true);

		public final int u;
		public final int v;
		public final int size;

		Frame(int cell, boolean large) {
			this.size = large ? CELL : CELL - 2;
			this.u = cell * CELL + (large ? 0 : 1);
			this.v = large ? CELL : 1;
		}

		/** The icon's offset in the frame. */
		public int inset() {
			return (size - ICON) / 2;
		}
	}

	public enum Sprite {
		PADLOCK(0, 44, 7, 8), PADLOCK_PAPER(8, 44, 7, 8), PIP(16, 44, 5, 5), ARROW_LEFT(22, 44, 5, 7), ARROW_RIGHT(28, 44, 5, 7),
		/** The wheel's reach cue: a light pixel with ink on its four sides, centred on the cue's dot. */
		REACH_DOT(34, 44, 3, 3);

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
