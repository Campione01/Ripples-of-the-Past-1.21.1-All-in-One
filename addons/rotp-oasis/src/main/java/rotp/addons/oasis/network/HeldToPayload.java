package rotp.addons.oasis.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;

/**
 * To a player who is held: where he is taken. He moves himself, so his client takes him there.
 *
 * @param to the place of his feet
 */
public record HeldToPayload(Vec3 to, double blocksPerTick) implements CustomPacketPayload {
    public static final Type<HeldToPayload> TYPE = new Type<>(OasisAddon.id("held_to"));
    private static final StreamCodec<ByteBuf, Vec3> PLACE = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);
    public static final StreamCodec<ByteBuf, HeldToPayload> CODEC = StreamCodec.composite(
            PLACE, HeldToPayload::to, ByteBufCodecs.DOUBLE, HeldToPayload::blocksPerTick, HeldToPayload::new);

    @Override
    public Type<HeldToPayload> type() {
        return TYPE;
    }
}
