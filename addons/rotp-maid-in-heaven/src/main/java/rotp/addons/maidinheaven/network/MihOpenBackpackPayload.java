package rotp.addons.maidinheaven.network;

import rotp.addons.maidinheaven.MaidInHeavenAddon;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client to server: the owner pressed the disc backpack button on one of his maid's screens. */
public record MihOpenBackpackPayload(int maidId) implements CustomPacketPayload {
    public static final Type<MihOpenBackpackPayload> TYPE = new Type<>(MaidInHeavenAddon.id("open_backpack"));
    public static final StreamCodec<ByteBuf, MihOpenBackpackPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(MihOpenBackpackPayload::new, MihOpenBackpackPayload::maidId);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
