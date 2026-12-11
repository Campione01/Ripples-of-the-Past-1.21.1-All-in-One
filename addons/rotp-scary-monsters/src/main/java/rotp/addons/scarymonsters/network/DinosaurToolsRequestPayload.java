package rotp.addons.scarymonsters.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.tool.DinosaurToolManagement;

public record DinosaurToolsRequestPayload() implements CustomPacketPayload {
    public static final DinosaurToolsRequestPayload INSTANCE = new DinosaurToolsRequestPayload();
    public static final Type<DinosaurToolsRequestPayload> TYPE =
            new Type<>(ScaryMonstersAddon.id("dinosaur_tools_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurToolsRequestPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    public static void handle(DinosaurToolsRequestPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) DinosaurToolManagement.request(player);
    }

    @Override
    public Type<DinosaurToolsRequestPayload> type() {
        return TYPE;
    }
}
