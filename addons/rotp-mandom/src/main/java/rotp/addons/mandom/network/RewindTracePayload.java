package rotp.addons.mandom.network;

import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.client.rewind.MandomRewindClient;
import rotp.addons.mandom.presentation.RewindPath;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The path a rewind took its user back along, for the presentation of the user and of everyone tracking him: the
 * landing, and {@link #points()} points from the origin to the landing relative to it, with body yaw (see
 * {@link RewindPath#resample}). {@code spanTicks} is how much of his history the rewind took back.
 */
@EventBusSubscriber(modid = MandomAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public record RewindTracePayload(
        int entityId,
        int route,
        int spanTicks,
        double landingX,
        double landingY,
        double landingZ,
        float[] path) implements CustomPacketPayload {
    public static final int MAX_POINTS = 16;

    public static final Type<RewindTracePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MandomAddon.MOD_ID, "rewind_trace"));
    public static final StreamCodec<FriendlyByteBuf, RewindTracePayload> STREAM_CODEC =
            StreamCodec.of(RewindTracePayload::write, RewindTracePayload::read);

    public RewindTracePayload {
        if (path == null || path.length % RewindPath.FLOATS_PER_POINT != 0) {
            throw new IllegalArgumentException("Rewind trace path is not whole points");
        }
        int points = path.length / RewindPath.FLOATS_PER_POINT;
        if (points < 2 || points > MAX_POINTS) {
            throw new IllegalArgumentException("Rewind trace has " + points + " points");
        }
        if (spanTicks < 0 || !Double.isFinite(landingX) || !Double.isFinite(landingY)
                || !Double.isFinite(landingZ)) {
            throw new IllegalArgumentException("Rewind trace landing or span is invalid");
        }
        for (float value : path) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException("Rewind trace path is not finite");
            }
        }
    }

    public int points() {
        return path.length / RewindPath.FLOATS_PER_POINT;
    }

    private static void write(FriendlyByteBuf buffer, RewindTracePayload payload) {
        buffer.writeVarInt(payload.entityId);
        buffer.writeVarInt(payload.route);
        buffer.writeVarInt(payload.spanTicks);
        buffer.writeDouble(payload.landingX);
        buffer.writeDouble(payload.landingY);
        buffer.writeDouble(payload.landingZ);
        buffer.writeVarInt(payload.points());
        for (float value : payload.path) {
            buffer.writeFloat(value);
        }
    }

    private static RewindTracePayload read(FriendlyByteBuf buffer) {
        int entityId = buffer.readVarInt();
        int route = buffer.readVarInt();
        int spanTicks = buffer.readVarInt();
        double landingX = buffer.readDouble();
        double landingY = buffer.readDouble();
        double landingZ = buffer.readDouble();
        int points = buffer.readVarInt();
        if (points < 2 || points > MAX_POINTS) {
            throw new IllegalArgumentException("Rewind trace has " + points + " points");
        }
        float[] path = new float[points * RewindPath.FLOATS_PER_POINT];
        for (int i = 0; i < path.length; i++) {
            path[i] = buffer.readFloat();
        }
        return new RewindTracePayload(entityId, route, spanTicks, landingX, landingY, landingZ, path);
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, RewindTracePayload::handle);
    }

    private static void handle(RewindTracePayload payload, IPayloadContext context) {
        MandomRewindClient.accept(payload);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
