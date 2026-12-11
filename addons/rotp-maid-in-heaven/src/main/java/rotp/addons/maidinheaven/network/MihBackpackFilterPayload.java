package rotp.addons.maidinheaven.network;

import java.util.List;

import rotp.addons.maidinheaven.MaidInHeavenAddon;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client to server: the owner's search on her disc page, as the ids of the Stands whose names match it (the names are
 * the client's language); {@code active} false shows every disc again.
 */
public record MihBackpackFilterPayload(int containerId, boolean active, List<ResourceLocation> standIds)
        implements CustomPacketPayload {
    /** More than every Stand of the full pack; a longer search is cut by the client. */
    public static final int MAX_IDS = 1024;
    public static final Type<MihBackpackFilterPayload> TYPE = new Type<>(MaidInHeavenAddon.id("backpack_filter"));
    public static final StreamCodec<ByteBuf, MihBackpackFilterPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MihBackpackFilterPayload::containerId,
            ByteBufCodecs.BOOL, MihBackpackFilterPayload::active,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_IDS)), MihBackpackFilterPayload::standIds,
            MihBackpackFilterPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
