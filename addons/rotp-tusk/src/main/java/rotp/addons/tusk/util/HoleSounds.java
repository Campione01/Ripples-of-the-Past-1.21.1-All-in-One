package rotp.addons.tusk.util;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.HoleControl;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class HoleSounds {
    private static final double RELAY_RANGE_SQUARED = 16.0 * 16.0;

    private HoleSounds() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void atPosition(PlayLevelSoundEvent.AtPosition event) {
        relay(event, event.getPosition());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void atEntity(PlayLevelSoundEvent.AtEntity event) {
        relay(event, event.getEntity().position());
    }

    private static void relay(PlayLevelSoundEvent event, Vec3 origin) {
        Holder<SoundEvent> sound = event.getSound();
        if (!(event.getLevel() instanceof ServerLevel level) || sound == null) {
            return;
        }

        float volume = event.getNewVolume();
        double normalRange = sound.value().getRange(volume);
        double normalRangeSquared = normalRange * normalRange;
        ClientboundSoundPacket packet = null;
        for (ServerPlayer player : level.players()) {
            if (!player.hasData(TuskAddon.TUSK_STATE)
                    || player.position().distanceToSqr(origin) < normalRangeSquared) {
                continue;
            }
            HoleControl control = TuskAddon.state(player).holes();
            if (control.active() && control.eye().distanceToSqr(origin) < RELAY_RANGE_SQUARED) {
                if (packet == null) {
                    // The sound's entity may be outside the pilot's tracking range.
                    packet = new ClientboundSoundPacket(sound, event.getSource(), origin.x, origin.y, origin.z,
                            volume, event.getNewPitch(), ThreadLocalRandom.current().nextLong());
                }
                player.connection.send(packet);
            }
        }
    }
}
