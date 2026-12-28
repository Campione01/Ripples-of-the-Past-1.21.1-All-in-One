package rotp.addons.sbrextras.client.plate;

import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.addons.sbrextras.plate.PlateFeature;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PlateCreative {
    private PlateCreative() {}

    @SubscribeEvent
    public static void populate(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != CreativeModeTabs.TOOLS_AND_UTILITIES) {
            return;
        }
        PlateFeature.tabStacks(ExtrasClient.current()).forEach(event::accept);
    }
}
