package rotp.addons.tusk.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientHooks;

public record TuskOpenActScreenPayload() implements CustomPacketPayload {
    public static final TuskOpenActScreenPayload INSTANCE = new TuskOpenActScreenPayload();
    public static final Type<TuskOpenActScreenPayload> TYPE = new Type<>(TuskAddon.id("tusk_open_act_screen"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskOpenActScreenPayload> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    public static void handle(TuskOpenActScreenPayload payload, IPayloadContext context) {
        TuskClientHooks.openActScreen.run();
    }

    @Override
    public Type<TuskOpenActScreenPayload> type() {
        return TYPE;
    }
}
