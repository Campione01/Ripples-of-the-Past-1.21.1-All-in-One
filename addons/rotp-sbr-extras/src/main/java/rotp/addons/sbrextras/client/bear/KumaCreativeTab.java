package rotp.addons.sbrextras.client.bear;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.bear.BearFeature;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.core.init.ModItems;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class KumaCreativeTab {
    private KumaCreativeTab() {}

    @SubscribeEvent
    public static void addBear(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == ModItems.MAIN_TAB.getKey()) {
            BearFeature.tabStacks(ExtrasClient.current()).forEach(event::accept);
        }
    }
}
