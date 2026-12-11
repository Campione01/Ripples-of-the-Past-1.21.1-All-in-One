package rotp.addons.twoh.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record TwohOvertimePayload(Kind kind, boolean active, int secondsInOvertime, long costPerSecond,
        int doublingPeriodSeconds, int secondsToDoubling, boolean realmPrice, long souls, long refund)
        implements CustomPacketPayload {
    public static final Type<TwohOvertimePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overtime"));
    public static final StreamCodec<FriendlyByteBuf, TwohOvertimePayload> STREAM_CODEC =
            StreamCodec.ofMember(TwohOvertimePayload::write, TwohOvertimePayload::read);

    private void write(FriendlyByteBuf buffer) {
        buffer.writeEnum(kind);
        buffer.writeBoolean(active);
        buffer.writeVarInt(secondsInOvertime);
        buffer.writeVarLong(costPerSecond);
        buffer.writeVarInt(doublingPeriodSeconds);
        buffer.writeVarInt(secondsToDoubling);
        buffer.writeBoolean(realmPrice);
        buffer.writeVarLong(souls);
        buffer.writeVarLong(refund);
    }

    private static TwohOvertimePayload read(FriendlyByteBuf buffer) {
        return new TwohOvertimePayload(buffer.readEnum(Kind.class), buffer.readBoolean(), buffer.readVarInt(),
                buffer.readVarLong(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(),
                buffer.readVarLong(), buffer.readVarLong());
    }

    @Override
    public Type<TwohOvertimePayload> type() {
        return TYPE;
    }

    public enum Kind { TIME_STOP, REALM, BLACK_HOLE, FIST_ERASE }
}
