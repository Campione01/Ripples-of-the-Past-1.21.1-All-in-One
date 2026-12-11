package rotp.addons.twoh.client.hud;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * Heaven Armament (ADDENDUM-50 section 1) as the server last sent it, for every holder this client tracks: the effects
 * lane reads {@link #armed} for the light on a holder and his Stand, the HUD reads the local player's for its icon. A
 * timed armament counts down from the game time it arrived; inside the holder's own Heaven it is permanent until the
 * server says otherwise. Entering and leaving one's own Heaven are said once on the action bar; a press of Heaven
 * Peerless says nothing (its voice line and the icon do).
 */
public final class Armament {
    /** One holder's armament: when its time runs out (game time), or permanent. */
    public record Entry(boolean permanent, long endsAt) {
        public boolean active(long now) {
            return permanent || now < endsAt;
        }

        /** Whole seconds left, rounded up (10 at the start, 1 in the last second), or -1 while permanent. */
        public int secondsLeft(long now) {
            return permanent ? -1 : (int) Math.max(0, (endsAt - now + 19) / 20);
        }
    }

    static final String SAY_PERMANENT = "hud.rotp_twoh.armament.permanent";
    static final String SAY_LEFT_REALM = "hud.rotp_twoh.armament.left_realm";
    /** What the HUD shows instead of a count while permanent. */
    public static final String INFINITE = "∞";

    private static final Map<Integer, Entry> ENTRIES = new HashMap<>();

    private Armament() {}

    /**
     * Takes one armament payload and returns the action-bar key to say for the local player, or null: the start of a
     * permanent armament (he entered his Heaven), and a permanent one going on with time left (he left it).
     */
    @Nullable
    public static String accept(int entityId, boolean active, boolean permanent, int remainingTicks, long now,
            boolean local) {
        Entry before = ENTRIES.get(entityId);
        boolean wasPermanent = before != null && before.permanent() && before.active(now);
        if (!active || !permanent && remainingTicks <= 0) {
            ENTRIES.remove(entityId);
            return null;
        }
        ENTRIES.put(entityId, new Entry(permanent, permanent ? Long.MAX_VALUE : now + remainingTicks));
        if (!local) {
            return null;
        }
        if (permanent && !wasPermanent) {
            return SAY_PERMANENT;
        }
        return !permanent && wasPermanent ? SAY_LEFT_REALM : null;
    }

    /** The holder's armament now, or null. */
    @Nullable
    public static Entry of(int entityId, long now) {
        Entry e = ENTRIES.get(entityId);
        return e != null && e.active(now) ? e : null;
    }

    /** Whether the holder is armed now: the effects lane's question for his light. */
    public static boolean armed(int entityId, long now) {
        return of(entityId, now) != null;
    }

    /** The HUD's count: whole seconds left, or the infinity sign while permanent. */
    public static String label(Entry e, long now) {
        return e.permanent() ? INFINITE : Integer.toString(e.secondsLeft(now));
    }

    public static void reset() {
        ENTRIES.clear();
    }
}
