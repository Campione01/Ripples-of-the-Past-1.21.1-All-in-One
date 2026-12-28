package rotp.addons.wired.client;

import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import rotp.addons.wired.WiredAddon;
import rotp.core.api.client.AddonSettingsPages;
import rotp.core.config.editor.ConfigEntry.Side;

/** The winch page opens from Wired's part of the JoJo settings and from the mod list's settings button. */
@EventBusSubscriber(modid = WiredAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class WiredMouthClient {
    private WiredMouthClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        ModList.get().getModContainerById(WiredAddon.MOD_ID).ifPresent(container -> container.registerExtensionPoint(
                IConfigScreenFactory.class, (IConfigScreenFactory) (mod, parent) -> new WiredMouthScreen(parent)));
        AddonSettingsPages.register(WiredAddon.id("winch_look"), Side.CLIENT, Component.translatable(WiredMouthScreen.PAGE),
                Component.translatable(WiredMouthScreen.PAGE + ".tooltip"), WiredMouthScreen::new);
    }
}
