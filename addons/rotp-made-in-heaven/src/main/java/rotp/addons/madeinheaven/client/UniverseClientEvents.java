package rotp.addons.madeinheaven.client;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.state.UniverseClientState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

@EventBusSubscriber(
        modid = MadeInHeavenAddon.MOD_ID,
        value = Dist.CLIENT)
public final class UniverseClientEvents {
    private UniverseClientEvents() {}

    // The next world sends its own universe.
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        UniverseClientState.reset();
    }
}
