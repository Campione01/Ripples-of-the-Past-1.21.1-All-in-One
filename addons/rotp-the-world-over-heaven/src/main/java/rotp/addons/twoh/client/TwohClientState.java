package rotp.addons.twoh.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import rotp.addons.twoh.net.CorpsePowerPayload;
import rotp.addons.twoh.net.TouchMarksV2Payload;

/**
 * What the server has told this client about its own The World Over Heaven: soul energy and touch marks. The payload
 * hooks write here; the soul HUD and the mark renderer read it. The overwrite charge is held until the overwrite's
 * second design.
 */
public final class TwohClientState {
    private static final long NONE = Long.MIN_VALUE;
    /** How long the glyph beside the count lights up after a gain. */
    private static final int GAIN_FLASH_TICKS = 10;

    private static boolean soulsKnown;
    private static long souls;
    private static CorpsePowerPayload corpsePower = new CorpsePowerPayload(0, false, 0);
    private static long gainTime = NONE;
    private static final Map<Integer, Held> MARKS = new HashMap<>();

    /** @param since when it was set, by {@link Util#getMillis}; a mark that is renewed keeps it */
    private record Held(TouchMarksV2Payload.Mark mark, long since) {
        long left() {
            return mark.remainingTicks(now());
        }
    }

    private TwohClientState() {}

    static long now() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.getGameTime() : 0L;
    }

    /** rotp_twoh:soul_energy. */
    public static void acceptSoulEnergy(long value, long delta) {
        souls = value;
        soulsKnown = true;
        if (delta > 0) {
            gainTime = now();
        }
    }

    /** rotp_twoh:touch_marks: the whole set, replacing the last one. */
    public static void acceptTouchMarks(int[] entityIds, long[] expiryGameTimes) {
        MARKS.clear();
        for (int i = 0; i < entityIds.length && i < expiryGameTimes.length; i++) {
            acceptMark(new TouchMarksV2Payload.Mark(entityIds[i], false, false, expiryGameTimes[i]));
        }
    }

    /** Compatibility snapshot from callers that only know permanent marks. */
    public static void acceptMarks(int[] entityIds, boolean[] waiting, boolean[] realmBound) {
        MARKS.clear();
        for (int i = 0; i < entityIds.length; i++) {
            acceptMark(new TouchMarksV2Payload.Mark(entityIds[i], i < waiting.length && waiting[i],
                    i < realmBound.length && realmBound[i]));
        }
    }

    /** Apply only the changed rows so a refreshed deadline never rebuilds the whole list. */
    static void acceptMarks(TouchMarksV2Payload payload) {
        if (payload.reset()) MARKS.clear();
        payload.removedIds().forEach(MARKS::remove);
        payload.marks().forEach(TwohClientState::acceptMark);
    }

    private static void acceptMark(TouchMarksV2Payload.Mark mark) {
        if (TwohStands.isSelfOrOwnStand(mark.entityId())) {
            MARKS.remove(mark.entityId());
        } else {
            MARKS.merge(mark.entityId(), new Held(mark, Util.getMillis()), (old, now) -> new Held(mark, old.since()));
        }
    }

    public static boolean markWaiting(int entityId) {
        Held held = MARKS.get(entityId);
        return held != null && held.mark().pending() && held.left() > 0;
    }

    public static boolean markRealmBound(int entityId) {
        Held held = MARKS.get(entityId);
        return held != null && held.mark().realmBound() && held.left() > 0;
    }

    /** For how many milliseconds an entity has had its mark, renewed or not; Long.MAX_VALUE without one. */
    public static long markAgeMs(int entityId) {
        Held held = MARKS.get(entityId);
        return held == null ? Long.MAX_VALUE : Util.getMillis() - held.since();
    }

    /** Marks belong to a level: a dimension change drops them until the server sends the new set. */
    public static void dropMarks() {
        MARKS.clear();
    }

    public static void reset() {
        corpsePower = new CorpsePowerPayload(0, false, 0);
        soulsKnown = false;
        souls = 0;
        gainTime = NONE;
        MARKS.clear();
    }

    static void acceptCorpsePower(CorpsePowerPayload payload) {
        corpsePower = payload;
    }

    public static CorpsePowerPayload corpsePower() {
        return corpsePower;
    }

    public static boolean soulsKnown() {
        return soulsKnown;
    }

    public static long souls() {
        return souls;
    }

    /** Whether souls came in a moment ago. */
    public static boolean justGained() {
        long age = now() - gainTime;
        return gainTime != NONE && age >= 0 && age < GAIN_FLASH_TICKS;
    }

    /** Ticks left by the level clock, Long.MAX_VALUE for a permanent mark, or -1 if absent or expired. */
    public static long markTicksLeft(int entityId) {
        Held held = MARKS.get(entityId);
        if (held == null) return -1L;
        long left = held.left();
        if (left > 0) return left;
        MARKS.remove(entityId);
        return -1L;
    }

    /** A copy, so a caller may look marks up (and drop expired ones) while it walks them. */
    public static List<Integer> markedIds() {
        return List.copyOf(MARKS.keySet());
    }

    public static boolean hasMarks() {
        return !MARKS.isEmpty();
    }
}
