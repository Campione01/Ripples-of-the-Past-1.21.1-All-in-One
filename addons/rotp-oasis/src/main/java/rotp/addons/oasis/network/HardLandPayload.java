package rotp.addons.oasis.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.oasis.OasisAddon;

/** To a player in soft ground: the columns of it that its wearer may not change ({@link rotp.addons.oasis.ground.HardLand}). */
public record HardLandPayload(long[] cells) implements CustomPacketPayload {
    public static final Type<HardLandPayload> TYPE = new Type<>(OasisAddon.id("hard_land"));
    public static final StreamCodec<FriendlyByteBuf, HardLandPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> buffer.writeLongArray(payload.cells), buffer -> new HardLandPayload(buffer.readLongArray()));

    @Override
    public Type<HardLandPayload> type() {
        return TYPE;
    }
}
