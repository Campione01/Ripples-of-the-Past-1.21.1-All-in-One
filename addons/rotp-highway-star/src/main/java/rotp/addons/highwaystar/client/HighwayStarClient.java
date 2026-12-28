package rotp.addons.highwaystar.client;

import rotp.addons.highwaystar.HighwayStarAddon;
import rotp.addons.highwaystar.network.HighwayStarPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = HighwayStarAddon.MOD_ID, dist = Dist.CLIENT)
public final class HighwayStarClient {
    public HighwayStarClient(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modEventBus.addListener(HighwayStarClient::registerRenderers);
        HighwayStarRoomClient.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, PlaySoundEvent.class, HighwayStarClient::trackingVoice);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderLivingEvent.Pre.class,
                event -> HighwayStarSmellVision.onRenderLiving(event));
        HighwayStarPayloads.installClientHandlers(
                HighwayStarSmellVision::onSmellPayload,
                payload -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.screen == null) {
                        mc.setScreen(new TrackingScreen(payload.targets()));
                    }
                });
    }

    private static void trackingVoice(PlaySoundEvent event) {
        if (event.getSound() instanceof EntityBoundSoundInstance voice
                && HighwayStarAddon.TRACKING_VOICE.getId().equals(voice.getLocation())) {
            event.setSound(new SimpleSoundInstance(voice.getLocation(), voice.getSource(), 1.0F, 1.0F,
                    SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(HighwayStarAddon.HIGHWAY_STAR_ENTITY.get(), HighwayStarRenderer::new);
        event.registerEntityRenderer(HighwayStarAddon.SOLE_ENTITY.get(), HighwayStarSoleRenderer::new);
        event.registerEntityRenderer(HighwayStarAddon.ROOM_ENTITY.get(), HighwayStarRoomRenderer::new);
    }
}
