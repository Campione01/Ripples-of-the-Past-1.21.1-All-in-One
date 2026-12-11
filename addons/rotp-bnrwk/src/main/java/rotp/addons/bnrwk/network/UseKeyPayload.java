package rotp.addons.bnrwk.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.bnrwk.BnrwkAddon;

/** 1.16 UseKeyPacket: the use key's edges, nothing else; the server takes the sender from the connection. */
public record UseKeyPayload(boolean down) implements CustomPacketPayload {
    public static final Type<UseKeyPayload> TYPE = new Type<>(BnrwkAddon.id("use_key"));
    public static final StreamCodec<ByteBuf, UseKeyPayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(UseKeyPayload::new, UseKeyPayload::down);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(UseKeyPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer sender) {
            UseKeyTracker.set(sender.getUUID(), payload.down());
        }
    }
}
