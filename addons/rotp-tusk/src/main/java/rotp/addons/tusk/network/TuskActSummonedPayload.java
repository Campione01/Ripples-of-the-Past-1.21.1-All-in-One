package rotp.addons.tusk.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientHooks;

public record TuskActSummonedPayload(int entityId, int act) implements CustomPacketPayload {
    public static final Type<TuskActSummonedPayload> TYPE = new Type<>(TuskAddon.id("tusk_act_summoned"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuskActSummonedPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, TuskActSummonedPayload::entityId,
                    ByteBufCodecs.VAR_INT, TuskActSummonedPayload::act, TuskActSummonedPayload::new);

    public static void handle(TuskActSummonedPayload payload, IPayloadContext context) {
        TuskClientHooks.actSummoned(payload.entityId(), payload.act());
    }

    @Override
    public Type<TuskActSummonedPayload> type() {
        return TYPE;
    }
}
