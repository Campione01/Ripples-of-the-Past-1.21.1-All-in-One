package rotp.addons.d4c.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public enum CorpseLightUsePayload implements CustomPacketPayload {
    INSTANCE;

    public static final Type<CorpseLightUsePayload> TYPE = new Type<>(D4CPayloads.id("corpse_light_use"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CorpseLightUsePayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<CorpseLightUsePayload> type() {
        return TYPE;
    }
}
