package rotp.addons.kingcrimson.client.shatter;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.compat.voxy.KcVoxyFar;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterPackRoute;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterPlateLight;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;

/**
 * Which route the running shader pack gets, from what the pack declares in its id map and never from its name: the core's router
 * for King Crimson's marker, with the plate-level marker read beside it.
 */
@OnlyIn(Dist.CLIENT)
public final class KingCrimsonShatterPackRouter {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final CosmosPackRouter ROUTER = new CosmosPackRouter(
            "King Crimson could not read the shader pack's id map; drawing the universe itself.",
            new CosmosPackRouter.Marker(KingCrimsonShatterPackRoute.MARKER_NAMESPACE, KingCrimsonShatterPackRoute.MARKER_PATH),
            KingCrimsonShatterPackRoute.MARKER_ID,
            (declared, route, extras) -> LOGGER.info(
                    "King Crimson erased space: the shader pack declares {}, route {}, plate levels above {}: {}",
                    declared, KcVoxyFar.usesOpaqueDepth() ? route + "_VOXY_DEPTH" : route,
                    KingCrimsonShatterPlateLight.LAST_LEVEL, wide(route, extras[0])),
            new CosmosPackRouter.Marker(KingCrimsonShatterPackRoute.MARKER_NAMESPACE, KingCrimsonShatterPlateLight.WIDE_MARKER_PATH));

    private KingCrimsonShatterPackRouter() {}

    /** Only asked during an erase and the one warm-up of a King Crimson user's session. */
    public static KingCrimsonShatterPackRoute current() {
        return KingCrimsonShatterPackRoute.of(ROUTER.route());
    }

    /** Whether the running pack reads plate levels above {@link KingCrimsonShatterPlateLight#LAST_LEVEL}: it says so in its id map. */
    public static boolean widePlateLight() {
        return wide(ROUTER.route(), ROUTER.extraId(0));
    }

    private static boolean wide(CosmosPackRoute route, int wideId) {
        return route == CosmosPackRoute.DECLARED && wideId == KingCrimsonShatterPlateLight.WIDE_MARKER_ID;
    }
}
