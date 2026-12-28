package rotp.addons.twoh.client.hud;

/**
 * The Saint's Corpse parts the holder has (canon brief 2, backend 12.2, ADDENDUM-50 3.4), as the server last sent them,
 * and the ten pips beside the soul count: one per part, lit gold when he has it, all lit ones crimson at full power,
 * grouped as a body is ({@link CorpsePart#SHOWN}). Hidden while the server has no corpse at all: nothing is held and no
 * part item is registered. The numbers the parts give are the server's; the client shows which parts there are.
 */
public final class CorpsePower {
    public static final int PARTS = 10;
    /** A pip is a 3 x 3 square, one pixel apart inside a group, three pixels between the groups (4, 3 and 3). */
    public static final int PIP = 3;
    public static final int GAP = 1;
    public static final int GROUP_GAP = 3;
    public static final int WIDTH = PARTS * PIP + (PARTS - CorpsePart.GROUPS.size()) * GAP
            + (CorpsePart.GROUPS.size() - 1) * GROUP_GAP;
    // vanilla's gold, our crimson for full power, vanilla's dark grey for a part not held; shadows at a quarter
    public static final int GOLD = 0xFFFFAA00;
    public static final int CRIMSON = 0xFFDC1E2D;
    public static final int EMPTY = 0xFF555555;

    private static int parts;
    private static int mask;
    private static boolean full;

    private CorpsePower() {}

    /** A count alone (a server that sends no part mask): the first {@code count} pips light. */
    public static void accept(int count, boolean fullPower) {
        accept(count, fullPower, 0);
    }

    public static void accept(int count, boolean fullPower, int partMask) {
        parts = Math.max(0, Math.min(PARTS, count));
        mask = effectiveMask(parts, partMask);
        full = fullPower;
    }

    /** The mask the pips show: the server's, or for a count without one the first parts of the row. */
    public static int effectiveMask(int count, int partMask) {
        int m = partMask & CorpsePart.ALL;
        if (m != 0 || count <= 0) {
            return m;
        }
        for (int i = 0; i < Math.min(count, PARTS); i++) {
            m |= CorpsePart.SHOWN.get(i).bit();
        }
        return m;
    }

    public static int parts() {
        return parts;
    }

    public static int mask() {
        return mask;
    }

    public static boolean fullPower() {
        return full;
    }

    /** Shown unless the server has no corpse: no part is held and no part item exists on this client. */
    public static boolean visible(int count, boolean partItemsExist) {
        return count > 0 || partItemsExist;
    }

    /** A pip's colour: gold for a part he has, crimson for every one he has at full power, grey for one he lacks. */
    public static int colour(boolean held, boolean fullPower) {
        if (!held) {
            return EMPTY;
        }
        return fullPower ? CRIMSON : GOLD;
    }

    /** The left edge of the pip at {@code shownIndex} (0 to 9 in {@link CorpsePart#SHOWN}), from the row's start. */
    public static int pipX(int shownIndex) {
        int x = 0;
        int start = 0;
        for (int size : CorpsePart.GROUPS) {
            if (shownIndex < start + size) {
                return x + (shownIndex - start) * (PIP + GAP);
            }
            x += size * PIP + (size - 1) * GAP + GROUP_GAP;
            start += size;
        }
        throw new IndexOutOfBoundsException(shownIndex);
    }

    /** Vanilla's text shadow: the colour at a quarter of its brightness. */
    public static int shadow(int argb) {
        return (argb & 0xFF000000) | (argb & 0xFCFCFC) >> 2;
    }

    public static void reset() {
        parts = 0;
        mask = 0;
        full = false;
    }
}
