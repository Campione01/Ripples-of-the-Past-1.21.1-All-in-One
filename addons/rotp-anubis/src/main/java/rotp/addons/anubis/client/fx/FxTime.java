package rotp.addons.anubis.client.fx;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import rotp.core.client.ClientTimeStopHandler;

/** How far this frame is into the tick, for things that stand still while time does. */
public final class FxTime {
    private FxTime() {}

    /** For whatever belongs to this being: it goes on moving in stopped time if they do. */
    public static float partialOf(Entity being) {
        return ClientTimeStopHandler.getConstantEntityPartialTick(being, partial());
    }

    public static boolean standsStillFor(Entity being) {
        return ClientTimeStopHandler.isEntityVisuallyFrozen(being);
    }

    private static float partial() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }
}
