package rotp.addons.twoh.client.overwrite;

import java.util.function.Predicate;

import javax.annotation.Nullable;

/**
 * When the quick wheel opens (frontend brief 6; server brief 6.1: Variation + hold of the overwrite slot, no server
 * state while held). The core resolves the hold with its own click-or-hold timing and presses overwrite_quick on this
 * client, which notes the key it came from here; the next client tick opens the wheel while that key is still down,
 * so its release picks. A press let go before that tick, or one that finds a screen open, opens nothing. Pure.
 */
public final class QuickWheelLatch<K> {
    @Nullable
    private K pending;

    /** The core pressed overwrite_quick with this key. */
    public void press(@Nullable K key) {
        pending = key;
    }

    /** The key to open the wheel with now, taken once: null when no press waits, its key is up, or no room. */
    @Nullable
    public K take(Predicate<K> held, boolean room) {
        K key = pending;
        pending = null;
        return key != null && room && held.test(key) ? key : null;
    }
}
