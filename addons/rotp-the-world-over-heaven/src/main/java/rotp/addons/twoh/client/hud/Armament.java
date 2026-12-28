package rotp.addons.twoh.client.hud;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * Heaven Armament (ADDENDUM-50 section 1) as the server last sent it, for every holder this client tracks: the effects
 * lane reads {@link #armed} for the light on a holder and his Stand, the HUD reads the local player's for its icon. A
 * timed armament counts down from the game time it arrived; inside the holder's own Heaven it is permanent until the
 * server says otherwise. The icon tells which; nothing is said of it.
 */
public final class Armament {
    /** One holder's armament: when its time runs out (game time), or permanent. */
    public record Entry(boolean permanent, long endsAt) {
        public boolean active(long now) {
            return permanent || now < endsAt;
        }
    }

    private static final Map<Integer, Entry> ENTRIES = new HashMap<>();

    private Armament() {}

    /** Takes one armament payload; {@code now} is the client's game time. */
    public static void accept(int entityId, boolean active, boolean permanent, int remainingTicks, long now) {
        if (!active || !permanent && remainingTicks <= 0) {
            ENTRIES.remove(entityId);
            return;
        }
        ENTRIES.put(entityId, new Entry(permanent, permanent ? Long.MAX_VALUE : now + remainingTicks));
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

    public static void reset() {
        ENTRIES.clear();
    }
}
