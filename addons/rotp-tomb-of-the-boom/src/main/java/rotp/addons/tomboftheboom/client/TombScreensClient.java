package rotp.addons.tomboftheboom.client;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.client.ui.marker.MarkerRenderer;

/** The disguise picker and the blood marker. */
public final class TombScreensClient {
    private TombScreensClient() {}

    public static void openDisguisePicker() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null && mc.player != null && TombOfTheBoomAddon.hasStand(mc.player)) {
            mc.setScreen(new DisguiseScreen());
        }
    }

    @EventBusSubscriber(modid = TombOfTheBoomAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> MarkerRenderer.registerMarkerRenderer(new TombBloodMarker(Minecraft.getInstance())));
        }
    }
}
