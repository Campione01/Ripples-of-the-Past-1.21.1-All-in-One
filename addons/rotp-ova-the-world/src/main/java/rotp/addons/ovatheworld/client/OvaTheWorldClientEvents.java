package rotp.addons.ovatheworld.client;

import java.util.Set;

import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.init.ModSoundEvents;

import rotp.addons.ovatheworld.OvaTheWorldAddon;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;

@EventBusSubscriber(
        modid = OvaTheWorldAddon.MOD_ID,
        value = Dist.CLIENT)
public final class OvaTheWorldClientEvents {
    private OvaTheWorldClientEvents() {}

    // The skin selects its recording after PlaySoundEvent. Keep the same channel and sample.
    @SubscribeEvent
    public static void onStopSound(PlaySoundSourceEvent event) {
        var cue = event.getSound();
        if (cue.getSource() != SoundSource.AMBIENT || !ModSoundEvents.THE_WORLD_TIME_STOP.getId().equals(cue.getLocation())) {
            return;
        }
        var listener = event.getEngine().getListenerTransform().position();
        if (StopSound.beyond(cue.getSound().getLocation().toString(), cue.getSound().getAttenuationDistance(), cue.getVolume(),
                listener.distanceToSqr(cue.getX(), cue.getY(), cue.getZ()))) {
            event.getChannel().disableAttenuation();
        }
    }

    static final class StopSound {
        private static final String BASE = OvaTheWorldAddon.MOD_ID + ":stand/the_world_ova_time_stop";
        private static final Set<String> CLIPS = Set.of(BASE, BASE + "_2", BASE + "_3", BASE + "_4");

        static boolean beyond(String clip, int distance, float volume, double distanceSquared) {
            double reach = distance * Math.max(1.0F, volume);
            return CLIPS.contains(clip) && distanceSquared >= reach * reach;
        }
    }

    @SubscribeEvent
    public static void registerRenderers(
            EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                OvaTheWorldAddon.THE_WORLD_OVA_ENTITY.get(),
                StandEntityRenderer::new);
    }
}
