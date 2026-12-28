package rotp.addons.d4c.network;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record AllowCompanionVesselPayload(UUID petId, boolean allowed) implements CustomPacketPayload {
    public static final Type<AllowCompanionVesselPayload> TYPE =
            new Type<>(D4CPayloads.id("allow_companion_vessel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AllowCompanionVesselPayload> STREAM_CODEC =
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, AllowCompanionVesselPayload::petId,
                    ByteBufCodecs.BOOL, AllowCompanionVesselPayload::allowed, AllowCompanionVesselPayload::new);

    @Override
    public Type<AllowCompanionVesselPayload> type() {
        return TYPE;
    }
}
