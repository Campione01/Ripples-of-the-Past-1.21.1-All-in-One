package rotp.addons.twoh.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import rotp.addons.twoh.net.CorpsePowerPayload;

/**
 * What the server has told this client about its own The World Over Heaven: soul energy and touch marks. The payload
 * hooks write here; the soul HUD and the mark renderer read it. The overwrite charge is held until the overwrite's
 * second design.
 */
public final class TwohClientState {
    private static final long NONE = Long.MIN_VALUE;
    /** How long a gain or a one-off spend stays beside the count. */
    public static final int CHANGE_SHOW_TICKS = 30;

    private static boolean soulsKnown;
    private static long souls;
    private static CorpsePowerPayload corpsePower = new CorpsePowerPayload(0, false, 0);
    private static long gain;
    private static long gainTime = NONE;
    private static long spend;
    private static long spendTime = NONE;
    private static long drainPerSecond;
    private static int ticksToDoubling = -1;
    private static long drainTime = NONE;
    private static final Map<Integer, Long> MARKS = new HashMap<>();
    private static final Set<Integer> MARKS_WAITING = new HashSet<>();
    private static final Set<Integer> MARKS_REALM = new HashSet<>();
    /** A mark of the overwrite's second design: it stays until the entity is gone. */
    private static final long NO_EXPIRY = Long.MAX_VALUE;

    private TwohClientState() {}

    static long now() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.getGameTime() : 0L;
    }

    /**
     * rotp_twoh:soul_energy. {@code drainPerSecond} is what continuous effects take each second (0 when none);
     * {@code ticksToDoubling} counts down to the next doubling of a time stop's drain, -1 when it does not double.
     */
    public static void acceptSoulEnergy(long value, long delta, long drainPerSecond, int ticksToDoubling) {
        long now = now();
        souls = value;
        soulsKnown = true;
        TwohClientState.drainPerSecond = Math.max(0, drainPerSecond);
        TwohClientState.ticksToDoubling = drainPerSecond > 0 ? ticksToDoubling : -1;
        drainTime = now;
        if (delta > 0) {
            // gains that land close together add up instead of flickering
            gain = gainTime != NONE && now - gainTime < CHANGE_SHOW_TICKS ? gain + delta : delta;
            gainTime = now;
        }
        else if (delta < 0 && drainPerSecond <= 0) {
            spend = spendTime != NONE && now - spendTime < CHANGE_SHOW_TICKS ? spend - delta : -delta;
            spendTime = now;
        }
    }

    /** rotp_twoh:touch_marks: the whole set, replacing the last one. */
    public static void acceptTouchMarks(int[] entityIds, long[] expiryGameTimes) {
        clearMarks();
        for (int i = 0; i < entityIds.length && i < expiryGameTimes.length; i++) {
            if (TwohStands.isSelfOrOwnStand(entityIds[i])) {
                continue;
            }
            MARKS.put(entityIds[i], expiryGameTimes[i]);
        }
    }

    /**
     * rotp_twoh:touch_marks of the overwrite's second design: marks without an end, each saying whether an assignment
     * waits on it and whether it carries one of the user's realm-bound states.
     */
    public static void acceptMarks(int[] entityIds, boolean[] waiting, boolean[] realmBound) {
        clearMarks();
        for (int i = 0; i < entityIds.length; i++) {
            if (TwohStands.isSelfOrOwnStand(entityIds[i])) {
                continue;
            }
            MARKS.put(entityIds[i], NO_EXPIRY);
            if (i < waiting.length && waiting[i]) {
                MARKS_WAITING.add(entityIds[i]);
            }
            if (i < realmBound.length && realmBound[i]) {
                MARKS_REALM.add(entityIds[i]);
            }
        }
    }

    private static void clearMarks() {
        MARKS.clear();
        MARKS_WAITING.clear();
        MARKS_REALM.clear();
    }

    public static boolean markWaiting(int entityId) {
        return MARKS_WAITING.contains(entityId);
    }

    public static boolean markRealmBound(int entityId) {
        return MARKS_REALM.contains(entityId);
    }

    /** Marks belong to a level: a dimension change drops them until the server sends the new set. */
    public static void dropMarks() {
        clearMarks();
    }

    public static void reset() {
        corpsePower = new CorpsePowerPayload(0, false, 0);
        soulsKnown = false;
        souls = 0;
        gain = 0;
        gainTime = NONE;
        spend = 0;
        spendTime = NONE;
        drainPerSecond = 0;
        ticksToDoubling = -1;
        drainTime = NONE;
        clearMarks();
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

    /** Ticks since the last gain, or -1 once it is no longer shown. */
    public static long gainAge() {
        return age(gainTime);
    }

    public static long gain() {
        return gain;
    }

    public static long spendAge() {
        return age(spendTime);
    }

    public static long spend() {
        return spend;
    }

    private static long age(long time) {
        if (time == NONE) {
            return -1;
        }
        long age = now() - time;
        return age >= 0 && age < CHANGE_SHOW_TICKS ? age : -1;
    }

    /** The current drain per second; it ends on its own if no update came for two seconds. */
    public static long drainPerSecond() {
        if (drainPerSecond <= 0 || drainTime == NONE || now() - drainTime > 40) {
            return 0;
        }
        return drainPerSecond;
    }

    /** Ticks left until the drain doubles, counted down locally from the last update; -1 when it does not double. */
    public static int ticksToDoubling() {
        if (ticksToDoubling < 0 || drainPerSecond() == 0) {
            return -1;
        }
        return (int) Math.max(0, ticksToDoubling - (now() - drainTime));
    }

    /** Ticks left on this entity's mark, or -1 when it carries none. */
    public static long markTicksLeft(int entityId) {
        Long expiry = MARKS.get(entityId);
        if (expiry == null) {
            return -1L;
        }
        if (expiry == NO_EXPIRY) {
            return Long.MAX_VALUE;
        }
        long left = expiry - now();
        if (left <= 0) {
            MARKS.remove(entityId);
            MARKS_WAITING.remove(entityId);
            MARKS_REALM.remove(entityId);
            return -1L;
        }
        return left;
    }

    /** A copy, so a caller may look marks up (and drop expired ones) while it walks them. */
    public static List<Integer> markedIds() {
        return List.copyOf(MARKS.keySet());
    }

    public static boolean hasMarks() {
        return !MARKS.isEmpty();
    }
}
