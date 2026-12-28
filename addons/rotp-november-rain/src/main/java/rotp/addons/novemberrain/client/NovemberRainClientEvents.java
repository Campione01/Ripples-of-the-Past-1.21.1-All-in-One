package rotp.addons.novemberrain.client;

import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.client.rainfx.ZoneRainState;
import rotp.addons.novemberrain.client.rainfx.own.OwnRainPass;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid = NovemberRainAddon.MOD_ID, value = Dist.CLIENT)
public final class NovemberRainClientEvents {
    private NovemberRainClientEvents() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                NovemberRainAddon.NOVEMBER_RAIN_ENTITY.get(),
                NovemberRainStandRenderer::new);
        event.registerEntityRenderer(
                NovemberRainAddon.RAIN_DROP.get(),
                RainDropRenderer::new);
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(RainDropModel.LAYER_LOCATION, RainDropModel::createBodyLayer);
    }

    /** Precision Drop's and the rain thread's columns become short-lived zones; no particle object is made. */
    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpecial(NovemberRainAddon.RAIN_COLUMN.get(), (type, level, x, y, z, xd, yd, zd) -> {
            ZoneRainState.addDropColumn(x, y, z, xd, yd, zd);
            return null;
        });
    }

    @SubscribeEvent
    public static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(OwnRainPass.reloadListener());
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        ModList.get().getModContainerById(NovemberRainAddon.MOD_ID).ifPresent(container -> container.registerExtensionPoint(
                IConfigScreenFactory.class, ConfigurationScreen::new));
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, NovemberRainAddon.id("cut_eyelid"), new CutEyelidOverlay());
    }
}
