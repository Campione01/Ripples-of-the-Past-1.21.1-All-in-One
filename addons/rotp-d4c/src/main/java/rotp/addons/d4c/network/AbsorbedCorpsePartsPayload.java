package rotp.addons.d4c.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record AbsorbedCorpsePartsPayload(int mask) implements CustomPacketPayload {
    public static final Type<AbsorbedCorpsePartsPayload> TYPE =
            new Type<>(D4CPayloads.id("absorbed_corpse_parts"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AbsorbedCorpsePartsPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, AbsorbedCorpsePartsPayload::mask,
                    AbsorbedCorpsePartsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
