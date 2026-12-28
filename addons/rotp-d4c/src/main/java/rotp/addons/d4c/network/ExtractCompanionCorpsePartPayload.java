package rotp.addons.d4c.network;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ExtractCompanionCorpsePartPayload(UUID petId, ResourceLocation partId) implements CustomPacketPayload {
    public static final Type<ExtractCompanionCorpsePartPayload> TYPE =
            new Type<>(D4CPayloads.id("extract_companion_corpse_part"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExtractCompanionCorpsePartPayload> STREAM_CODEC =
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, ExtractCompanionCorpsePartPayload::petId,
                    ResourceLocation.STREAM_CODEC, ExtractCompanionCorpsePartPayload::partId,
                    ExtractCompanionCorpsePartPayload::new);

    @Override
    public Type<ExtractCompanionCorpsePartPayload> type() {
        return TYPE;
    }
}
