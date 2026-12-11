package rotp.addons.twoh.client.blackhole;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;

/**
 * Which way the black hole is drawn (BLACKHOLE-FX.md 6.1): with no shader pack as our post-process on the vanilla frame,
 * under any Iris pack after the pack's final image. The same shader both ways; no setting. Logged once per change.
 */
@OnlyIn(Dist.CLIENT)
final class BlackHoleRoute {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static CosmosPackRoute last;

    private BlackHoleRoute() {}

    static CosmosPackRoute current() {
        CosmosPackRoute route = CosmosPackRouter.general();
        if (route != last) {
            last = route;
            LOGGER.info("Black hole: route {}", route);
        }
        return route;
    }

    static boolean underPack() {
        return current() != CosmosPackRoute.NO_SHADERS;
    }
}
