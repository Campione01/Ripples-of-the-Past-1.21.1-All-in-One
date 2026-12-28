package rotp.addons.killerqueen.client;

import com.google.common.collect.MapMaker;
import java.util.Map;

/**
 * The table the particle engine keeps of the bubble each path-break particle came from. With AsyncParticles the engine
 * also adds particles on its worker threads, so the table must stand writes there beside the client tick's reads: a
 * WeakHashMap would lose entries or spin forever in a resize. The keys stay weak, so a particle the engine dropped leaves
 * the table by itself, and are compared by identity, as a particle is.
 */
public final class BubblePathSources {
    private BubblePathSources() {}

    public static <K, V> Map<K, V> newTable() {
        return new MapMaker().weakKeys().makeMap();
    }
}
