package rotp.core.client.input.controlscheme;

import javax.annotation.Nullable;

/**
 * What the skill bar lets the player select: only a slot with something to use. Kept free of client classes so a smoke
 * test can check it. The number keys count those slots, so the digit drawn under an icon is the key that picks it.
 */
public final class HotbarSelectionRules {
	private HotbarSelectionRules() {}

	/**
	 * Where the selection goes once the bar has changed: the slot the player last picked while it can be used, else the
	 * current one, else the next one that can. Nothing to select leaves the index alone.
	 */
	public static int keepOnUsableSlot(int current, int picked, boolean[] selectable) {
		if (picked >= 0 && picked < selectable.length && selectable[picked]) {
			return picked;
		}
		if (current >= 0 && current < selectable.length && selectable[current]) {
			return current;
		}
		for (int step = 1; step <= selectable.length; step++) {
			int index = Math.floorMod(Math.max(current, -1) + step, selectable.length);
			if (selectable[index]) {
				return index;
			}
		}
		return current;
	}

	/** With the selection wheel open only its own bar's use key reaches an ability: a click stays the wheel's. */
	public static boolean keyReachesAbilities(boolean wheelOpen, boolean wheelBarUseKey) {
		return !wheelOpen || wheelBarUseKey;
	}

	/** The slot a number key picks (0 is the first key), or -1. */
	public static int slotOfNumberKey(int key, boolean[] selectable) {
		int seen = 0;
		for (int i = 0; i < selectable.length; i++) {
			if (selectable[i] && seen++ == key) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * The line under a bar, by what holding its switch key does in the mode the player set (H1-D19): the wheel opens, or the
	 * number keys (and the scroll, with scroll picking on) choose.
	 */
	public static String switchHintKey(boolean wheel, boolean scroll) {
		return wheel ? "ripples_hud.hotbar_switch.wheel" : scroll ? "ripples_hud.hotbar_switch.scroll" : "ripples_hud.hotbar_switch";
	}

	/** The nine vanilla hotbar keys and the bar's own tenth key; selectable slots past these are reached by the wheel. */
	public static final int NUMBER_KEYS = 10;

	/**
	 * The number key an input is (0 is the first key): a vanilla hotbar key by its index, else the tenth key, else -1.
	 * @param vanillaHotbarKey index of the vanilla hotbar key the input matches, -1 for none
	 */
	public static int numberKeyOfInput(int vanillaHotbarKey, boolean tenthKey) {
		if (vanillaHotbarKey >= 0 && vanillaHotbarKey < NUMBER_KEYS - 1) {
			return vanillaHotbarKey;
		}
		return tenthKey ? NUMBER_KEYS - 1 : -1;
	}

	/** What is drawn under a slot for its number key: the digit, the tenth key's own binding, or null for nothing. */
	@Nullable
	public static String numberKeyLabel(int numberKey, @Nullable String tenthKeyName) {
		if (numberKey >= 0 && numberKey < NUMBER_KEYS - 1) {
			return String.valueOf(numberKey + 1);
		}
		if (numberKey == NUMBER_KEYS - 1 && tenthKeyName != null && !tenthKeyName.isEmpty()) {
			return tenthKeyName;
		}
		return null;
	}

	/** The number key that picks a slot (0 is the first key), or -1 for a slot that cannot be selected. */
	public static int numberKeyOfSlot(int slot, boolean[] selectable) {
		if (slot < 0 || slot >= selectable.length || !selectable[slot]) {
			return -1;
		}
		int key = 0;
		for (int i = 0; i < slot; i++) {
			if (selectable[i]) {
				key++;
			}
		}
		return key;
	}
}
