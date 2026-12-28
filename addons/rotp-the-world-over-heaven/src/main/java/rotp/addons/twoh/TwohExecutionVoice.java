package rotp.addons.twoh;

import java.util.Comparator;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.s2c.PlayVoiceLinePacket;

/** Only the opening line spends the cooldown. Its closing line belongs to the speaker's current visit. */
public final class TwohExecutionVoice {
    // The opening clip lasts 1.722 seconds, independent of the corpse hold.
    private static final int CLOSING_DELAY_TICKS = 35;
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, TheWorldOverHeavenAddon.MOD_ID);
    private static final ResourceKey<SoundEvent> ERASE_RELEASE =
            ResourceKey.create(Registries.SOUND_EVENT, TheWorldOverHeavenAddon.id("twoh.voice.erase_release"));
    private static final DeferredHolder<SoundEvent, SoundEvent> DISAPPEAR =
            SOUNDS.register("twoh.voice.execution_disappear", SoundEvent::createVariableRangeEvent);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<Long>> NEXT_VOICE = ATTACHMENTS.register("execution_voice_until",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build());

    private record FinalLine(UUID speaker, ResourceKey<Level> dimension, long at) {}
    private static final Map<MinecraftServer, PriorityQueue<FinalLine>> FINAL_LINES = new WeakHashMap<>();

    private TwohExecutionVoice() {}

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(TwohExecutionVoice::onLogout);
        NeoForge.EVENT_BUS.addListener(TwohExecutionVoice::onDimensionChange);
        NeoForge.EVENT_BUS.addListener(TwohExecutionVoice::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(TwohExecutionVoice::onServerStopping);
        NeoForge.EVENT_BUS.addListener(TwohExecutionVoice::onRespawn);
    }

    static void onExecution(ServerPlayer speaker) {
        var server = speaker.server;
        long now = server.overworld().getGameTime();
        if (now < speaker.getExistingData(NEXT_VOICE).orElse(0L)) return;
        if (!say(speaker, BuiltInRegistries.SOUND_EVENT.getHolder(ERASE_RELEASE).orElseThrow())) return;

        long cooldown = 20L * TwohConfig.value(TwohConfig.EXECUTION_VOICE_COOLDOWN_SECONDS);
        speaker.setData(NEXT_VOICE, now + cooldown);
        // the new opening owns his closing line: an older one (a cooldown under the clip) would cut it off
        discard(server, line -> line.speaker().equals(speaker.getUUID()));
        FINAL_LINES.computeIfAbsent(server, ignored -> new PriorityQueue<>(Comparator.comparingLong(FinalLine::at)))
                .add(new FinalLine(speaker.getUUID(), speaker.level().dimension(), now + CLOSING_DELAY_TICKS));
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            discard(player.server, line -> line.speaker().equals(player.getUUID()));
        }
    }

    private static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            discard(player.server, line -> line.speaker().equals(player.getUUID()) && line.dimension().equals(event.getFrom()));
        }
    }

    /** The body that executed died: the one standing up in its place (same UUID) has nothing to close. */
    static void onRespawn(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getOriginal() instanceof ServerPlayer original) {
            discard(original.server, line -> line.speaker().equals(original.getUUID()));
        }
    }

    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            discard(level.getServer(), line -> line.dimension().equals(level.dimension()));
        }
    }

    static void onServerStopping(ServerStoppingEvent event) {
        FINAL_LINES.remove(event.getServer());
    }

    private static void discard(MinecraftServer server, Predicate<FinalLine> matches) {
        var queue = FINAL_LINES.get(server);
        if (queue == null) return;
        queue.removeIf(matches);
        if (queue.isEmpty()) FINAL_LINES.remove(server);
    }

    static void tick(MinecraftServer server) {
        tick(server, server.overworld().getGameTime());
    }

    static void tick(MinecraftServer server, long now) {
        var queue = FINAL_LINES.get(server);
        if (queue == null) return;
        while (!queue.isEmpty() && queue.peek().at() <= now) {
            var line = queue.remove();
            var speaker = server.getPlayerList().getPlayer(line.speaker());
            if (speaker != null && speaker.level().dimension().equals(line.dimension())) say(speaker, DISAPPEAR);
        }
        if (queue.isEmpty()) FINAL_LINES.remove(server);
    }

    private static boolean say(ServerPlayer speaker, Holder<SoundEvent> sound) {
        if (!speaker.isAlive() || speaker.isRemoved()) return false;
        var packet = new PlayVoiceLinePacket(sound, SoundSource.VOICE, speaker.getId(), 1.0F, 1.0F, true);
        speaker.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get()).setLastSaid(packet);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(speaker, packet);
        return true;
    }
}
