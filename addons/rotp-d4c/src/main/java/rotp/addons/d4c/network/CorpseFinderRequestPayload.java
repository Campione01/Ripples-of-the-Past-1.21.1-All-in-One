package rotp.addons.d4c.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public enum CorpseFinderRequestPayload implements CustomPacketPayload {
    INSTANCE;

    public static final Type<CorpseFinderRequestPayload> TYPE = new Type<>(D4CPayloads.id("corpse_finder_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CorpseFinderRequestPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<CorpseFinderRequestPayload> type() {
        return TYPE;
    }
}
