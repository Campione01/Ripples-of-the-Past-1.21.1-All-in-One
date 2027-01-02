package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;

import rotp.addons.d4c.client.D4CCorpsePartsClient;
import rotp.addons.d4c.network.AbsorbedCorpsePartsPayload;
import rotp.addons.d4c.network.D4CPayloads;
import rotp.core.mechanics.standdisc.StandWrittenOnDisc;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The Saint's Corpse as other modules see it (R773 corpse design, sections 0 and 2).
 *
 * <ul>
 * <li>Item tag {@code rotp_d4c:saint_corpse_parts}: the parts ({@link #parts}). A replica is another item
 * ({@code rotp_d4c:saint_corpse_replica}) and is never in it.</li>
 * <li>Living entity attachment {@code rotp_d4c:absorbed_saint_corpse}: the absorbed parts as an unmodifiable
 * {@code Set<ResourceLocation>} of part item ids in absorption order. Read it without a compile dependency:
 * {@code NeoForgeRegistries.ATTACHMENT_TYPES.get(id)}, then {@code player.getExistingDataOrNull(type) instanceof Set<?> s
 * && s.contains(partId)}.</li>
 * <li>Player attachment {@code rotp_d4c:held_saint_corpse}: the unmodifiable set of all carried and absorbed
 * part ids, read the same way. Whoever has every part has the whole Corpse. Updated by the server's 20-tick scan, absent when empty and never serialized.</li>
 * <li>Entity persistent data {@code rotp_d4c:corpse_claim}: a compound containing {@code claimant} (UUID) and
 * {@code until} (long game time, inclusive). An active claim can transfer parts after Love Train and keepInventory
 * have been resolved.</li>
 * <li>{@link #hasPart(LivingEntity, ResourceLocation)}: carried or absorbed. Tusk reads it through reflection.</li>
 * </ul>
 */
public final class D4CSaintCorpse {
    public static final TagKey<Item> PARTS_TAG = TagKey.create(Registries.ITEM, D4CAddon.id("saint_corpse_parts"));
    public static final ResourceLocation ABSORBED_ID = D4CAddon.id("absorbed_saint_corpse");
    public static final ResourceLocation HELD_ID = D4CAddon.id("held_saint_corpse");
    static final ResourceLocation CORPSE_RETURNS_ID = D4CAddon.id("saint_corpse_returns");
    static final String CLAIM_KEY = "rotp_d4c:corpse_claim";

    private static final Codec<Set<ResourceLocation>> PART_SET_CODEC = ResourceLocation.CODEC.listOf()
            .xmap(D4CSaintCorpse::frozen, ArrayList::new);

    // An item that is gone since reads as an empty stack. An error would lose its neighbours in the list with it.
    private static final Codec<ItemStack> SAVED_STACK = Codec.of(ItemStack.CODEC,
            Codec.PASSTHROUGH.map(saved -> ItemStack.CODEC.parse(saved).result().orElse(ItemStack.EMPTY)));

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, D4CAddon.MOD_ID);
    public static final Supplier<AttachmentType<Set<ResourceLocation>>> ABSORBED = ATTACHMENT_TYPES.register(
            ABSORBED_ID.getPath(),
            () -> AttachmentType.<Set<ResourceLocation>>builder(() -> Set.of())
                    .serialize(PART_SET_CODEC, set -> !set.isEmpty())
                    .copyOnDeath()
                    .build());
    public static final Supplier<AttachmentType<Set<ResourceLocation>>> HELD = ATTACHMENT_TYPES.register(
            HELD_ID.getPath(), () -> AttachmentType.<Set<ResourceLocation>>builder(() -> Set.of()).build());
    // Transient views are reconstructed from the host ledger. Never copy them to a clone or another viewer.
    static final Supplier<AttachmentType<Map<UUID, D4CCustodyViews.Window>>> CUSTODY_VIEWS =
            ATTACHMENT_TYPES.register("custody_views", () -> AttachmentType
                    .<Map<UUID, D4CCustodyViews.Window>>builder(() -> new LinkedHashMap<>()).build());
    // Read and drain pre-redesign saves once at login.
    static final Supplier<AttachmentType<Map<ResourceLocation, ItemStack>>> LEGACY_SLOTS =
            ATTACHMENT_TYPES.register("saint_corpse_slots",
                    () -> AttachmentType.<Map<ResourceLocation, ItemStack>>builder(Map::of)
                            .serialize(Codec.unboundedMap(ResourceLocation.CODEC, SAVED_STACK), slots -> !slots.isEmpty())
                            .copyOnDeath()
                            .build());
    static final Supplier<AttachmentType<List<ItemStack>>> CORPSE_RETURNS = ATTACHMENT_TYPES.register(
            CORPSE_RETURNS_ID.getPath(), () -> AttachmentType.<List<ItemStack>>builder(() -> List.of())
                    .serialize(SAVED_STACK.listOf().xmap(saved -> saved.stream().filter(stack -> !stack.isEmpty()).toList(),
                            stacks -> stacks), stacks -> !stacks.isEmpty())
                    .copyOnDeath()
                    .build());
    public static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, D4CAddon.MOD_ID);
    /** The registry's token of a real part (D4CCorpseRegistry). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> TOKEN =
            COMPONENTS.registerComponentType("corpse_token",
                    builder -> builder.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    public static final Supplier<DataComponentType<Integer>> VERSION = COMPONENTS.registerComponentType("corpse_version",
            builder -> builder.persistent(Codec.INT).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));
    /** On a replica: the item id of the part it imitates. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ResourceLocation>> REPLICA_OF =
            COMPONENTS.registerComponentType("replica_of",
                    builder -> builder.persistent(ResourceLocation.CODEC)
                            .networkSynchronized(ResourceLocation.STREAM_CODEC));
    /** In an individual eye: the sealed Stand, stored as a Stand Disc stores it. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<StandWrittenOnDisc>> SEALED_STAND =
            COMPONENTS.registerComponentType("sealed_stand",
                    builder -> builder.persistent(StandWrittenOnDisc.CODEC)
                            .networkSynchronized(StandWrittenOnDisc.STREAM_CODEC));

    private D4CSaintCorpse() {}

    // Read first when the items are registered.
    private static final class Parts {
        static final List<Item> ALL = List.of(
                D4CAddon.SAINT_CORPSE_EARS.get(),
                D4CAddon.SAINT_CORPSE_LEFT_EYE.get(),
                D4CAddon.SAINT_CORPSE_RIGHT_EYE.get(),
                D4CAddon.SAINT_CORPSE_HEAD.get(),
                D4CAddon.SAINT_CORPSE_HEART.get(),
                D4CAddon.SAINT_CORPSE_LEFT_ARM.get(),
                D4CAddon.SAINT_CORPSE_RIGHT_ARM.get(),
                D4CAddon.SAINT_CORPSE_LEFT_LEG.get(),
                D4CAddon.SAINT_CORPSE_RIGHT_LEG.get(),
                D4CAddon.SAINT_CORPSE_THORAX.get(),
                D4CAddon.SAINT_CORPSE_SPINE.get());
    }

    /** Every part there is, in canonical order: the one list that all counts and masks go by. */
    public static List<Item> parts() {
        return Parts.ALL;
    }

    public static boolean isPart(Item item) {
        return parts().contains(item);
    }

    public static boolean isEye(Item item) {
        return item == D4CAddon.SAINT_CORPSE_LEFT_EYE.get() || item == D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
    }

    public static boolean isCorpse(ItemStack stack) {
        return !stack.isEmpty() && isPart(stack.getItem());
    }

    public static ResourceLocation id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }

    @Nullable
    public static Item part(ResourceLocation id) {
        Item item = BuiltInRegistries.ITEM.get(id);
        return isPart(item) ? item : null;
    }

    public static Set<ResourceLocation> absorbed(LivingEntity entity) {
        Set<ResourceLocation> set = entity.getExistingDataOrNull(ABSORBED);
        return set != null ? set : Set.of();
    }

    public static boolean absorbedAll(LivingEntity entity) {
        Set<ResourceLocation> set = absorbed(entity);
        List<Item> parts = parts();
        if (set.size() < parts.size()) {
            return false;
        }
        for (Item part : parts) {
            if (!set.contains(id(part))) {
                return false;
            }
        }
        return true;
    }

    public static boolean hasAbsorbed(LivingEntity entity, Item item) {
        return isPart(item) && absorbed(entity).contains(id(item));
    }

    /**
     * The kinds of parts a player carries, has on the cursor or has absorbed, read now and in one walk. Both sides; copies
     * are told from originals on the server alone.
     */
    public static Set<Item> kinds(Player player) {
        Set<Item> kinds = new HashSet<>();
        if (player.level().isClientSide()) {
            int mask = D4CCorpsePartsClient.absorbedMask(player);
            for (int bit = 0; bit < parts().size(); bit++) {
                if ((mask & 1 << bit) != 0) kinds.add(parts().get(bit));
            }
        } else {
            for (ResourceLocation id : absorbed(player)) {
                Item part = part(id);
                if (part != null) kinds.add(part);
            }
        }
        // Curios extends Inventory.contains to include accessories. Only vanilla inventory slots count here.
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) addReal(kinds, player, inventory.getItem(slot));
        addReal(kinds, player, player.containerMenu.getCarried());
        return kinds;
    }

    private static void addReal(Set<Item> kinds, Player player, ItemStack stack) {
        if (isCorpse(stack) && D4CPhase2BService.countsAsRealCorpse(player, stack)) kinds.add(stack.getItem());
    }

    /** Whether a player has every part, held or absorbed or some of each: the whole Corpse. Both sides. */
    public static boolean hasWhole(Player player) {
        return kinds(player).size() == parts().size();
    }

    static void setAbsorbed(LivingEntity player, Set<ResourceLocation> parts) {
        setAbsorbed(player, parts, true);
    }

    static void setAbsorbed(LivingEntity player, Set<ResourceLocation> parts, boolean notifyHolder) {
        Set<ResourceLocation> canonical = frozen(parts);
        boolean changed = !canonical.equals(absorbed(player));
        if (canonical.isEmpty()) {
            player.removeData(ABSORBED);
        }
        else {
            player.setData(ABSORBED, canonical);
        }
        if (notifyHolder && changed && player instanceof ServerPlayer serverPlayer) {
            syncAbsorbedParts(serverPlayer);
        }
        if (changed && !(player instanceof Player) && player.isAlive() && !player.level().isClientSide()) {
            D4CCorpseService.tickCompanion(player);
        }
    }

    static void syncAbsorbedParts(ServerPlayer holder) {
        if (!D4CPayloads.canReceive(holder, AbsorbedCorpsePartsPayload.TYPE)) {
            return;
        }
        PacketDistributor.sendToPlayer(holder, new AbsorbedCorpsePartsPayload(absorbedMask(holder)));
    }

    public static int absorbedMask(LivingEntity holder) {
        List<Item> ordered = parts();
        Set<ResourceLocation> absorbed = absorbed(holder);
        int mask = 0;
        for (int bit = 0; bit < ordered.size(); bit++) {
            if (absorbed.contains(id(ordered.get(bit)))) {
                mask |= 1 << bit;
            }
        }
        return mask;
    }

    /** Carried or absorbed. */
    public static boolean hasPart(LivingEntity entity, ResourceLocation partId) {
        Item item = part(partId);
        return item != null && D4CPhase2BService.hasCorpseItem(entity, item);
    }

    private static Set<ResourceLocation> frozen(java.util.Collection<ResourceLocation> parts) {
        Set<ResourceLocation> canonical = new LinkedHashSet<>();
        for (ResourceLocation id : parts) {
            if (part(id) != null) {
                canonical.add(id);
            }
        }
        return Collections.unmodifiableSet(canonical);
    }
}
