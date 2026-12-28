package rotp.addons.ger.client;

import java.util.function.IntFunction;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.ger.state.GerRtzPackRoute;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.cosmos.CosmosEntityIds;
import rotp.core.client.cosmos.CosmosPackRouter;
import rotp.core.client.cosmos.CosmosRenderExtent;

/**
 * Return to Zero's door to what the player runs, through the core: the pack's route for its marker, read from what the pack declares
 * in its id map and never from its name, the entity id its shell carries, and the extent an upscaler fills.
 */
@OnlyIn(Dist.CLIENT)
public final class GerRtzPackAccess {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final CosmosPackRouter ROUTER = new CosmosPackRouter(
            "Return to Zero could not read the shader pack's id map; drawing the cosmos itself.",
            new CosmosPackRouter.Marker(GerRtzPackRoute.MARKER_NAMESPACE, GerRtzPackRoute.MARKER_PATH),
            GerRtzPackRoute.MARKER_ID,
            (declared, route, extras) -> LOGGER.info("Return to Zero's cosmos: the shader pack declares {}, route {}", declared, route));

    private GerRtzPackAccess() {}

    /** Only asked during Return to Zero. */
    static GerRtzPackRoute route() {
        return GerRtzPackRoute.of(ROUTER.route());
    }

    public static boolean inShadowPass() {
        return ClientRenderCompatibility.isIrisShadowPass();
    }

    /**
     * Runs {@code write} with this id captured in the vertices it writes, for a pack that declares it. Any other pack could mean anything by
     * the id, so it gets none; the id before stays for the next entity.
     */
    static <T> T withEntityId(int entityId, boolean declared, IntFunction<T> write) {
        return CosmosEntityIds.withEntityId(declared ? entityId : CosmosEntityIds.NO_ENTITY_ID,
                captured -> write.apply(captured && declared ? entityId : CosmosEntityIds.NO_ENTITY_ID));
    }

    /** Whether the pack can be told the void's id at all: without it a declaring pack cannot find the void. */
    static boolean canCaptureEntityId() {
        return CosmosEntityIds.available();
    }

    /** The part of the world's depth texture the pack has filled: an upscaler renders into a corner of it. */
    static int[] renderExtent(int width, int height) {
        return CosmosRenderExtent.of(width, height);
    }
}
