package rotp.addons.tomboftheboom;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record DisguiseSelectionPayload(UUID playerId) implements CustomPacketPayload {
    public static final Type<DisguiseSelectionPayload> TYPE =
            new Type<>(TombOfTheBoomAddon.id("select_disguise"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DisguiseSelectionPayload> STREAM_CODEC =
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, DisguiseSelectionPayload::playerId, DisguiseSelectionPayload::new);

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer player) payload.apply(player);
                }));
    }

    public void apply(ServerPlayer sender) {
        Disguise.select(sender, playerId);
    }

    @Override
    public Type<DisguiseSelectionPayload> type() {
        return TYPE;
    }
}
