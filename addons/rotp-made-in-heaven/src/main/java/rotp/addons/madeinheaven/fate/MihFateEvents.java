package rotp.addons.madeinheaven.fate;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.api.UniverseEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** The visions of fate's events. */
@EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID)
public final class MihFateEvents {
    private MihFateEvents() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MihFateService.tick(event.getServer());
    }

    // Everyone is held while a cinematic plays; no vision outlives its start.
    @SubscribeEvent
    public static void onCinematicStarted(UniverseEvent.CinematicStarted event) {
        MihFateService.onCinematic(event.server());
    }

    @SubscribeEvent
    public static void onSecondReset(UniverseEvent.SecondReset event) {
        MihFateService.onSecondReset(event.server());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        MihFateService.reset(event.getServer());
    }
}
