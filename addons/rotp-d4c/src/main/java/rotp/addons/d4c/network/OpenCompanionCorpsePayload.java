package rotp.addons.d4c.network;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** {@code vesselAllowed} is empty for a companion that Love Train asks no permission for. */
public record OpenCompanionCorpsePayload(int entityId, UUID petId, Component displayName, int mask,
        Optional<Boolean> vesselAllowed, boolean refresh) implements CustomPacketPayload {
    public static final Type<OpenCompanionCorpsePayload> TYPE =
            new Type<>(D4CPayloads.id("open_companion_corpse"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenCompanionCorpsePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, OpenCompanionCorpsePayload::entityId,
                    UUIDUtil.STREAM_CODEC, OpenCompanionCorpsePayload::petId,
                    ComponentSerialization.STREAM_CODEC, OpenCompanionCorpsePayload::displayName,
                    ByteBufCodecs.VAR_INT, OpenCompanionCorpsePayload::mask,
                    ByteBufCodecs.optional(ByteBufCodecs.BOOL), OpenCompanionCorpsePayload::vesselAllowed,
                    ByteBufCodecs.BOOL, OpenCompanionCorpsePayload::refresh, OpenCompanionCorpsePayload::new);

    @Override
    public Type<OpenCompanionCorpsePayload> type() {
        return TYPE;
    }
}
