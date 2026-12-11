package rotp.addons.kingcrimson.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.client.epitaph.EpitaphClipClient;

public record EpitaphClipPayload(int session, Kind kind, int dueInTicks, int lengthTicks, int peakTick, Reason reason)
        implements CustomPacketPayload {
    public enum Kind { BEGIN, END }
    public enum Reason { NONE, COMPLETE, ERASED, CANCELLED, FAULT, NOTHING }

    public static final Type<EpitaphClipPayload> TYPE = new Type<>(KingCrimsonAddon.id("epitaph_clip"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EpitaphClipPayload> STREAM_CODEC =
            StreamCodec.ofMember(EpitaphClipPayload::encode, EpitaphClipPayload::decode);

    public static EpitaphClipPayload end(int session, Reason reason) {
        return new EpitaphClipPayload(session, Kind.END, 0, 0, 0, reason);
    }

    private void encode(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(session);
        buffer.writeByte(kind.ordinal());
        buffer.writeVarInt(dueInTicks);
        buffer.writeVarInt(lengthTicks);
        buffer.writeVarInt(peakTick);
        buffer.writeByte(reason.ordinal());
    }

    private static EpitaphClipPayload decode(RegistryFriendlyByteBuf buffer) {
        int session = buffer.readVarInt();
        Kind kind = Kind.values()[buffer.readUnsignedByte()];
        int due = buffer.readVarInt();
        int length = buffer.readVarInt();
        int peak = buffer.readVarInt();
        Reason reason = Reason.values()[buffer.readUnsignedByte()];
        return new EpitaphClipPayload(session, kind, due, length, peak, reason);
    }

    public static void handle(EpitaphClipPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> EpitaphClipClient.accept(payload));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
