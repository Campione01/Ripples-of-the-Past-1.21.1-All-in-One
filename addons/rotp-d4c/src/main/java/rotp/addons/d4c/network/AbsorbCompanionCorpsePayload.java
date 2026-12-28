package rotp.addons.d4c.network;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record AbsorbCompanionCorpsePayload(UUID petId, int slot, ResourceLocation itemId)
        implements CustomPacketPayload {
    public static final Type<AbsorbCompanionCorpsePayload> TYPE =
            new Type<>(D4CPayloads.id("absorb_companion_corpse"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AbsorbCompanionCorpsePayload> STREAM_CODEC =
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, AbsorbCompanionCorpsePayload::petId,
                    ByteBufCodecs.VAR_INT, AbsorbCompanionCorpsePayload::slot,
                    ResourceLocation.STREAM_CODEC, AbsorbCompanionCorpsePayload::itemId,
                    AbsorbCompanionCorpsePayload::new);

    @Override
    public Type<AbsorbCompanionCorpsePayload> type() {
        return TYPE;
    }
}
