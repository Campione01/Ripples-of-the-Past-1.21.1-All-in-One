package rotp.addons.twoh.client.overwrite.inplace;

import rotp.addons.twoh.TheWorldOverHeavenAddon;

import net.minecraft.resources.ResourceLocation;

/**
 * How the words beside a target look: colours (0xRRGGBB), opacities (0 to 255), distances (GUI pixels) and times
 * (milliseconds), each of them here and nowhere else. The words stand in the world in the game's own font with their shadow
 * and nothing behind them; what is chosen, sleeping or gone shows by its strength, and gold is for what he wrote.
 */
final class LinesLook {
    /** How strong a row is: its letters, and the shadow under them. */
    record Strength(float letters, float shadow) {}

    static final int TRUE = 0xFFFFFF;
    /** What he is about to write. */
    static final int WOULD = 0xF6E290;
    /** Words he wrote, once they have settled. */
    static final int WRITTEN = 0xF0D472;
    /** Words that are being written, until the light that runs over them has come to them. */
    static final int UNWRITTEN = 0xB89844;
    /** The letter under that light, and the one it has just left. */
    static final int WRITING = 0xFFFFFF;
    static final int JUST_WRITTEN = 0xFFF7D0;
    static final int SOULS = 0x9AE8F0;
    static final int SHORT = 0xFF7474;

    static final Strength RESTING = new Strength(235, 216);
    static final Strength CHOSEN = new Strength(255, 242);
    /** What is told of the target, while he chooses what to rewrite. */
    static final Strength NOT_CHOSEN = new Strength(165, 158);
    /** What he could choose as well. */
    static final Strength LISTED = new Strength(145, 139);
    /** What was true before he rewrote it. */
    static final int FORMER = 180;
    static final int FORMER_NOT_CHOSEN = 130;
    static final int WHY = 200;
    /** From which a reason comes up when a press was turned down, and what is left of a price too high while it blinks. */
    static final int REFUSED = 60;
    /** Of everything, while they take nothing: the target has been out of sight for too long, or is gone. */
    static final int UNSEEN = 90;

    /** From one row to the next. */
    static final int ROW = 12;
    /** From one class to the next, which may be thirteen. */
    static final int CLASS_ROW = 10;
    /** From a row to what it said before, and to its second line when it is long. */
    static final int LINE = 10;
    /** How high the letters of a row are, their shadow with them. */
    static final int LETTERS = 9;
    /**
     * The line that strikes words out: below the upper edge of their row, how thick it is (as one stroke of a Chinese
     * letter), and how far to the right and below its shadow lies.
     */
    static final float STRIKE_Y = 3.5F;
    static final float STRIKE_HEIGHT = 0.5F;
    static final float STRIKE_SHADOW = 0.5F;
    /** Of the second line of a row, and of the values below what they are of. */
    static final int INDENT = 4;
    static final int VALUE_INDENT = 6;
    /** More than between two rows: below what a rewritten one said before, above what can be rewritten, and above a switch. */
    static final int AFTER_FORMER = 2;
    static final int BEFORE_LIST = 2;
    static final int BEFORE_SWITCH = 4;
    static final int BEFORE_PRICE = 7;
    /** From the left of the soul to its number. */
    static final int SOUL = 11;
    static final int SOUL_SIZE = 9;
    static final ResourceLocation SOUL_SPRITE = ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, "hud/soul");

    /** Off the target's widest edge, at whatever height that is. */
    static final int FROM_TARGET = 10;
    /** Below the upper edge of a block, where the words begin beside it. */
    static final int BELOW_TOP = 8;
    /** From the top of a body to its shoulders, as a share of its height as it is seen. */
    static final double SHOULDER_SHARE = 0.22;
    static final int FROM_SCREEN_EDGE = 10;
    /** Off anything else on the screen. */
    static final int FROM_OTHERS = 4;
    /** Free at the top for the boss bars, and at the bottom for the hotbar, its rows and what is said over them. */
    static final int FREE_TOP = 46;
    static final int FREE_BOTTOM = 84;
    /** Words that get longer where they stand, or would go above a head, may go down to here: over the name of the item in hand. */
    static final int FREE_BOTTOM_LEAST = 63;
    /** Off the middle of the screen, where there is no room beside the target. */
    static final int ASIDE_X = 24;
    static final int ASIDE_Y = 12;

    static final int APPEAR_MS = 100;
    static final int CHOOSE_MS = 60;
    /** In which the light runs over new words, and a letter it has left becomes as gold as it stays. */
    static final int WRITE_MS = 360;
    static final int SETTLE_MS = 140;
    static final int UNDO_MS = 240;
    static final int REFUSED_MS = 240;
    /** A price too high goes out this often at a press in vain, for the first half of this time. */
    static final int BLINKS = 2;
    static final int BLINK_MS = 200;

    private LinesLook() {}

    /** How much of a price too high can be seen (0 to 1) so many milliseconds after a press it turned down. */
    static float blink(long sinceMs) {
        return sinceMs < BLINKS * BLINK_MS && sinceMs % BLINK_MS < BLINK_MS / 2 ? REFUSED / 255F : 1;
    }

    /** Enough of a place for the words beside a target when there is not more; what is longer goes on below itself there. */
    static final int LEAST_ROOM = 100;

    /** The widest a row gets before it goes on below. */
    static int widest(int screenWidth) {
        return Math.clamp(screenWidth * 3L / 10, 120, 220);
    }
}
