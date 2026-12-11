package rotp.addons.killerqueen.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.btd.BitesTheDustClientSink;

public record BtdCrackSnapshotPayload(int entityId, int elapsed, int duration) implements CustomPacketPayload {
    public static final Type<BtdCrackSnapshotPayload> TYPE = new Type<>(KillerQueenAddon.id("btd_cracks_snapshot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BtdCrackSnapshotPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, BtdCrackSnapshotPayload::entityId,
                    ByteBufCodecs.VAR_INT, BtdCrackSnapshotPayload::elapsed,
                    ByteBufCodecs.VAR_INT, BtdCrackSnapshotPayload::duration,
                    BtdCrackSnapshotPayload::new);

    public static void handle(BtdCrackSnapshotPayload payload, IPayloadContext context) {
        BitesTheDustClientSink.get().resumeCracks(payload.entityId(), payload.elapsed(), payload.duration());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
