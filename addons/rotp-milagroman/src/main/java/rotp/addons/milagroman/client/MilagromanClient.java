package rotp.addons.milagroman.client;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import rotp.addons.milagroman.Content;
import rotp.addons.milagroman.MilagromanAddon;
import rotp.addons.milagroman.ShowPayload;

@Mod(value = MilagromanAddon.MOD_ID, dist = Dist.CLIENT)
public final class MilagromanClient {
    public MilagromanClient(IEventBus modBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        ShowPayload.onClient = NoteOverlay::show;
        modBus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener(BoxModels.INSTANCE));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(Content.SPIRIT.get(), SpiritRenderer::new));
        // Below the bars, so that hearts and hotbar stay free.
        modBus.addListener((RegisterGuiLayersEvent event) ->
                event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, MilagromanAddon.id("notes"), NoteOverlay::render));
        MoneyModels.register(modBus);
        NeoForge.EVENT_BUS.addListener(VillagerShadow::render);
        NeoForge.EVENT_BUS.addListener(MoneyHeap::render);
        NeoForge.EVENT_BUS.addListener(MilagromanClient::tooltip);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            NoteOverlay.forget();
            MoneyHeap.forget();
        });
    }

    private static void tooltip(ItemTooltipEvent event) {
        var mark = event.getItemStack().get(Content.MARK);
        if (mark == null || event.getToolTip().isEmpty()) return;
        event.getToolTip().add(1, Component.literal(mark.printed()).withStyle(ChatFormatting.GRAY));
    }
}
