package rotp.addons.sbrextras.client.wardrobe;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.client.ExtrasClient;
import rotp.addons.sbrextras.network.FeatureSync;
import rotp.addons.sbrextras.wardrobe.StorySets;
import rotp.core.init.ModItems;
import rotp.core.mechanics.clothes.sewing.client.SewingMachineScreen;

@EventBusSubscriber(modid = ExtrasAddon.MOD_ID, value = Dist.CLIENT)
public final class WardrobeSupply {
    private WardrobeSupply() {}

    // The core adds all registered pieces at LOW. Remove only unavailable sets, including search.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fillTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != ModItems.MAIN_TAB.getKey()) return;
        var state = ExtrasClient.current();
        event.getParentEntries().stream().filter(stack -> !StorySets.available(stack, state)).toList()
                .forEach(stack -> event.remove(stack, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS));
    }

    @SubscribeEvent
    public static void onSettings(FeatureSync.Received event) {
        Minecraft mc = Minecraft.getInstance();
        var connection = mc.getConnection();
        if (connection == null || connection.getConnection().channel() != event.channel) return;
        if (event.previous != null && event.previous.allowsNew(Feature.CLOTHING_AND_TACK)
                == event.state.allowsNew(Feature.CLOTHING_AND_TACK)) return;
        if (mc.screen instanceof SewingMachineScreen sewing) {
            sewing.resize(mc, sewing.width, sewing.height);
        }
    }
}
