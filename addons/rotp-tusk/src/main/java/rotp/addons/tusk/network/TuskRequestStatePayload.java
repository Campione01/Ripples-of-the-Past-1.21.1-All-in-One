package rotp.addons.tusk.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskStateSync;

public record TuskRequestStatePayload() implements CustomPacketPayload {
    public static final TuskRequestStatePayload INSTANCE = new TuskRequestStatePayload();
    public static final Type<TuskRequestStatePayload> TYPE = new Type<>(TuskAddon.id("tusk_request_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskRequestStatePayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    public static void handle(TuskRequestStatePayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            TuskStateSync.request(player);
        }
    }

    @Override
    public Type<TuskRequestStatePayload> type() {
        return TYPE;
    }
}
