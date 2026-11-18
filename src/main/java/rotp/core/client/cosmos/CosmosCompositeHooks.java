package rotp.core.client.cosmos;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Work that must run after the world and the hand are drawn under a shader pack and before the pack's composites: where an effect
 * moves its shell's depth ({@link CosmosDepthMask}). The core's mixin calls {@link #beforeComposites} at the head of the pipeline's
 * level finalisation; without a pack nothing calls it. Hooks run on the render thread in the order they were registered.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosCompositeHooks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<ResourceLocation> FAILED = ConcurrentHashMap.newKeySet();
    private static volatile List<Hook> hooks = List.of();

    private record Hook(ResourceLocation id, Runnable run) {}

    private CosmosCompositeHooks() {}

    /** At client setup. A hook should return at once while its effect does not run; it must not throw for one that does not. */
    public static synchronized void register(ResourceLocation id, Runnable hook) {
        List<Hook> next = new ArrayList<>(hooks);
        for (Hook existing : next) {
            if (existing.id().equals(id)) throw new IllegalArgumentException("pre-composite hook already registered: " + id);
        }
        next.add(new Hook(id, hook));
        hooks = List.copyOf(next);
    }

    /** Called by the core's mixin; a hook that throws is logged (with its trace the first time) and the others still run. */
    public static void beforeComposites() {
        for (Hook hook : hooks) {
            try {
                hook.run().run();
            } catch (RuntimeException | LinkageError failure) {
                if (FAILED.add(hook.id())) {
                    LOGGER.warn("The pre-composite hook {} failed; later failures are logged at debug level.", hook.id(), failure);
                } else {
                    LOGGER.debug("The pre-composite hook {} failed again: {}", hook.id(), failure.toString());
                }
            }
        }
    }
}
