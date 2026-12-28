package rotp.addons.twoh.net;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;
import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

/** Only the requesting viewer receives a trace. Match the entire echoed request before drawing it. */
public final class PositionEchoPayloads {
    public static final int MAX_SAMPLES = 4;
    private static volatile Consumer<Reply> clientSink = ignored -> {};

    private PositionEchoPayloads() {}

    public static void setClientSink(Consumer<Reply> sink) {
        clientSink = Objects.requireNonNull(sink);
    }

    /** No client coordinates or entity IDs. A null nonce can only query the server's armed rewind. */
    public record Request(@Nullable SessionNonce nonce, int requestId, TargetRef target, int recordIndex)
            implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(id("position_echo"));
        public static final StreamCodec<FriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.composite(
                nullable(NONCE), Request::nonce, INT, Request::requestId,
                TARGET_REF, Request::target, INT, Request::recordIndex, Request::new);

        public Request {
            boolean valid = switch (target.kind()) {
                case NONE -> nonce == null && recordIndex == -1;
                case SELF, MARK -> nonce != null;
                case DEAD -> nonce != null && recordIndex == -1;
                default -> false;
            };
            if (!valid || requestId < 0 || recordIndex < -1) {
                throw new IllegalArgumentException("Invalid position echo selection");
            }
        }

        public static Request armed(int requestId) {
            return new Request(null, requestId, TargetRef.NONE, -1);
        }

        public static Request rewind(SessionNonce nonce, int requestId, TargetRef target) {
            if (target.kind() != TargetKind.SELF && target.kind() != TargetKind.MARK) {
                throw new IllegalArgumentException("Rewind requires a living page row");
            }
            return new Request(nonce, requestId, target, -1);
        }

        public static Request restore(SessionNonce nonce, int requestId, TargetRef target, int recordIndex) {
            // An erasure and a FORM vessel identify the restore by the issued target itself.
            if (target.kind() != TargetKind.DEAD && target.kind() != TargetKind.MARK && recordIndex < 0) {
                throw new IllegalArgumentException("Restore Truth requires an issued state row");
            }
            return new Request(nonce, requestId, target, recordIndex);
        }

        @Override public Type<Request> type() { return TYPE; }
    }

    public record Sample(int age, Vec3 position, float yaw, float pitch, float bodyYaw, float headYaw,
                         Pose pose, float scale) {
        private static final StreamCodec<FriendlyByteBuf, Pose> POSE = enumCodec(Pose.class);
        private static final StreamCodec<FriendlyByteBuf, Sample> CODEC = StreamCodec.of((buf, sample) -> {
            buf.writeVarInt(sample.age());
            VECTOR.encode(buf, sample.position());
            buf.writeFloat(sample.yaw()).writeFloat(sample.pitch()).writeFloat(sample.bodyYaw()).writeFloat(sample.headYaw());
            POSE.encode(buf, sample.pose());
            buf.writeFloat(sample.scale());
        }, buf -> new Sample(buf.readVarInt(), VECTOR.decode(buf), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), POSE.decode(buf), buf.readFloat()));
    }

    /** Oldest sample first. A detached return point has no living model (-1, null) and no samples. */
    public record Trace(ResourceLocation dimension, int entityId, @Nullable UUID entityUuid, Vec3 landing,
                        List<Sample> samples) {
        private static final StreamCodec<FriendlyByteBuf, UUID> ENTITY_UUID =
                StreamCodec.of((buf, value) -> buf.writeUUID(value), buf -> buf.readUUID());
        private static final StreamCodec<FriendlyByteBuf, Trace> CODEC = StreamCodec.composite(
                ID, Trace::dimension, INT, Trace::entityId, nullable(ENTITY_UUID), Trace::entityUuid,
                VECTOR, Trace::landing, list(Sample.CODEC, MAX_SAMPLES), Trace::samples, Trace::new);

        public Trace {
            samples = List.copyOf(samples);
            if (samples.size() > MAX_SAMPLES) throw new IllegalArgumentException("Too many position echoes");
        }
    }

    /** A null trace clears the previous preview without disclosing the reason for a refusal. */
    public record Reply(Request request, @Nullable Trace trace) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(id("position_echo_result"));
        public static final StreamCodec<FriendlyByteBuf, Reply> STREAM_CODEC = StreamCodec.composite(
                Request.STREAM_CODEC, Reply::request, nullable(Trace.CODEC), Reply::trace, Reply::new);

        public void receive() {
            clientSink.accept(this);
        }

        @Override public Type<Reply> type() { return TYPE; }
    }
}
