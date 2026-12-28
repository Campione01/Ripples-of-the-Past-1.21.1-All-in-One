package rotp.addons.tomboftheboom;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record DisguiseNamePayload(String nickname) implements CustomPacketPayload {
    private static final Type<DisguiseNamePayload> TYPE = new Type<>(TombOfTheBoomAddon.id("disguise_nickname"));
    private static final StreamCodec<RegistryFriendlyByteBuf, DisguiseNamePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.stringUtf8(16), DisguiseNamePayload::nickname, DisguiseNamePayload::new);

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) payload.apply(player);
                }));
    }

    public void apply(ServerPlayer sender) {
        Disguise.selectName(sender, nickname.trim());
    }

    @Override public Type<DisguiseNamePayload> type() { return TYPE; }
}
