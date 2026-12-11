package rotp.addons.killerqueen.network;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Killer Queen moving between bodies (DESIGN 4.2, 3.10, 3.18); {@code skinId} is the user's Killer Queen skin for the
 * tiny one of a return ("" for the default).
 */
public record BtdFlightPayload(int kind, int fromId, int toId, int ticks, String skinId)
        implements CustomPacketPayload {
    /** The Stand ({@code fromId}) shrinks into the host ({@code toId}), 30 ticks. */
    public static final int LODGE = 0;
    /** Method 2's quick enter, 8 ticks. */
    public static final int PRESS_ENTER = 1;
    /** From the host or a target ({@code fromId}) back to the user ({@code toId}), 15 ticks. */
    public static final int RETURN = 2;
    /** The guard ({@code toId}) steps out of the host ({@code fromId}), 6 ticks. */
    public static final int GUARD_OUT = 3;
    /** The guard ({@code fromId}) goes back into the host ({@code toId}), 6 ticks. */
    public static final int GUARD_IN = 4;

    public BtdFlightPayload(int kind, int fromId, int toId, int ticks) {
        this(kind, fromId, toId, ticks, "");
    }

    public static final Type<BtdFlightPayload> TYPE = new Type<>(KillerQueenAddon.id("btd_flight"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BtdFlightPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, BtdFlightPayload::kind,
                    ByteBufCodecs.VAR_INT, BtdFlightPayload::fromId,
                    ByteBufCodecs.VAR_INT, BtdFlightPayload::toId,
                    ByteBufCodecs.VAR_INT, BtdFlightPayload::ticks,
                    ByteBufCodecs.STRING_UTF8, BtdFlightPayload::skinId,
                    BtdFlightPayload::new);

    public static void handle(BtdFlightPayload payload, IPayloadContext context) {
        BitesTheDustClientSink.get().flight(payload.kind(), payload.fromId(), payload.toId(), payload.ticks(),
                payload.skinId());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
