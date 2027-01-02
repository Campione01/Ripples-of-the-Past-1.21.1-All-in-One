package rotp.addons.oasis.network;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.oasis.OasisAddon;

/**
 * To a player in soft ground: what of it stays hard ({@link rotp.addons.oasis.ground.HardLand}).
 *
 * @param cells the columns its wearer may not change
 * @param laidBy if there, only the liquefied blocks this player has laid are soft, and no columns are told
 */
public record HardLandPayload(long[] cells, Optional<UUID> laidBy) implements CustomPacketPayload {
    public static final Type<HardLandPayload> TYPE = new Type<>(OasisAddon.id("hard_land"));
    public static final StreamCodec<FriendlyByteBuf, HardLandPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeLongArray(payload.cells);
                buffer.writeOptional(payload.laidBy, UUIDUtil.STREAM_CODEC);
            }, buffer -> new HardLandPayload(buffer.readLongArray(), buffer.readOptional(UUIDUtil.STREAM_CODEC)));

    @Override
    public Type<HardLandPayload> type() {
        return TYPE;
    }
}
