package rotp.addons.madeinheaven.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.client.FlightChunkSkipClient;
import rotp.addons.madeinheaven.flight.FlightChunkSkip;

/** Optional play protocol for one owner's client preference, flight samples and landing receipt. */
public final class FlightChunkSkipPayloads {
    private FlightChunkSkipPayloads() {}

    public static void register(PayloadRegistrar registrar) {
        var flight = registrar.versioned("flight-1").optional();
        flight.playToServer(Preference.TYPE, Preference.CODEC, Preference::handle);
        flight.playToServer(AcceptOffer.TYPE, AcceptOffer.CODEC, AcceptOffer::handle);
        flight.playToServer(Sample.TYPE, Sample.CODEC, Sample::handle);
        flight.playToServer(Ready.TYPE, Ready.CODEC, Ready::handle);
        flight.playToClient(Notice.TYPE, Notice.CODEC, Notice::handle);
    }

    public static boolean available(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(Notice.TYPE);
    }

    public static void sendPreference(boolean enabled) {
        sendToServer(new Preference(enabled));
    }

    public static void acceptOffer(long session, Vec3 position) {
        sendToServer(new AcceptOffer(session, position));
    }

    public static void sendSample(long session, long sequence, Vec3 position, float yaw, float pitch, boolean land) {
        sendToServer(new Sample(session, sequence, position, yaw, pitch, land));
    }

    public static void sendReady(long session, int teleportId) {
        sendToServer(new Ready(session, teleportId));
    }

