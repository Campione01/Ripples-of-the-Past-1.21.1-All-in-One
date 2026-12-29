package rotp.addons.milagroman;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** To the host alone: money has just come. Their client shows the notes and plays the sound of the cave, once. */
public record ShowPayload() implements CustomPacketPayload {
    static final ShowPayload INSTANCE = new ShowPayload();
    private static final Type<ShowPayload> TYPE = new Type<>(MilagromanAddon.id("show"));
    private static final StreamCodec<ByteBuf, ShowPayload> CODEC = StreamCodec.unit(INSTANCE);
    private static final String VERSION = "1";

    /** Set by the client's setup; the server never has anything here. */
    public static Runnable onClient = () -> {};

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(VERSION).playToClient(TYPE, CODEC, (payload, context) -> onClient.run());
    }

    @Override
    public Type<ShowPayload> type() {
        return TYPE;
    }
}
