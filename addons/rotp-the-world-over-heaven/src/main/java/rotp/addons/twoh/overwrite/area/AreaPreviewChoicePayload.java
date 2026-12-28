package rotp.addons.twoh.overwrite.area;

import java.util.Objects;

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
 * The writer has chosen a noted place to go back to, on the page or in a quick slot, or has none chosen any more. Sent once
 * for each choice; whether they are shown what it would change is the server's to say, by {@link AreaPreviewPayload}.
 *
 * @param choice a number of the client's own; the answers to this choice carry it
 * @param chosen false when nothing is chosen any more; {@code place} is empty then
 * @param place  what the place is called on the wire; empty for the last one noted down where the writer stands
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public record AreaPreviewChoicePayload(int choice, boolean chosen, String place) implements CustomPacketPayload {
    public static final Type<AreaPreviewChoicePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("area_preview_choice"));
    private static final int MOST_KEY_CHARS = 64;
    private static final StreamCodec<ByteBuf, AreaPreviewChoicePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AreaPreviewChoicePayload::choice, ByteBufCodecs.BOOL, AreaPreviewChoicePayload::chosen,
            ByteBufCodecs.stringUtf8(MOST_KEY_CHARS), AreaPreviewChoicePayload::place, AreaPreviewChoicePayload::new);

    public AreaPreviewChoicePayload {
        Objects.requireNonNull(place);
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) AreaPreviews.choose(player, payload);
        });
    }

    @Override
    public Type<AreaPreviewChoicePayload> type() {
        return TYPE;
    }
}
