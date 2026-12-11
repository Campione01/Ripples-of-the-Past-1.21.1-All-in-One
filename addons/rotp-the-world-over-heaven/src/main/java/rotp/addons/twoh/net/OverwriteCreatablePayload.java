package rotp.addons.twoh.net;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

import static rotp.addons.twoh.net.OverwriteWireCodecs.MAX_REGISTRY_VALUES;
import static rotp.addons.twoh.net.OverwriteWireCodecs.list;

public record OverwriteCreatablePayload(List<Entry> items, int windowMinutes) implements CustomPacketPayload {
    public static final Type<OverwriteCreatablePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_creatable"));

    private static final StreamCodec<FriendlyByteBuf, Entry> ENTRY_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Entry::item,
            ByteBufCodecs.VAR_INT, Entry::createdInWindow,
            Entry::new);

    public static final StreamCodec<FriendlyByteBuf, OverwriteCreatablePayload> STREAM_CODEC = StreamCodec.composite(
            list(ENTRY_CODEC, MAX_REGISTRY_VALUES), OverwriteCreatablePayload::items,
            ByteBufCodecs.VAR_INT, OverwriteCreatablePayload::windowMinutes,
            OverwriteCreatablePayload::new);

    public OverwriteCreatablePayload {
        items = List.copyOf(items);
        if (windowMinutes < 1) {
            throw new IllegalArgumentException("Creation window must be positive");
        }
    }

    public record Entry(int item, int createdInWindow) {
        public Entry {
            if (item < 0 || createdInWindow < 0) {
                throw new IllegalArgumentException("Negative creation picker entry");
            }
        }
    }

    @Override
    public Type<OverwriteCreatablePayload> type() {
        return TYPE;
    }
}
