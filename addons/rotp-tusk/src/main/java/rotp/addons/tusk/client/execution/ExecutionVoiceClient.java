package rotp.addons.tusk.client.execution;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskExecutionVoicePayload;

/**
 * 0.8.0 ExecutionVoiceClient: the execution's lines, each played once per playback id, from where the server says
 * it already is (a late joiner hears the rest, not the start), following its speaker, mono so it is heard from the
 * speaker's place, and cut off when the server stops it. The voices come only by this payload, never as a level
 * sound, so a hole pilot's sound relay (HoleSounds) cannot play one a second time.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class ExecutionVoiceClient {
    private static final long STOPPED_MEMORY_TICKS = 600L;
    private static final Map<UUID, Long> SEEN = new HashMap<>();
    private static final Map<UUID, Voice> PLAYING = new HashMap<>();
    @Nullable private static ClientLevel level;

    private ExecutionVoiceClient() {}

    public static void receive(TuskExecutionVoicePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        reset(mc);
        if (level == null || payload.elapsed() < 0 || payload.elapsed() >= payload.duration()
                || !Float.isFinite(payload.pitch()) || payload.pitch() <= 0.0F || SEEN.containsKey(payload.playback())) {
            return;
        }
        SEEN.put(payload.playback(), level.getGameTime() + payload.duration() - payload.elapsed());
        Voice voice = new Voice(payload, level);
        PLAYING.put(payload.playback(), voice);
        mc.getSoundManager().play(voice);
    }

    public static void stop(UUID playback) {
        Minecraft mc = Minecraft.getInstance();
        reset(mc);
        Voice voice = PLAYING.remove(playback);
        if (voice != null) {
            voice.cancel();
        }
        if (level != null) {
            SEEN.putIfAbsent(playback, level.getGameTime() + STOPPED_MEMORY_TICKS);
        }
    }

    private static void reset(Minecraft mc) {
        if (level != mc.level) {
            for (Voice voice : PLAYING.values()) {
                voice.cancel();
            }
            PLAYING.clear();
            SEEN.clear();
            level = mc.level;
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset(Minecraft.getInstance());
        if (level != null) {
            long now = level.getGameTime();
            SEEN.values().removeIf(until -> until <= now);
            PLAYING.values().removeIf(AbstractTickableSoundInstance::isStopped);
        }
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        private final TuskExecutionVoicePayload packet;
        private final ClientLevel world;
        private final long received;
        private Vec3 position;
        private volatile boolean cancelled;

        Voice(TuskExecutionVoicePayload packet, ClientLevel world) {
            super(SoundEvent.createVariableRangeEvent(packet.sound()), packet.source(), RandomSource.create());
            this.packet = packet;
            this.world = world;
            this.received = world.getGameTime();
            this.position = packet.position();
            this.pitch = packet.pitch();
            this.volume = packet.volume();
            this.attenuation = SoundInstance.Attenuation.LINEAR;
            follow();
        }

        private double elapsed() {
            return packet.elapsed() + Math.max(0L, world.getGameTime() - received);
        }

        private void follow() {
            Entity entity = world.getEntity(packet.entityId());
            if (entity != null && entity.getUUID().equals(packet.speaker())) {
                position = entity.position();
            }
            x = position.x;
            y = position.y;
            z = position.z;
        }

        void cancel() {
            cancelled = true;
            stop();
            Minecraft.getInstance().getSoundManager().stop(this);
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
            return buffers.getStream(sound.getPath(), false).thenApply(stream -> new Mono(
                    new Offset(stream, elapsed() / 20.0 * packet.pitch()), () -> cancelled || isStopped()));
        }

        @Override
        public void tick() {
            if (world == Minecraft.getInstance().level && elapsed() < packet.duration()) {
                follow();
            } else {
                stop();
            }
        }
    }

    /** 0.8.0 OffsetAudioStream: starts a decoded stream this many seconds in. */
    private static final class Offset implements AudioStream {
        private final AudioStream source;
        private long skip;
        @Nullable private ByteBuffer pending;

        Offset(AudioStream source, double seconds) {
            this.source = source;
            AudioFormat format = source.getFormat();
            skip = Math.max(0L, (long) Math.floor(seconds * format.getSampleRate())) * format.getFrameSize();
        }

        @Override
        public AudioFormat getFormat() {
            return source.getFormat();
        }

        @Override
        public ByteBuffer read(int size) throws IOException {
            while (skip > 0L) {
                ByteBuffer buffer = source.read((int) Math.min(32768L, skip));
                int read = buffer.remaining();
                if (read == 0) {
                    skip = 0L;
                    return buffer;
                }
                if (read > skip) {
                    buffer.position(buffer.position() + (int) skip);
                    pending = buffer.slice().order(buffer.order());
                    skip = 0L;
                } else {
                    skip -= read;
                }
            }
            if (pending != null) {
                ByteBuffer buffer = pending;
                pending = null;
                return buffer;
            }
            return source.read(size);
        }

        @Override
        public void close() throws IOException {
            source.close();
        }
    }

    /** 0.8.0 MonoVoiceStream: a stereo line folded to mono (OpenAL places only mono sources), stopping on cancel. */
    private static final class Mono implements AudioStream {
        private final AudioStream source;
        private final AudioFormat format;
        private final int channels;
        private final BooleanSupplier cancelled;

        Mono(AudioStream source, BooleanSupplier cancelled) {
            this.source = source;
            this.cancelled = cancelled;
            AudioFormat f = source.getFormat();
            if (f.getSampleSizeInBits() != 16) {
                throw new IllegalArgumentException("Expected decoded 16-bit speech");
            }
            channels = f.getChannels();
            format = new AudioFormat(f.getSampleRate(), 16, 1, true, f.isBigEndian());
        }

        @Override
        public AudioFormat getFormat() {
            return format;
        }

        @Override
        public ByteBuffer read(int size) throws IOException {
            if (cancelled.getAsBoolean()) {
                return ByteBuffer.allocateDirect(0);
            }
            ByteBuffer in = source.read(Math.max(2, size) * channels)
                    .order(format.isBigEndian() ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
            if (cancelled.getAsBoolean()) {
                return ByteBuffer.allocateDirect(0);
            }
            if (channels == 1) {
                return in;
            }
            int frames = in.remaining() / (2 * channels);
            ByteBuffer out = ByteBuffer.allocateDirect(frames * 2).order(in.order());
            for (int frame = 0; frame < frames; frame++) {
                int sum = 0;
                for (int c = 0; c < channels; c++) {
                    sum += in.getShort();
                }
                out.putShort((short) (sum / channels));
            }
            return out.flip();
        }

        @Override
        public void close() throws IOException {
            source.close();
        }
    }
}
