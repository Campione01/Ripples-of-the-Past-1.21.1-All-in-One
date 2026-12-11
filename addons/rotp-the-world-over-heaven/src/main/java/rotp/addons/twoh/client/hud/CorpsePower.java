package rotp.addons.twoh.client.hud;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * The Saint's Corpse parts the holder has (canon brief 2, backend 12.2, ADDENDUM-50 3.4), as the server last sent them,
 * and the ten pips beside the soul count: one per part, lit gold when he has it, all lit ones crimson at full power,
 * grouped as a body is ({@link CorpsePart#SHOWN}). Hidden while the server has no corpse at all: nothing is held and no
 * part item is registered. A part gained or lost after the first value is said once on the action bar. The numbers
 * the parts give are the server's; the client shows which parts there are.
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
    private static boolean known;

    private CorpsePower() {}

    /** A count alone (a server that sends no part mask): the first {@code count} pips light. */
    public static void accept(int count, boolean fullPower) {
        accept(count, fullPower, 0);
    }

    /**
     * Takes corpse_power and returns what to say on the action bar, or null: nothing for the first value after login,
     * nothing when the parts did not change.
     */
    @Nullable
    public static Change accept(int count, boolean fullPower, int partMask) {
        int before = mask;
        boolean announce = known;
        parts = Math.max(0, Math.min(PARTS, count));
        mask = effectiveMask(parts, partMask);
        full = fullPower;
        known = true;
        return announce ? change(before, mask) : null;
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

    public static boolean known() {
        return known;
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

    // ---------------------------------------------------------------------------------------------- the action bar
    /** What changed between two masks, as one action-bar line: its key and the parts it names. */
    public record Change(String key, List<CorpsePart> parts, List<CorpsePart> lost) {
        public Component line() {
            return switch (key) {
                case GAINED_ONE, LOST_ONE -> Component.translatable(key, parts.get(0).label(), parts.get(0).domain());
                case GAINED_MANY, LOST_MANY -> Component.translatable(key, parts.size(), CorpsePart.list(parts));
                case CHANGED -> Component.translatable(key, CorpsePart.list(parts), CorpsePart.list(lost));
                default -> Component.translatable(key);
            };
        }
    }

    static final String GAINED_ONE = "hud.rotp_twoh.corpse.gained";
    static final String GAINED_MANY = "hud.rotp_twoh.corpse.gained_many";
    static final String GAINED_ALL = "hud.rotp_twoh.corpse.gained_all";
    static final String LOST_ONE = "hud.rotp_twoh.corpse.lost";
    static final String LOST_MANY = "hud.rotp_twoh.corpse.lost_many";
    static final String LOST_ALL = "hud.rotp_twoh.corpse.lost_all";
    static final String CHANGED = "hud.rotp_twoh.corpse.changed";

    /**
     * The line for a change from {@code before} to {@code after}, or null when nothing changed. The whole corpse coming
     * together, or all of it going at once, has a line of its own; one part names what it opens or closes; several
     * parts are listed; parts coming and going at once are listed both ways.
     */
    @Nullable
    public static Change change(int before, int after) {
        int gained = after & ~before & CorpsePart.ALL;
        int lost = before & ~after & CorpsePart.ALL;
        if (gained == 0 && lost == 0) {
            return null;
        }
        if (gained != 0 && lost != 0) {
            return new Change(CHANGED, CorpsePart.shown(gained), CorpsePart.shown(lost));
        }
        if (gained != 0) {
            if (after == CorpsePart.ALL) {
                return new Change(GAINED_ALL, CorpsePart.shown(gained), List.of());
            }
            return new Change(Integer.bitCount(gained) == 1 ? GAINED_ONE : GAINED_MANY, CorpsePart.shown(gained),
                    List.of());
        }
        if (after == 0 && Integer.bitCount(lost) > 1) {
            return new Change(LOST_ALL, List.of(), CorpsePart.shown(lost));
        }
        return Integer.bitCount(lost) == 1 ? new Change(LOST_ONE, CorpsePart.shown(lost), List.of())
                : new Change(LOST_MANY, CorpsePart.shown(lost), List.of());
    }

    public static void reset() {
        parts = 0;
        mask = 0;
        full = false;
        known = false;
    }
}
