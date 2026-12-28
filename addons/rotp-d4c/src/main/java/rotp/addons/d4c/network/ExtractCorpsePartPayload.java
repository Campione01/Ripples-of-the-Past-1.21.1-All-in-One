package rotp.addons.d4c.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ExtractCorpsePartPayload(ResourceLocation partId) implements CustomPacketPayload {
    public static final Type<ExtractCorpsePartPayload> TYPE = new Type<>(D4CPayloads.id("extract_corpse_part"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExtractCorpsePartPayload> STREAM_CODEC =
            StreamCodec.composite(ResourceLocation.STREAM_CODEC, ExtractCorpsePartPayload::partId,
                    ExtractCorpsePartPayload::new);

    @Override
    public Type<ExtractCorpsePartPayload> type() {
        return TYPE;
    }
}