    private static void sendToServer(CustomPacketPayload payload) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null && connection.hasChannel(payload.type())) {
            PacketDistributor.sendToServer(payload);
        }
    }

    public static void offer(ServerPlayer player, long session) {
        send(player, Notice.phase(Kind.OFFER, session));
    }

    public static void begin(ServerPlayer player, long session, Vec3 position, float yaw, float pitch) {
        send(player, new Notice(Kind.BEGIN, session, position, yaw, pitch, 0, ChunkPos.ZERO, List.of()));
    }

    public static void approach(ServerPlayer player, long session) {
        send(player, Notice.phase(Kind.APPROACH, session));
    }

    public static void commit(ServerPlayer player, long session, int teleportId, ChunkPos center, List<ChunkPos> required) {
        send(player, new Notice(Kind.COMMIT, session, Vec3.ZERO, 0.0F, 0.0F, teleportId, center, required));
    }

    public static void finish(ServerPlayer player, long session) {
        send(player, Notice.phase(Kind.FINISH, session));
    }

    private static void send(ServerPlayer player, Notice notice) {
        if (available(player)) {
            PacketDistributor.sendToPlayer(player, notice);
        }
    }

    private record Preference(boolean enabled) implements CustomPacketPayload {
        private static final Type<Preference> TYPE = typeOf("flight_preference");
        private static final StreamCodec<RegistryFriendlyByteBuf, Preference> CODEC = StreamCodec.of(
                (buf, message) -> buf.writeBoolean(message.enabled), buf -> new Preference(buf.readBoolean()));

        private static void handle(Preference message, IPayloadContext context) {
            FlightChunkSkip.INSTANCE.preference((ServerPlayer) context.player(), message.enabled);
        }

        @Override public Type<Preference> type() { return TYPE; }
    }

    private record AcceptOffer(long session, Vec3 position) implements CustomPacketPayload {
        private static final Type<AcceptOffer> TYPE = typeOf("flight_accept_offer");
        private static final StreamCodec<RegistryFriendlyByteBuf, AcceptOffer> CODEC = StreamCodec.of(
                (buf, message) -> {
                    buf.writeVarLong(message.session);
                    writePosition(buf, message.position);
                }, buf -> new AcceptOffer(buf.readVarLong(), readPosition(buf)));

        private static void handle(AcceptOffer message, IPayloadContext context) {
            FlightChunkSkip.INSTANCE.acceptOffer((ServerPlayer) context.player(), message.session, message.position);
        }

        @Override public Type<AcceptOffer> type() { return TYPE; }
    }

    private record Sample(long session, long sequence, Vec3 position, float yaw, float pitch, boolean land)
            implements CustomPacketPayload {
        private static final Type<Sample> TYPE = typeOf("flight_sample");
        private static final StreamCodec<RegistryFriendlyByteBuf, Sample> CODEC = StreamCodec.of(
                (buf, message) -> {
                    buf.writeVarLong(message.session);
                    buf.writeVarLong(message.sequence);
                    writePosition(buf, message.position);
                    buf.writeFloat(message.yaw);
                    buf.writeFloat(message.pitch);
                    buf.writeBoolean(message.land);
                }, buf -> new Sample(buf.readVarLong(), buf.readVarLong(), readPosition(buf), buf.readFloat(),
                        buf.readFloat(), buf.readBoolean()));

        private static void handle(Sample message, IPayloadContext context) {
            FlightChunkSkip.INSTANCE.sample((ServerPlayer) context.player(), message.session, message.sequence,
                    message.position, message.yaw, message.pitch, message.land);
        }

        @Override public Type<Sample> type() { return TYPE; }
    }

    private record Ready(long session, int teleportId) implements CustomPacketPayload {
        private static final Type<Ready> TYPE = typeOf("flight_ready");
        private static final StreamCodec<RegistryFriendlyByteBuf, Ready> CODEC = StreamCodec.of(
                (buf, message) -> {
                    buf.writeVarLong(message.session);
                    buf.writeVarInt(message.teleportId);
                }, buf -> new Ready(buf.readVarLong(), buf.readVarInt()));

        private static void handle(Ready message, IPayloadContext context) {
            FlightChunkSkip.INSTANCE.clientReady((ServerPlayer) context.player(), message.session, message.teleportId);
        }

        @Override public Type<Ready> type() { return TYPE; }
    }

    public enum Kind { OFFER, BEGIN, APPROACH, COMMIT, FINISH }

    public record Notice(Kind kind, long session, Vec3 position, float yaw, float pitch,
            int teleportId, ChunkPos center, List<ChunkPos> required) implements CustomPacketPayload {
        public static final Type<Notice> TYPE = typeOf("flight_notice");
        private static final StreamCodec<RegistryFriendlyByteBuf, Notice> CODEC = StreamCodec.of(Notice::write, Notice::read);

        static Notice phase(Kind kind, long session) {
            return new Notice(kind, session, Vec3.ZERO, 0.0F, 0.0F, 0, ChunkPos.ZERO, List.of());
        }

        private static void write(RegistryFriendlyByteBuf buf, Notice notice) {
            buf.writeEnum(notice.kind);
            buf.writeVarLong(notice.session);
            if (notice.kind == Kind.BEGIN) {
                writePosition(buf, notice.position);
                buf.writeFloat(notice.yaw);
                buf.writeFloat(notice.pitch);
            } else if (notice.kind == Kind.COMMIT) {
                buf.writeVarInt(notice.teleportId);
                buf.writeLong(notice.center.toLong());
                buf.writeVarInt(notice.required.size());
                notice.required.forEach(chunk -> buf.writeLong(chunk.toLong()));
            }
        }

        private static Notice read(RegistryFriendlyByteBuf buf) {
            Kind kind = buf.readEnum(Kind.class);
            long session = buf.readVarLong();
            if (kind == Kind.BEGIN) {
                return new Notice(kind, session, readPosition(buf), buf.readFloat(), buf.readFloat(), 0, ChunkPos.ZERO, List.of());
            }
            if (kind == Kind.COMMIT) {
                int id = buf.readVarInt();
                ChunkPos center = new ChunkPos(buf.readLong());
                int count = buf.readVarInt();
                if (count <= 0 || count > 9) {
                    throw new IllegalArgumentException("Invalid flight landing chunk count: " + count);
                }
                List<ChunkPos> chunks = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    chunks.add(new ChunkPos(buf.readLong()));
                }
                return new Notice(kind, session, Vec3.ZERO, 0.0F, 0.0F, id, center, List.copyOf(chunks));
            }
            return phase(kind, session);
        }

        private static void handle(Notice notice, IPayloadContext context) {
            switch (notice.kind) {
                case OFFER -> FlightChunkSkipClient.offer(notice.session);
                case BEGIN -> FlightChunkSkipClient.begin(notice.session, notice.position, notice.yaw, notice.pitch);
                case APPROACH -> FlightChunkSkipClient.approach(notice.session);
                case COMMIT -> FlightChunkSkipClient.commit(notice.session, notice.teleportId, notice.center, notice.required);
                case FINISH -> FlightChunkSkipClient.finish(notice.session);
            }
        }

        @Override public Type<Notice> type() { return TYPE; }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String name) {
        return new CustomPacketPayload.Type<>(MadeInHeavenAddon.id(name));
    }

    private static void writePosition(RegistryFriendlyByteBuf buf, Vec3 position) {
        buf.writeDouble(position.x);
        buf.writeDouble(position.y);
        buf.writeDouble(position.z);
    }

    private static Vec3 readPosition(RegistryFriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
}
