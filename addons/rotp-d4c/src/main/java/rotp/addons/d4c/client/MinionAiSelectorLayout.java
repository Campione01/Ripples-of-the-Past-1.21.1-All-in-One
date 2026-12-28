package rotp.addons.d4c.client;

/**
 * The minion AI selector's texts and rows (1.16 015 com/mrlang/rotp_d4c/ad/ad/ab.java had six square buttons), kept
 * free of game classes so the module's contract can check them. Row i is the minion mode i (D4CMinionAiMode).
 */
public final class MinionAiSelectorLayout {
    public static final String TITLE_KEY = "screen.rotp_d4c.minion_ai_selector";
    public static final String[] MODE_KEYS = {
            "gui.rotp_d4c.minion_ai_selector.mode.ranged",
            "gui.rotp_d4c.minion_ai_selector.mode.melee",
            "gui.rotp_d4c.minion_ai_selector.mode.wait",
            "gui.rotp_d4c.minion_ai_selector.mode.follow",
            "gui.rotp_d4c.minion_ai_selector.mode.stand_attack",
            "gui.rotp_d4c.minion_ai_selector.mode.smart_combat"};
    // Wait and Follow Only say all of it in their names, so they have no description
    public static final String[] DESC_KEYS = {
            "gui.rotp_d4c.minion_ai_selector.desc.ranged",
            "gui.rotp_d4c.minion_ai_selector.desc.melee",
            null,
            null,
            "gui.rotp_d4c.minion_ai_selector.desc.stand_attack",
            "gui.rotp_d4c.minion_ai_selector.desc.smart_combat"};
    public static final int BUTTONS = MODE_KEYS.length;
    // the mode that shows D4C's icon instead of an item (ab.java:168-170)
    public static final int STAND_ICON_BUTTON = 4;

    private MinionAiSelectorLayout() {}

    public static boolean hasDescription(int mode) {
        return DESC_KEYS[mode] != null;
    }

    /** The six rows in the Hamon window on a screen of that size, from the top of its inside. */
    public static D4CSlotList rows(int width, int height) {
        return D4CSlotList.of(width, height, D4CSlotList.TEXT_Y, BUTTONS);
    }
}
