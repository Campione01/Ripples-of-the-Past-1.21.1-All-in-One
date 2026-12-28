package rotp.addons.tusk.util;

import com.google.common.collect.MapMaker;
import java.util.Map;

/**
 * The table CavalryParticlesMixin keeps of the Tusk thing each particle came from. With AsyncParticles the engine makes
 * particles on its worker threads too, so the table is written there while the client thread reads and prunes it: a
 * WeakHashMap would lose entries or spin forever in a resize. The keys stay weak, so a particle the engine dropped
 * leaves the table by itself, and are compared by identity, as a particle is.
 */
public final class TuskParticleSources {
    private TuskParticleSources() {}

    public static <K, V> Map<K, V> newTable() {
        return new MapMaker().weakKeys().makeMap();
    }
}
