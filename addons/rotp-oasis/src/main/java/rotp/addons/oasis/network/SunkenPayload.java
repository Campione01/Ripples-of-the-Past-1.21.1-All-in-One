package rotp.addons.oasis.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.ground.Sunken;

/**
 * To a player: how the ground gives way under him from now on. He moves himself, so his client has to know.
 *
 * @param way the ordinal of {@link Sunken.Way}, or {@link #NOT_AT_ALL}
 * @param down whether the ground still takes him down, for {@link Sunken.Way#WAIST}
 * @param depth the ordinal of {@link Sunken.Depth}, for {@link Sunken.Way#WAIST}
 */
public record SunkenPayload(byte way, boolean down, byte depth) implements CustomPacketPayload {
    public static final byte NOT_AT_ALL = -1;
    public static final SunkenPayload OUT = new SunkenPayload(NOT_AT_ALL, false, (byte) 0);
    public static final Type<SunkenPayload> TYPE = new Type<>(OasisAddon.id("sunken"));
    public static final StreamCodec<ByteBuf, SunkenPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, SunkenPayload::way, ByteBufCodecs.BOOL, SunkenPayload::down, ByteBufCodecs.BYTE, SunkenPayload::depth,
            SunkenPayload::new);

    public SunkenPayload(Sunken.Way way, boolean down, Sunken.Depth depth) {
        this((byte) way.ordinal(), down, (byte) depth.ordinal());
    }

    @Override
    public Type<SunkenPayload> type() {
        return TYPE;
    }
}
