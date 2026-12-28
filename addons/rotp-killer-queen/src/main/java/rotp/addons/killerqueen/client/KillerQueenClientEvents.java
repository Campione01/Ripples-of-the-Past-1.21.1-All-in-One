package rotp.addons.killerqueen.client;

import rotp.core.api.client.render.EntityPostRenderExtensions;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensions;
import rotp.core.client.ui.marker.MarkerRenderer;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import rotp.addons.killerqueen.client.btd.BtdClientSink;
import rotp.addons.killerqueen.client.btd.BtdCracks;
import rotp.addons.killerqueen.client.btd.BtdHostHudLayer;
import rotp.addons.killerqueen.client.btd.BtdSequenceLayer;
import rotp.addons.killerqueen.client.btd.BtdTargetCueLayer;
import rotp.addons.killerqueen.client.btd.BtdWorldFx;
import rotp.addons.killerqueen.client.btd.KillerQueenGuardRenderer;
import rotp.addons.killerqueen.network.BubbleBombPathBreakPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(
        modid = KillerQueenAddon.MOD_ID,
        value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.MOD)
public final class KillerQueenClientEvents {
    private KillerQueenClientEvents() {}

    @SubscribeEvent
    public static void registerRenderers(
            EntityRenderersEvent.RegisterRenderers event) {
        // the core's Stand renderer, which also shrinks Killer Queen into a host for Bites the Dust
        event.registerEntityRenderer(
                KillerQueenAddon.KILLER_QUEEN_ENTITY.get(),
                KillerQueenStandEntityRenderer::new);
        event.registerEntityRenderer(
                KillerQueenAddon.SNOW_BOMB_ENTITY.get(),
                SnowBombRenderer::new);
        event.registerEntityRenderer(
                KillerQueenAddon.BUBBLE_BOMB_ENTITY.get(),
                BubbleBombRenderer::new);
        event.registerEntityRenderer(
                KillerQueenAddon.SHEER_HEART_ENTITY.get(),
                SheerHeartAttackRenderer::new);
        event.registerEntityRenderer(
                KillerQueenAddon.PRIMARY_BOMB_MARKER_ENTITY.get(),
                PrimaryBombMarkerRenderer::new);
        event.registerEntityRenderer(
                KillerQueenAddon.GUARD_ENTITY.get(),
                KillerQueenGuardRenderer::new);
    }

    @SubscribeEvent
    public static void registerLayers(
            EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(
                SnowBombRenderer.LAYER,
                KillerQueenProjectileModel::createLayer);
        event.registerLayerDefinition(
                BubbleBombRenderer.LAYER,
                KillerQueenProjectileModel::createLayer);
        event.registerLayerDefinition(
                SheerHeartAttackModel.LAYER,
                SheerHeartAttackModel::createLayer);
        event.registerLayerDefinition(
                PrimaryBombMarkerModel.LAYER,
                PrimaryBombMarkerModel::createLayer);
    }

    @SubscribeEvent
    public static void registerGuiLayers(
            RegisterGuiLayersEvent event) {
        // 1.16 (BitesZaDust) drew it after the helmet overlay: under the boss bar, hotbar and chat, not over them
        event.registerAbove(
                VanillaGuiLayers.CAMERA_OVERLAYS,
                KillerQueenAddon.id("bites_the_dust_countdown"),
                new BitesTheDustCountdownOverlay());
        event.registerAbove(
                KillerQueenAddon.id("bites_the_dust_countdown"),
                KillerQueenAddon.id("bites_the_dust_target_cue"),
                new BtdTargetCueLayer());
        event.registerAbove(
                VanillaGuiLayers.HOTBAR,
                KillerQueenAddon.id("bites_the_dust_host"),
                new BtdHostHudLayer());
        BtdHostHudLayer.registerLayout();
        // the rewind of the one who remembers covers everything, the HUD included
        event.registerAboveAll(
                KillerQueenAddon.id("bites_the_dust_sequence"),
                new BtdSequenceLayer());
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        ModList.get()
                .getModContainerById(KillerQueenAddon.MOD_ID)
                .ifPresent(container -> container.registerExtensionPoint(
                        IConfigScreenFactory.class,
                        ConfigurationScreen::new));
        // Bites the Dust's payloads land here on the client; a dedicated server keeps the no-op sink
        BitesTheDustClientSink.install(new BtdClientSink());
        BubbleBombPathBreakPayload.setClientHandler(BubbleBombClientVisibility::playPathBreak);
        event.enqueueWork(() -> {
            MarkerRenderer.registerMarkerRenderer(
                    new BitesTheDustMarker(
                            Minecraft.getInstance()));
            EntityPostRenderExtensions.register(
                    KillerQueenAddon.id("bites_the_dust_tiny"),
                    100,
                    BtdWorldFx::afterEntityRender);
            // G7: the golden cracks over a body before it bursts, on its own model (or its box)
            LivingEntityRenderLayerExtensions.register(
                    KillerQueenAddon.id("bites_the_dust_cracks"),
                    100,
                    BtdCracks::renderLayer);
            EntityPostRenderExtensions.register(
                    KillerQueenAddon.id("bites_the_dust_cracks_box"),
                    110,
                    BtdCracks::afterEntityRender);
        });
    }
}
