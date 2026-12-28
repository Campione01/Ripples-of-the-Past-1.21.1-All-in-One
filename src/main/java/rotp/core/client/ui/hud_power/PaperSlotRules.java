package rotp.core.client.ui.hud_power;

/**
 * Which R775 paper slot ({@link SlotFrameAtlas.Paper}) a slot of the controls editor or of the Stand skills list shows in
 * the default look, and what of the screens' layout follows from it; the classic look keeps ROTP's slot texture, outlines
 * and fills. Kept free of client classes for the tests.
 */
public final class PaperSlotRules {
	/** A locked skill's icon, and an icon on hotbars that are turned off: 1.16's dimming. */
	public static final int LOCKED_ICON_TINT = 0x40404040;
	/** An icon hidden from the HUD, faded on its muted well under the strike. */
	public static final int HIDDEN_ICON_TINT = 0x80FFFFFF;
	public static final int NO_TINT = 0xFFFFFFFF;
	/** Where a list row's text starts right of its icon: 1.16's place, or 2 px further, clear of the R775 slot's ink. */
	public static final int CLASSIC_ROW_TEXT = 18;
	public static final int STEEL_ROW_TEXT = 20;

	private PaperSlotRules() {}

	public static int rowText(boolean classic) {
		return classic ? CLASSIC_ROW_TEXT : STEEL_ROW_TEXT;
	}

	/** A slot of the controls editor's hotbars: off with the hotbars (padlocked), hidden from the HUD (struck), or at rest. */
	public static SlotFrameAtlas.Paper hotbarSlot(boolean hotbarsEnabled, boolean hidden) {
		if (!hotbarsEnabled) {
			return SlotFrameAtlas.Paper.LOCKED;
		}
		return hidden ? SlotFrameAtlas.Paper.HIDDEN : SlotFrameAtlas.Paper.NORMAL;
	}

	public static int hotbarIconTint(boolean hotbarsEnabled, boolean hidden) {
		if (!hotbarsEnabled) {
			return LOCKED_ICON_TINT;
		}
		return hidden ? HIDDEN_ICON_TINT : NO_TINT;
	}

	/** A Stand skill's row: the chosen one first, then one still out of reach (more than Stand EXP missing), then the rest. */
	public static SlotFrameAtlas.Paper skillSlot(boolean chosen, boolean locked) {
		if (chosen) {
			return SlotFrameAtlas.Paper.CHOSEN;
		}
		return locked ? SlotFrameAtlas.Paper.LOCKED : SlotFrameAtlas.Paper.NORMAL;
	}

	/** A passive skill's row: the chosen one first, then a locked one, then one cooling down. */
	public static SlotFrameAtlas.Paper passiveSlot(boolean chosen, boolean unlocked, boolean cooling) {
		if (chosen) {
			return SlotFrameAtlas.Paper.CHOSEN;
		}
		if (!unlocked) {
			return SlotFrameAtlas.Paper.LOCKED;
		}
		return cooling ? SlotFrameAtlas.Paper.COOLDOWN : SlotFrameAtlas.Paper.NORMAL;
	}

	/** The padlock's offset in an 18 px paper slot: in its bottom-right corner. */
	public static int padlockX() {
		return SlotFrameAtlas.PAPER_CELL - SlotFrameAtlas.Sprite.PADLOCK_PAPER.width;
	}

	public static int padlockY() {
		return SlotFrameAtlas.PAPER_CELL - SlotFrameAtlas.Sprite.PADLOCK_PAPER.height;
	}
}
