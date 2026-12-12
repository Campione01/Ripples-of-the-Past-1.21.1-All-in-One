package rotp.addons.tusk.util;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.HoleBodyEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.network.TuskExecutionVoicePayload;
import rotp.addons.tusk.network.TuskStopExecutionVoicePayload;
import rotp.addons.tusk.state.HoleControl;
import rotp.core.powersystem.standpower.StandPower;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class ExecutionVoiceTimeline {
    public static final float AUDIBLE_RANGE = 64.0F;
    public static final double DELIVERY_RANGE = 128.0;

    private static final Map<UUID, Active> ACTIVE = new LinkedHashMap<>();

    private ExecutionVoiceTimeline() {}

    public static int duration(SoundEvent sound) {
        ResourceLocation soundId = sound.getLocation();
        if (!TuskAddon.MOD_ID.equals(soundId.getNamespace())) {
            return 0;
        }
        return switch (soundId.getPath()) {
            case "johnny_lesson5" -> 83;
            case "johnny_lesson5_ora" -> 241;
            case "johnny_lesson5_ora2" -> 254;
            case "d4c_breach_start" -> 73;
            case "tusk_breach_chomimi" -> 56;
            case "tusk3_control" -> 48;
            case "tusk3_self_enter" -> 63;
            default -> 0;
        };
    }

    public static boolean play(LivingEntity speaker, SoundEvent sound) {
        return play(null, speaker, sound);
    }

    public static boolean play(TuskEntity controller, LivingEntity speaker, SoundEvent sound) {
        int ticks = duration(sound);
        if (ticks == 0) {
            return false;
        }
        if (speaker == null || !(speaker.level() instanceof ServerLevel)) {
            return true;
        }

        if (speaker.hasData(TuskAddon.TUSK_STATE)) {
            HoleControl holes = speaker.getData(TuskAddon.TUSK_STATE).holes();
            if (holes.active()) {
                HoleBodyEntity projection = holes.projection();
                if (projection != null) {
                    speaker = projection;
                }
            }
        }
        if (!(speaker.level() instanceof ServerLevel level)) {
            return true;
        }

        PlayLevelSoundEvent.AtEntity event = EventHooks.onPlaySoundAtEntity(
                speaker, Holder.direct(sound), speaker.getSoundSource(), 1.0F, 1.0F);
        Holder<SoundEvent> actualSound = event.getSound();
        float pitch = event.getNewPitch();
        if (event.isCanceled() || actualSound == null || !Float.isFinite(pitch) || pitch <= 0.0F) {
            return true;
        }

        Active voice = new Active(controller, speaker, level, actualSound.value().getLocation(),
                event.getSource(), ticks, event.getNewVolume(), pitch);
        ACTIVE.put(voice.playback, voice);
        for (ServerPlayer player : level.players()) {
            voice.deliver(player);
        }
        return true;
    }

    public static void stopFor(TuskEntity controller) {
        stopFor(controller, null);
    }

    public static void stopFor(TuskEntity controller, String sound) {
        if (controller == null || controller.level().isClientSide) {
            return;
        }
        Iterator<Active> voices = ACTIVE.values().iterator();
        while (voices.hasNext()) {
            Active voice = voices.next();
            if (voice.controller == controller && (sound == null || voice.sound.getPath().equals(sound))) {
                voice.stop();
                voices.remove();
            }
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        Iterator<Active> voices = ACTIVE.values().iterator();
        while (voices.hasNext()) {
            Active voice = voices.next();
            if (voice.level.getServer() != event.getServer()
                    || voice.speaker.level() != voice.level || voice.invalidController()) {
                voice.stop();
                voices.remove();
            } else if (voice.age() >= voice.duration) {
                voices.remove();
            } else if (event.getServer().getTickCount() % 5 == 0) {
                for (ServerPlayer player : voice.level.players()) {
                    voice.deliver(player);
                }
            }
        }
    }

    private static void forget(UUID player) {
        for (Active voice : ACTIVE.values()) {
            voice.sent.remove(player);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }

    private static final class Active {
        private final UUID playback = UUID.randomUUID();
        private final TuskEntity controller;
        private final LivingEntity speaker;
        private final ServerLevel level;
        private final ResourceLocation sound;
        private final SoundSource source;
        private final long start;
        private final int duration;
        private final float volume;
        private final float pitch;
        private final Map<UUID, ServerPlayer> sent = new HashMap<>();

        private Active(TuskEntity controller, LivingEntity speaker, ServerLevel level,
                ResourceLocation sound, SoundSource source, int ticks, float volume, float pitch) {
            this.controller = controller;
            this.speaker = speaker;
            this.level = level;
            this.sound = sound;
            this.source = source;
            this.start = level.getGameTime();
            this.duration = (int) Math.ceil(ticks / pitch);
            this.volume = volume;
            this.pitch = pitch;
        }

        private int age() {
            return (int) (level.getGameTime() - start);
        }

        private boolean invalidController() {
            if (controller == null) {
                return false;
            }
            LivingEntity user = controller.getUser();
            StandPower power = controller.getUserPower();
            return controller.isRemoved() || !controller.isAlive() || controller.level() != level
                    || controller.getAct() != TuskAddon.ACT_4
                    || user == null || !user.isAlive() || user.isRemoved()
                    || power == null || !power.isSummoned();
        }

        private void stop() {
            TuskStopExecutionVoicePayload packet = new TuskStopExecutionVoicePayload(playback);
            for (ServerPlayer player : sent.values()) {
                PacketDistributor.sendToPlayer(player, packet);
            }
        }

        private void deliver(ServerPlayer player) {
            if (player.level() != speaker.level()) {
                return;
            }
            // Johnny's own line stays with the rider even when ACT4 leaves tracking range.
            // Everybody else hears it at the fight, following the original speaker.
            LivingEntity origin = controller != null && controller.getUser() == player ? player : speaker;
            double distanceSquared = player.distanceToSqr(origin);
            if (player.hasData(TuskAddon.TUSK_STATE)) {
                HoleControl holes = player.getData(TuskAddon.TUSK_STATE).holes();
                if (holes.active()) {
                    distanceSquared = Math.min(distanceSquared, holes.eye().distanceToSqr(origin.position()));
                }
            }
            // The client accepts a playback id only once. Keep an inaudible observer eligible
            // for the elapsed cue on approach instead of spending that id outside attenuation.
            boolean inRange = controller == null ? distanceSquared <= DELIVERY_RANGE * DELIVERY_RANGE
                    : distanceSquared < AUDIBLE_RANGE * AUDIBLE_RANGE;
            if (inRange && sent.putIfAbsent(player.getUUID(), player) == null) {
                SoundSource channel = source == speaker.getSoundSource() ? origin.getSoundSource() : source;
                PacketDistributor.sendToPlayer(player, new TuskExecutionVoicePayload(
                        playback, origin.getId(), origin.getUUID(), sound, channel, origin.position(),
                        Math.max(0, age()), duration, volume, pitch));
            }
        }
    }
}
