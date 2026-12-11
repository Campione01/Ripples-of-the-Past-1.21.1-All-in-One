package rotp.addons.d4c.network;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record LoveTrainChargeSnapshotPayload(UUID owner, int elapsedTicks) implements CustomPacketPayload {
    public static final Type<LoveTrainChargeSnapshotPayload> TYPE =
            new Type<>(D4CPayloads.id("love_train_charge_snapshot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LoveTrainChargeSnapshotPayload> STREAM_CODEC =
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, LoveTrainChargeSnapshotPayload::owner,
                    ByteBufCodecs.VAR_INT, LoveTrainChargeSnapshotPayload::elapsedTicks,
                    LoveTrainChargeSnapshotPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
