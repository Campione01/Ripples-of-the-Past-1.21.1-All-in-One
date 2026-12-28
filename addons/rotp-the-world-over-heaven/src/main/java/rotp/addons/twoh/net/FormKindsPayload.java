package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

import java.util.List;
import java.util.Set;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * Which registered kinds a change of form ends in. The server alone knows, and sends it anew whenever it knows more.
 *
 * @param blocks        blocks that cannot be made: in no list
 * @param items         the same of items
 * @param standProducts the bodies of Stands and what their skills make: in no list of kinds at all
 * @param creatures     the creatures there are to pick
 * @param things        the things there are to pick that are neither block nor item
 */
public record FormKindsPayload(Set<ResourceLocation> blocks, Set<ResourceLocation> items, Set<ResourceLocation> standProducts,
        Set<ResourceLocation> creatures, Set<ResourceLocation> things) implements CustomPacketPayload {
    public static final Type<FormKindsPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("form_kinds"));
    /** Before the server has said anything. */
    public static final FormKindsPayload NONE = new FormKindsPayload(Set.of(), Set.of(), Set.of(), Set.of(), Set.of());

    private static final StreamCodec<FriendlyByteBuf, Set<ResourceLocation>> KINDS =
            list(ID, MAX_REGISTRY_VALUES).map(Set::copyOf, List::copyOf);
    public static final StreamCodec<FriendlyByteBuf, FormKindsPayload> STREAM_CODEC = StreamCodec.composite(
            KINDS, FormKindsPayload::blocks,
            KINDS, FormKindsPayload::items,
            KINDS, FormKindsPayload::standProducts,
            KINDS, FormKindsPayload::creatures,
            KINDS, FormKindsPayload::things,
            FormKindsPayload::new);

    public FormKindsPayload {
        blocks = Set.copyOf(blocks);
        items = Set.copyOf(items);
        standProducts = Set.copyOf(standProducts);
        creatures = Set.copyOf(creatures);
        things = Set.copyOf(things);
    }

    @Override
    public Type<FormKindsPayload> type() {
        return TYPE;
    }
}
