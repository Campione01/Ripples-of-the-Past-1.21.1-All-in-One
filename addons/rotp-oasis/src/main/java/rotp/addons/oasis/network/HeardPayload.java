package rotp.addons.oasis.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;

/** To a wearer who listens: something made a noise on the ground there. It does not say what. */
public record HeardPayload(Vec3 at) implements CustomPacketPayload {
    public static final Type<HeardPayload> TYPE = new Type<>(OasisAddon.id("heard"));
    public static final StreamCodec<ByteBuf, HeardPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, payload -> payload.at.x, ByteBufCodecs.DOUBLE, payload -> payload.at.y,
            ByteBufCodecs.DOUBLE, payload -> payload.at.z, (x, y, z) -> new HeardPayload(new Vec3(x, y, z)));

    @Override
    public Type<HeardPayload> type() {
        return TYPE;
    }
}
