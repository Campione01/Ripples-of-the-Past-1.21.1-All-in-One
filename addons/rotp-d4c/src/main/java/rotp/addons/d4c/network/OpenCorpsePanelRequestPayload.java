package rotp.addons.d4c.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record OpenCorpsePanelRequestPayload(int targetId) implements CustomPacketPayload {
    public static final Type<OpenCorpsePanelRequestPayload> TYPE =
            new Type<>(D4CPayloads.id("open_corpse_panel_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenCorpsePanelRequestPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, OpenCorpsePanelRequestPayload::targetId,
                    OpenCorpsePanelRequestPayload::new);

    @Override
    public Type<OpenCorpsePanelRequestPayload> type() {
        return TYPE;
    }
}
