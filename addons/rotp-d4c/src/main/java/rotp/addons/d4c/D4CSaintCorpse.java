package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;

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
 * <li>Item tag {@code rotp_d4c:saint_corpse_parts}: the ten parts, eye bundle and complete corpse. A replica is another item
 * ({@code rotp_d4c:saint_corpse_replica}) and is never in it.</li>
 * <li>Living entity attachment {@code rotp_d4c:absorbed_saint_corpse}: the absorbed parts as an unmodifiable
 * {@code Set<ResourceLocation>} of part item ids in absorption order. Read it without a compile dependency:
 * {@code NeoForgeRegistries.ATTACHMENT_TYPES.get(id)}, then {@code player.getExistingDataOrNull(type) instanceof Set<?> s
 * && s.contains(partId)}. All ten absorbed count as the complete corpse.</li>
 * <li>Player attachment {@code rotp_d4c:held_saint_corpse}: the unmodifiable set of all carried and absorbed
 * part ids, read the same way. The complete corpse contributes all ten ids and the bundle contributes both eyes.
 * Updated by the server's 20-tick scan, absent when empty and never serialized.</li>
 * <li>Entity persistent data {@code rotp_d4c:corpse_claim}: a compound containing {@code claimant} (UUID) and
 * {@code until} (long game time, inclusive). An active claim can transfer parts after Love Train and keepInventory
 * have been resolved.</li>
 * <li>{@link #hasPart(LivingEntity, ResourceLocation)}: carried or absorbed, with a composite counting as its own
 * parts. Tusk reads it through reflection.</li>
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
                            .serialize(Codec.unboundedMap(ResourceLocation.CODEC, ItemStack.CODEC),
                                    slots -> !slots.isEmpty())
                            .copyOnDeath()
                            .build());
    static final Supplier<AttachmentType<List<ItemStack>>> CORPSE_RETURNS = ATTACHMENT_TYPES.register(
            CORPSE_RETURNS_ID.getPath(), () -> AttachmentType.<List<ItemStack>>builder(() -> List.of())
                    .serialize(ItemStack.CODEC.listOf(), stacks -> !stacks.isEmpty())
                    .copyOnDeath()
                    .build());
    public static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, D4CAddon.MOD_ID);
    /** The registry's token of a real part or complete corpse (D4CCorpseRegistry). */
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

    /** The ten individual parts in canonical order. */
    public static List<Item> parts() {
        return List.of(
                D4CAddon.SAINT_CORPSE_EARS.get(),
                D4CAddon.SAINT_CORPSE_LEFT_EYE.get(),
                D4CAddon.SAINT_CORPSE_RIGHT_EYE.get(),
                D4CAddon.SAINT_CORPSE_HEAD.get(),
                D4CAddon.SAINT_CORPSE_HEART.get(),
                D4CAddon.SAINT_CORPSE_LEFT_ARM.get(),
                D4CAddon.SAINT_CORPSE_RIGHT_ARM.get(),
                D4CAddon.SAINT_CORPSE_LEGS.get(),
                D4CAddon.SAINT_CORPSE_THORAX.get(),
                D4CAddon.SAINT_CORPSE_SPINE.get());
    }

    public static boolean isPart(Item item) {
        return parts().contains(item);
    }

    public static boolean isEye(Item item) {
        return item == D4CAddon.SAINT_CORPSE_LEFT_EYE.get() || item == D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
    }

    public static boolean isEyeBundle(Item item) {
        return item == D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get();
    }

    public static boolean isComplete(Item item) {
        return item == D4CAddon.COMPLETE_SAINT_CORPSE.get();
    }

    public static boolean isCorpse(Item item) {
        return isPart(item) || isEyeBundle(item) || isComplete(item);
    }

    public static boolean isCorpse(ItemStack stack) {
        return !stack.isEmpty() && isCorpse(stack.getItem());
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

    /** Absorbed counts for the item: the part itself, or all ten for the complete corpse. */
    public static boolean hasAbsorbed(LivingEntity entity, Item item) {
        if (isComplete(item)) {
            return absorbedAll(entity);
        }
        return isPart(item) && absorbed(entity).contains(id(item));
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

    /** Carried or absorbed, including parts of a carried composite. */
    public static boolean hasPart(LivingEntity entity, ResourceLocation partId) {
        Item item = BuiltInRegistries.ITEM.get(partId);
        if (!isPart(item) && !isComplete(item)) {
            return false;
        }
        return D4CPhase2BService.hasCorpseItem(entity, item)
                || isEye(item) && D4CPhase2BService.hasCorpseItem(entity, D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get())
                || isPart(item) && D4CPhase2BService.hasCorpseItem(entity, D4CAddon.COMPLETE_SAINT_CORPSE.get());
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
