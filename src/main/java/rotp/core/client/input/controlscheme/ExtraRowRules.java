package rotp.core.client.input.controlscheme;

/**
 * How the skill bar selects and uses an add-on's row ({@link rotp.core.api.skillbar.SkillBarExtraRows}) beside the
 * player's own row on the same keys. The two read as one bar: the number keys count the player's row's selectable slots
 * first and go on into the add-on's, the scroll runs through both, and the use key acts on the row picked last. Kept free
 * of client classes so a smoke test can check it.
 */
public final class ExtraRowRules {
	private ExtraRowRules() {}

	/** The use key acts on the add-on's row: the player picked it, or the player's own row has nothing to select. */
	public static boolean focused(boolean picked, boolean powerRowSelectable) {
		return picked || !powerRowSelectable;
	}

	/** Whether a press of the use key is the add-on's row's: never a mouse button a summoned Stand takes. */
	public static boolean takesUseKey(boolean focused, boolean mouseButton, boolean standTakesMouseButtons) {
		return focused && !(mouseButton && standTakesMouseButtons);
	}

	/** The slot of the add-on's row a number key picks (0 is the first key), or -1 for the player's own row or nothing. */
	public static int slotOfNumberKey(int key, int powerSelectable, int extraSlots) {
		int slot = key - powerSelectable;
		return key >= 0 && slot >= 0 && slot < extraSlots ? slot : -1;
	}

	/** The number key drawn under a slot of the add-on's row (0 is the first key), or -1 past the bar's number keys. */
	public static int numberKeyOfSlot(int slot, int powerSelectable) {
		int key = powerSelectable + slot;
		return slot >= 0 && key < HotbarSelectionRules.NUMBER_KEYS ? key : -1;
	}

	/**
	 * One scroll step through both rows: the player's row's slots (index from 0, the unselectable ones skipped) and then
	 * the add-on's ({@code powerSelectable.length} onwards), round. Returns the new position, or -1 with nothing to select.
	 */
	public static int cycle(int position, boolean[] powerSelectable, int extraSlots, boolean backwards) {
		int count = powerSelectable.length + extraSlots;
		int index = position;
		for (int attempts = 0; attempts < count; attempts++) {
			if (index < 0 || index >= count) {
				index = backwards ? count - 1 : 0;
			}
			else {
				index = Math.floorMod(index + (backwards ? -1 : 1), count);
			}
			if (index >= powerSelectable.length || powerSelectable[index]) {
				return index;
			}
		}
		return -1;
	}

	/**
	 * Whether a scroll step while the bar selects runs on into the add-on's row: without the selection wheel, and with it
	 * open on the bar the row sits beside (H1-D19: the wheel shows the row too).
	 */
	public static boolean scrollReachesRow(boolean wheelOpen, boolean wheelOnRowsBar) {
		return !wheelOpen || wheelOnRowsBar;
	}

	/** Where the bar's selection is, as {@link #cycle} counts it. */
	public static int position(boolean extraFocused, int powerSlot, int extraSlot, int powerSlots) {
		return extraFocused ? powerSlots + extraSlot : powerSlot;
	}

	/** The selected slot of the add-on's row kept on the row as it shrinks. */
	public static int keepSlot(int slot, int extraSlots) {
		return slot >= 0 && slot < extraSlots ? slot : 0;
	}
}
