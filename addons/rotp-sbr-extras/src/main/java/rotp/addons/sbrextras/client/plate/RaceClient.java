package rotp.addons.sbrextras.client.plate;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.plate.RaceTransfer;

/** Opens the roster on the server's answer to a plate used in hand. */
@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class RaceClient {
    private RaceClient() {}

    @SubscribeEvent
    public static void onReceived(RaceTransfer.Received event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof RaceRosterScreen open) {
            open.update(event.view);
        }
        else if (mc.screen == null) {
            mc.setScreen(new RaceRosterScreen(event.view));
        }
    }
}
