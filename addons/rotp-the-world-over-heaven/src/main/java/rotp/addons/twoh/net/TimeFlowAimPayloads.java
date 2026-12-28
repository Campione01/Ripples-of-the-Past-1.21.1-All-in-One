package rotp.addons.twoh.net;

import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;

/** The client asks where its area would land, or has it written there. It cannot name a position, dimension, price or range. */
public final class TimeFlowAimPayloads {
    private static volatile Consumer<Reply> receiver = reply -> {};

    private TimeFlowAimPayloads() {}

    public static void setClientSink(Consumer<Reply> sink) {
        receiver = sink;
    }

    public static void accept(Reply reply) {
        receiver.accept(reply);
    }

    public record Request(@Nullable SessionNonce nonce, int requestId, boolean write) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(TheWorldOverHeavenAddon.id("time_flow_aim"));
        public static final StreamCodec<FriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeNullable(value.nonce, (out, nonce) -> out.writeUUID(nonce.value()));
                    buf.writeVarInt(value.requestId);
                    buf.writeBoolean(value.write);
                }, buf -> new Request(buf.readNullable(in -> SessionNonce.from(in.readUUID())),
                        buf.readVarInt(), buf.readBoolean()));

        @Override public Type<Request> type() { return TYPE; }
    }

    public record Reply(Request request, Code code, ResourceLocation dimension, @Nullable BlockPos hit,
            int radiusChunks, float multiplier, long souls) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(TheWorldOverHeavenAddon.id("time_flow_landing"));
        public static final StreamCodec<FriendlyByteBuf, Reply> STREAM_CODEC = StreamCodec.of(
                (buf, value) -> {
                    Request.STREAM_CODEC.encode(buf, value.request);
                    buf.writeEnum(value.code);
                    buf.writeResourceLocation(value.dimension);
                    buf.writeNullable(value.hit, (out, pos) -> out.writeBlockPos(pos));
                    buf.writeVarInt(value.radiusChunks);
                    buf.writeFloat(value.multiplier);
                    buf.writeVarLong(value.souls);
                }, buf -> new Reply(Request.STREAM_CODEC.decode(buf), buf.readEnum(Code.class),
                        buf.readResourceLocation(), buf.readNullable(in -> in.readBlockPos()),
                        buf.readVarInt(), buf.readFloat(), buf.readVarLong()));

        @Override public Type<Reply> type() { return TYPE; }
    }
}
