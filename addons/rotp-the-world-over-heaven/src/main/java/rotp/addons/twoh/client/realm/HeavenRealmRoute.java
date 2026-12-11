package rotp.addons.twoh.client.realm;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;

/**
 * Which way the realm is drawn (REALM-FX.md 6.1): with no shader pack as the sky, under any Iris pack by the general route.
 * The realm declares no pack marker yet (no pack change this round, ITRP-HANDOFF.md stays a ready spec), so the route is
 * the core's general answer. Logged once per change, for the in-game rows.
 */
@OnlyIn(Dist.CLIENT)
final class HeavenRealmRoute {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static CosmosPackRoute last;

    private HeavenRealmRoute() {}

    static CosmosPackRoute current() {
        CosmosPackRoute route = CosmosPackRouter.general();
        if (route != last) {
            last = route;
            LOGGER.info("Heaven realm: route {}", route);
        }
        return route;
    }
}
