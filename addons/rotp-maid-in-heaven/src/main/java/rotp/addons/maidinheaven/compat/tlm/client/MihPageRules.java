package rotp.addons.maidinheaven.compat.tlm.client;

import javax.annotation.Nullable;

import rotp.addons.maidinheaven.MaidInHeavenAddon;

/**
 * What her two pages decide, apart from drawing and from Touhou Little Maid so it can be checked outside the game: where
 * a click lands, what a row may do and why not, and what the page shows of the server's answers.
 */
public final class MihPageRules {
    private static final String MOD = MaidInHeavenAddon.MOD_ID + ".";
    /** A switch row's value cell, at its right end; the whole cell takes a click, as its two arrows do. */
    public static final int VALUE_WIDTH = 45;
    /** The backpack's search well and where its typed text begins and its count ends, from the well's left. */
    public static final int SEARCH_WIDTH = 142;
    public static final int SEARCH_TEXT_X = 15;
    public static final int SEARCH_COUNT_GAP = 4;
    public static final int MIN_SEARCH_FIELD = 24;
    /** A disc row: its buttons, and the padlock that takes their place on a locked row; x from the row's left. */
    public static final int ROW_WIDTH = 155;
    public static final int BUTTON_WIDTH = 26;
    public static final int TAKE_X = ROW_WIDTH - 3 - BUTTON_WIDTH;
    public static final int SWAP_X = TAKE_X - 2 - BUTTON_WIDTH;
    public static final int LOCK_SIZE = 11;
    public static final int LOCK_X = SWAP_X + (TAKE_X + BUTTON_WIDTH - SWAP_X - LOCK_SIZE) / 2;
    /** Move to front, a small button before Swap on the rows the server lets move up. */
    public static final int FRONT_WIDTH = 12;
    public static final int FRONT_X = SWAP_X - 2 - FRONT_WIDTH;
    /** The mark after a name whose Stand she takes up when the page closes. */
    public static final int MARK_WIDTH = 8;
    /** How long a refusal stays on the page. */
    public static final long NOTICE_MS = 4000L;

    private MihPageRules() {}

    public static boolean toggleTakesClick(double mouseX, int rowRight) {
        return mouseX >= rowRight - VALUE_WIDTH && mouseX <= rowRight;
    }

    /** The Stand fight switch does something only where Stand-bearing Creatures runs her fights. */
    public static boolean fightUsable(boolean hookReady, boolean mwpPresent) {
        return hookReady && mwpPresent;
    }

    /** The typed text takes the well up to the count at its right end. */
    public static int searchFieldWidth(int countWidth) {
        return Math.max(MIN_SEARCH_FIELD, SEARCH_WIDTH - SEARCH_COUNT_GAP - countWidth - SEARCH_COUNT_GAP - SEARCH_TEXT_X);
    }

    /** A locked row's name stops short of the padlock. */
    public static int lockedNameWidth(int nameX) {
        return LOCK_X - 3 - nameX;
    }

    /** A row's name stops short of Move to front when the row has it, and leaves room for the equip mark after it. */
    public static int nameWidth(int nameX, boolean front, boolean equipMark) {
        int right = (front ? FRONT_X : SWAP_X) - 3;
        return right - nameX - (equipMark ? MARK_WIDTH + 2 : 0);
    }

    /**
     * Why Use is off for this row, as a lang key, or null when it is on: first what the server says of her (her Stand
     * and her job, the menu's data), then he must have no Stand of his own, and the disc must not be bound to another
     * player.
     */
    @Nullable
    public static String useRefusal(@Nullable String maidRefusal, boolean ownerHasStand, boolean boundElsewhere) {
        if (maidRefusal != null) {
            return maidRefusal;
        }
        if (ownerHasStand) {
            return MOD + "backpack.swap.extract_first";
        }
        if (boundElsewhere) {
            return MOD + "backpack.bound";
        }
        return null;
    }

    /** A line of the action bar the page shows in itself while it is open, since the page covers the action bar. */
    public static boolean showsOnPage(String key) {
        return key.startsWith(MOD + "refuse.");
    }

    /** The panel's line above its buttons: the server's answer to Extract or Return, else a refusal from the action bar. */
    @Nullable
    public static <T> T panelNotice(@Nullable T menuRefusal, @Nullable T actionBar) {
        return menuRefusal != null ? menuRefusal : actionBar;
    }
}
