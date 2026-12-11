package rotp.addons.d4c.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record MummificationStagePayload(int entityId, byte stage) implements CustomPacketPayload {
    public static final Type<MummificationStagePayload> TYPE = new Type<>(D4CPayloads.id("mummification_stage"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MummificationStagePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, MummificationStagePayload::entityId,
                    ByteBufCodecs.BYTE, MummificationStagePayload::stage, MummificationStagePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
