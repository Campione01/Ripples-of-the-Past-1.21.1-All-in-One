package rotp.addons.twoh.client.overwrite;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * Heaven's size as the user sets it before he casts (ADDENDUM-60): "max", which follows his limit as he absorbs more of
 * the Saint's Corpse, or a fixed radius of at least the server's minimum (realmRadiusMin). The server keeps the setting
 * and sends it back with his limit, the parts behind it and the minimum (rotp_twoh:realm_radius, its fourth field); the
 * World tab's slider shows it. Its positions run from the minimum up to the limit, then "max" at the
 * right end. A drag is sent when it is let go, a turn of the wheel once the wheel has rested; what he chose is shown
 * until the server answers with it, or for {@link #ANSWER_MILLIS} at most. Nothing is shown before the server's first
 * word, and opening the page sends nothing: a fixed radius the server keeps outside today's minimum and limit (an old
 * save, a limit lowered by the server) stays as it is until he moves the slider (the realm lane's HANDOFF,
 * dispel\whole-field\a60).
 */
public final class RealmSize {
    /** The setting that follows the limit. */
    public static final int MAX = -1;
    /** A wheel's change is sent once the wheel has rested this long. */
    public static final long QUIET_MILLIS = 400;
    /** A change sent is shown until the server answers with it, or this long at most. */
    public static final long ANSWER_MILLIS = 3000;
    private static final int NONE = Integer.MIN_VALUE;

    /** What the server last sent: his setting, his limit in blocks, the parts he has absorbed, the least he may set. */
    public record Synced(int setting, int cap, int parts, int min) {}

    @Nullable
    private static Synced synced;
    /** His choice the server has not answered yet, or {@link #NONE}. */
    private static int chosen = NONE;
    private static boolean unsent;
    private static long changedAt;
    private static long sentAt;

    private RealmSize() {}

    /**
     * The server's word: his setting (-1 for max) as the server keeps it, his limit as the server computes it, his
     * parts, and the least radius he may set.
     */
    public static void accept(int setting, int cap, int parts, int min) {
        synced = new Synced(setting < 0 ? MAX : setting, Math.max(1, cap), parts, Math.max(1, min));
        if (!unsent && chosen == synced.setting()) {
            chosen = NONE;
        }
    }

    @Nullable
    public static Synced synced() {
        return synced;
    }

    /** The setting the slider shows: his latest choice, else the server's. */
    public static int shown() {
        return chosen != NONE ? chosen : synced != null ? synced.setting() : MAX;
    }

    /** He moved the slider to {@code setting}, never under the server's minimum; nothing before its first word. */
    public static void choose(int setting, long nowMillis) {
        if (synced == null) {
            return;
        }
        chosen = setting < 0 ? MAX : Math.max(synced.min(), setting);
        unsent = true;
        changedAt = nowMillis;
    }

    /** He let the slider go: his choice is sent now. */
    public static void release(long nowMillis) {
        if (unsent) {
            send(nowMillis);
        }
    }

    /** Each client tick: a wheel's change after its pause; a choice the server never answered is given up. */
    public static void tick(long nowMillis) {
        if (unsent && nowMillis - changedAt >= QUIET_MILLIS) {
            send(nowMillis);
        }
        else if (!unsent && chosen != NONE && nowMillis - sentAt >= ANSWER_MILLIS) {
            chosen = NONE;
        }
    }

    private static void send(long nowMillis) {
        unsent = false;
        if (synced != null && chosen == synced.setting()) {
            chosen = NONE;
            return;
        }
        sentAt = nowMillis;
        OwRequests.realmSize(chosen);
    }

    public static void reset() {
        synced = null;
        chosen = NONE;
        unsent = false;
    }

    /** The server's preferredRadius (rotp_twoh:realm_radius; 0 is max) as a setting. */
    public static int fromWire(int preferredRadius) {
        return preferredRadius <= 0 ? MAX : preferredRadius;
    }

    /** A setting as the server's preferredRadius (rotp_twoh:realm_radius_set; 0 is max). */
    public static int toWire(int setting) {
        return setting == MAX ? 0 : setting;
    }

    // ---------------------------------------------------------------------------------------------- the slider
    /**
     * The slider's positions: each radius from the minimum to the limit, then max; only the minimum and max when the
     * server's minimum is above the limit (the cast then opens the limit).
     */
    public static int positions(int cap, int min) {
        return Math.max(min, cap) - min + 2;
    }

    /** A setting's position; a radius above the limit stands at the limit's, one under the minimum at the minimum's. */
    public static int index(int setting, int cap, int min) {
        if (setting == MAX) {
            return positions(cap, min) - 1;
        }
        return Math.max(min, Math.min(setting, Math.max(min, cap))) - min;
    }

    /** The setting at a position: past the limit's, max. */
    public static int at(int index, int cap, int min) {
        return index >= positions(cap, min) - 1 ? MAX : min + Math.max(0, index);
    }

    /** How far along the slider a setting stands, 0 to 1. */
    public static double frac(int setting, int cap, int min) {
        return (double) index(setting, cap, min) / (positions(cap, min) - 1);
    }

    /** The setting at a point of the slider, 0 to 1. */
    public static int atFrac(double frac, int cap, int min) {
        double f = Math.max(0, Math.min(1, frac));
        return at((int) Math.round(f * (positions(cap, min) - 1)), cap, min);
    }

    /** One position up (a positive delta) or down from a setting. */
    public static int step(int setting, int cap, int min, int delta) {
        return at(Math.max(0, index(setting, cap, min) + delta), cap, min);
    }

    // ---------------------------------------------------------------------------------------------- words
    /** The slider's words: "max" or "40 blocks". */
    public static Component label(int setting) {
        return setting == MAX ? Component.translatable("gui.rotp_twoh.world.realm_size.max")
                : Component.translatable("gui.rotp_twoh.world.realm_size.blocks", setting);
    }

    /**
     * The line under it: the limit and the parts absorbed, or the limit alone where the server has no Saint's Corpse
     * (all ten count there, which names no part he holds).
     */
    public static Component capLine(int cap, int parts, boolean corpse) {
        if (!corpse || parts < 0) {
            return Component.translatable("gui.rotp_twoh.world.realm_size.cap.plain", cap);
        }
        return Component.translatable(parts == 1 ? "gui.rotp_twoh.world.realm_size.cap.one"
                : "gui.rotp_twoh.world.realm_size.cap", cap, parts);
    }
}
