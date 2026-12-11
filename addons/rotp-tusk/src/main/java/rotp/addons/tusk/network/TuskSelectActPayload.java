package rotp.addons.tusk.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;

public record TuskSelectActPayload(int act) implements CustomPacketPayload {
    public static final Type<TuskSelectActPayload> TYPE = new Type<>(TuskAddon.id("tusk_select_act"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskSelectActPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(TuskSelectActPayload::new, TuskSelectActPayload::act).cast();

    public static void handle(TuskSelectActPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            TuskAddon.state(player).requestAct(payload.act());
        }
    }

    @Override
    public Type<TuskSelectActPayload> type() {
        return TYPE;
    }
}
