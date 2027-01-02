package rotp.addons.anubis.client.fx;

import net.minecraft.world.entity.Entity;
import rotp.core.client.ClientTimeStopHandler;
import rotp.core.client.util.functions.ClientUtil;

/** How far this frame is into the tick, for things that stand still while time does. */
public final class FxTime {
    private FxTime() {}

    /** For whatever belongs to this being: it goes on moving in stopped time if they do, and at their own rate in a slowed one. */
    public static float partialOf(Entity being) {
        return ClientUtil.partialTick(being);
    }

    public static boolean standsStillFor(Entity being) {
        return ClientTimeStopHandler.isEntityVisuallyFrozen(being);
    }
}
