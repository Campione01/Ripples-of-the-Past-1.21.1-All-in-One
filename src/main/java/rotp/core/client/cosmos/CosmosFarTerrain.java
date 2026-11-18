package rotp.core.client.cosmos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The far-terrain pose seam: what a far-terrain renderer (the King Crimson Voxy add-on moves Voxy's own quads) reads of the effect
 * whose near plates are breaking on this client, so that the far field follows them. An effect registers a provider at client
 * setup that answers its running session, or null; the far renderer asks {@link #active} at each frame start, on the render
 * thread. Its answers change from frame to frame.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosFarTerrain {
    private static volatile List<Provider> providers = List.of();

    private record Provider(ResourceLocation id, Supplier<? extends Source> session) {}

    /** One effect's session as the far field reads it. */
    public interface Source {
        /** The effect's start on the server clock: one effect, one value. */
        long startedAt();

        /** {@link System#nanoTime} when this client began the session. */
        long createdAt();

        /** Whether the near plates are drawn through a shader pack. */
        boolean iris();

        /** Whether the near plates gave up: the effect goes on without them. */
        boolean failed();

        /** Whether the near plates are built and uploaded and have taken over from the real ground. */
        boolean ready();

        boolean paused();

        /** Whether the timeline runs: {@link #ticks} counts from its start. */
        boolean running();

        int ticks();

        long seed();

        int originX();

        int originY();

        int originZ();

        /** The range of the near plan, which the far plan follows. */
        int nearRange();

        /** The columns the near plates hold; null until the near mesh is built. */
        CosmosNearFootprint footprint();

        /** {@link System#nanoTime} at the start of this render frame, 0 before the first. */
        long frameStartedAt();

        /** Whether this frame uploaded plates. */
        boolean bakedThisFrame();

        /**
         * The plan of the far field out to {@code range}: the near plan's star and seed, its plates flying and tearing by the near
         * plan's law, so that plates either side of the join move alike. May be called off the render thread.
         */
        CosmosPlatePlan farPlan(int range);

        /** The entity id the near shell is drawn with for a pack that declares the effect's marker. */
        int shellEntityId();
    }

    private CosmosFarTerrain() {}

    /** At client setup. Providers are asked in the order they were registered; the first with a session wins. */
    public static synchronized void register(ResourceLocation id, Supplier<? extends Source> session) {
        List<Provider> next = new ArrayList<>(providers);
        for (Provider existing : next) {
            if (existing.id().equals(id)) throw new IllegalArgumentException("far-terrain source already registered: " + id);
        }
        next.add(new Provider(id, session));
        providers = List.copyOf(next);
    }

    /** The session whose plates are breaking on this client, or null. */
    public static Source active() {
        for (Provider provider : providers) {
            Source source = provider.session().get();
            if (source != null) return source;
        }
        return null;
    }
}
