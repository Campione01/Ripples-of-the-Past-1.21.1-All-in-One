package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;



public record ScarcityPayload(List<Double> blocks, List<Double> items, List<Double> entityTypes, List<Double> enchantments) implements CustomPacketPayload {
    public static final Type<ScarcityPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("scarcity"));

    private static final StreamCodec<FriendlyByteBuf, List<Double>> REGISTRY_VALUES =
            list(NUMBER, MAX_REGISTRY_VALUES);

    public static final StreamCodec<FriendlyByteBuf, ScarcityPayload> STREAM_CODEC = StreamCodec.composite(
            REGISTRY_VALUES, ScarcityPayload::blocks,
            REGISTRY_VALUES, ScarcityPayload::items,
            REGISTRY_VALUES, ScarcityPayload::entityTypes,
            REGISTRY_VALUES, ScarcityPayload::enchantments,
            ScarcityPayload::new);

    public ScarcityPayload {
        blocks = List.copyOf(blocks);
        items = List.copyOf(items);
        entityTypes = List.copyOf(entityTypes);
        enchantments = List.copyOf(enchantments);
    }

    @Override
    public Type<ScarcityPayload> type() {
        return TYPE;
    }
}
