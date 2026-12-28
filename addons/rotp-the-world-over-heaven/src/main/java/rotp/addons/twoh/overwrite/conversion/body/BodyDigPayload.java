package rotp.addons.twoh.overwrite.conversion.body;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * The player starts to mine a walking block or stops. Sent once each; what comes of it is the server's to see.
 *
 * @param body    the entity id of the being
 * @param digging false when he has let go or looks elsewhere
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public record BodyDigPayload(int body, boolean digging) implements CustomPacketPayload {
    public static final Type<BodyDigPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("dig_walking_block"));
    private static final StreamCodec<ByteBuf, BodyDigPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BodyDigPayload::body, ByteBufCodecs.BOOL, BodyDigPayload::digging, BodyDigPayload::new);

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) BodyMining.press(player, payload);
        });
    }

    @Override
    public Type<BodyDigPayload> type() {
        return TYPE;
    }
}
