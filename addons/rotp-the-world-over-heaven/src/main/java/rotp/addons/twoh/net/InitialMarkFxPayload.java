package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * A visual cue for the creation of a mark. Persistent mark indicators use their own owner-only payload. {@code seed}
 * is the event's own, made by the server: every client that gets the event grows the same cracks from it, and each
 * event grows different ones.
 */
public record InitialMarkFxPayload(int casterEntityId, int targetEntityId, Vec3 hitPosition, long seed)
        implements CustomPacketPayload {
    public static final Type<InitialMarkFxPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("initial_mark_fx"));
    public static final StreamCodec<FriendlyByteBuf, InitialMarkFxPayload> STREAM_CODEC = StreamCodec.composite(
            OverwriteWireCodecs.INT, InitialMarkFxPayload::casterEntityId,
            OverwriteWireCodecs.INT, InitialMarkFxPayload::targetEntityId,
            OverwriteWireCodecs.VECTOR, InitialMarkFxPayload::hitPosition,
            OverwriteWireCodecs.LONG, InitialMarkFxPayload::seed,
            InitialMarkFxPayload::new);

    @Override
    public Type<InitialMarkFxPayload> type() {
        return TYPE;
    }
}
