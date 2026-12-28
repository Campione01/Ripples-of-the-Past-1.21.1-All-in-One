package rotp.addons.d4c.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public enum OpenOwnCorpsePayload implements CustomPacketPayload {
    INSTANCE;

    public static final Type<OpenOwnCorpsePayload> TYPE = new Type<>(D4CPayloads.id("open_own_corpse"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenOwnCorpsePayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<OpenOwnCorpsePayload> type() {
        return TYPE;
    }
}
