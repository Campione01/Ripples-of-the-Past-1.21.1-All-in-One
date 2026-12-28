package rotp.addons.twoh.overwrite;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.CorpsePower;

/** D4C owns the registry and every physical custody change. */
public final class CorpseCustody {
    private static final String MOD = "rotp_d4c";
    private static final String PACKAGE = "rotp.addons.d4c.";
    private static final ResourceLocation TOKEN = id("corpse_token");
    private static final ResourceLocation VERSION = id("corpse_version");
    private static final ResourceLocation ABSORBED = id("absorbed_saint_corpse");
    private static final ResourceLocation SEALED_STAND = id("sealed_stand");
    static final ResourceLocation COMPLETE = id("complete_saint_corpse");
    static final ResourceLocation EYE_BUNDLE = id("saint_corpse_eye_bundle");
    static final List<ResourceLocation> ITEMS = items();

    private final MethodHandle registry;
    private final MethodHandle enforced;
    private final MethodHandle instances;
    private final MethodHandle state;
    private final MethodHandle holderKind;
    private final MethodHandle holder;
    private final MethodHandle dimension;
    private final MethodHandle position;
    private final MethodHandle token;
    private final MethodHandle version;
    private final MethodHandle sealed;
    private final MethodHandle pending;
    private final MethodHandle stored;
    private final MethodHandle absorb;
    private final @Nullable MethodHandle absorbAll;
    private final MethodHandle takeOut;
    private final MethodHandle hasPart;
    private final MethodHandle hostingLoveTrain;
    private final MethodHandle clearLoveTrain;
    private final MethodHandle returnLoveTrainCorpse;
    final @Nullable Npc npc;

    private CorpseCustody() throws ReflectiveOperationException {
        ClassLoader loader = CorpseCustody.class.getClassLoader();
        var registryType = Class.forName(PACKAGE + "D4CCorpseRegistry", false, loader);
        var entry = Class.forName(PACKAGE + "D4CCorpseRegistry$Entry", false, loader);
        var events = Class.forName(PACKAGE + "D4CCorpseEvents", false, loader);
        var corpse = Class.forName(PACKAGE + "D4CSaintCorpse", false, loader);
        var manga = Class.forName(PACKAGE + "D4CLoveTrainManga", false, loader);
        var stateType = Class.forName(PACKAGE + "D4CCorpseRegistry$State", false, loader);
        var kindType = Class.forName(PACKAGE + "D4CCorpseRegistry$HolderKind", false, loader);
        var lookup = MethodHandles.publicLookup();
        registry = lookup.findStatic(registryType, "get", MethodType.methodType(registryType, MinecraftServer.class));
        enforced = lookup.findStatic(registryType, "enforced", MethodType.methodType(boolean.class, MinecraftServer.class));
        instances = lookup.findVirtual(registryType, "instances", MethodType.methodType(List.class, Item.class));
        state = lookup.findVirtual(entry, "state", MethodType.methodType(stateType));
        holderKind = lookup.findVirtual(entry, "holderKind", MethodType.methodType(kindType));
        holder = lookup.findVirtual(entry, "holder", MethodType.methodType(UUID.class));
        dimension = lookup.findVirtual(entry, "dimension", MethodType.methodType(ResourceKey.class));
        position = lookup.findVirtual(entry, "pos", MethodType.methodType(BlockPos.class));
        token = lookup.findVirtual(entry, "token", MethodType.methodType(UUID.class));
        version = lookup.findVirtual(entry, "version", MethodType.methodType(int.class));
        sealed = lookup.findVirtual(entry, "sealed", MethodType.methodType(boolean.class));
        pending = lookup.findVirtual(entry, "pendingConfirmation", MethodType.methodType(boolean.class));
        stored = lookup.findVirtual(entry, "storedEvidence", MethodType.methodType(boolean.class));
        absorb = lookup.findStatic(events, "absorb", MethodType.methodType(ItemStack.class, ServerPlayer.class, ItemStack.class));
        absorbAll = wholeCorpseMethod(lookup, events);
        takeOut = lookup.findStatic(events, "takeOut", MethodType.methodType(ItemStack.class, ServerLevel.class,
                UUID.class, ServerPlayer.class, Item.class, ServerPlayer.class, BlockPos.class));
        hasPart = lookup.findStatic(corpse, "hasPart", MethodType.methodType(boolean.class, LivingEntity.class,
                ResourceLocation.class));
        hostingLoveTrain = lookup.findStatic(manga, "isCarrying", MethodType.methodType(boolean.class, LivingEntity.class));
        var loveTrain = Class.forName(PACKAGE + "D4CPhase2BService", false, loader);
        var ofPlayer = MethodType.methodType(void.class, ServerPlayer.class);
        clearLoveTrain = lookup.findStatic(loveTrain, "endExpiredLoveTrain", ofPlayer);
        returnLoveTrainCorpse = lookup.findStatic(loveTrain, "returnLoveTrainCorpse", ofPlayer);
        npc = Npc.connect(loader);
    }

    /** Older D4C versions can still provide all of the self writes. */
    static final class Npc {
        private final MethodHandle countParts, preview, part, transfer, unslot, suppress, restore;

        private static @Nullable Npc connect(ClassLoader loader) {
            try {
                return new Npc(Class.forName(PACKAGE + "D4CNpcCustody", false, loader));
            } catch (ClassNotFoundException absent) {
                return null;
            } catch (ReflectiveOperationException | LinkageError failure) {
                LogUtils.getLogger().warn("NPC Saint's Corpse custody methods are unavailable", failure);
                return null;
            }
        }

        private Npc(Class<?> type) throws ReflectiveOperationException {
            var lookup = MethodHandles.publicLookup();
            var query = MethodType.methodType(String.class, ServerPlayer.class, LivingEntity.class, String.class);
            var move = MethodType.methodType(CompoundTag.class, ServerPlayer.class, LivingEntity.class);
            countParts = lookup.findStatic(type, "countParts", MethodType.methodType(int.class, LivingEntity.class));
            preview = lookup.findStatic(type, "preview", query);
            part = lookup.findStatic(type, "part", query);
            transfer = lookup.findStatic(type, "transfer", move);
            unslot = lookup.findStatic(type, "unslot", move);
            suppress = lookup.findStatic(type, "suppressPassives", move.appendParameterTypes(UUID.class, long.class));
            restore = lookup.findStatic(type, "restore", MethodType.methodType(boolean.class, ServerPlayer.class,
                    LivingEntity.class, CompoundTag.class));
        }

        OverwriteAvailability.Code preview(ServerPlayer writer, LivingEntity target, ResourceLocation operation) {
            String status = (String) invoke(preview, writer, target, operation.getPath());
            try {
                return status == null ? OverwriteAvailability.Code.DISABLED : OverwriteAvailability.Code.valueOf(status);
            } catch (IllegalArgumentException unknown) {
                return OverwriteAvailability.Code.DISABLED;
            }
        }

        String part(ServerPlayer writer, LivingEntity target, ResourceLocation operation) {
            return (String) invoke(part, writer, target, operation.getPath());
        }

        @Nullable CompoundTag transfer(ServerPlayer writer, LivingEntity target) {
            return (CompoundTag) invoke(transfer, writer, target);
        }

        @Nullable CompoundTag unslot(ServerPlayer writer, LivingEntity target) {
            return (CompoundTag) invoke(unslot, writer, target);
        }

        @Nullable CompoundTag suppress(ServerPlayer writer, LivingEntity target, UUID record, long expiresAt) {
            return (CompoundTag) invoke(suppress, writer, target, record, expiresAt);
        }

        boolean restore(@Nullable ServerPlayer writer, LivingEntity target, CompoundTag receipt) {
            return (boolean) invoke(restore, writer, target, receipt);
        }
    }

    private static class Bridge {
        private static final @Nullable CorpseCustody INSTANCE = connect();
    }

    static @Nullable CorpseCustody get() {
        return ModList.get().isLoaded(MOD) ? Bridge.INSTANCE : null;
    }

    private static @Nullable CorpseCustody connect() {
        try {
            return new CorpseCustody();
        } catch (ReflectiveOperationException | LinkageError failure) {
            LogUtils.getLogger().warn("Saint's Corpse custody methods are unavailable", failure);
            return null;
        }
    }

    Object registry(ServerLevel level) {
        return invoke(registry, level.getServer());
    }

    boolean enforced(ServerLevel level) {
        return (boolean) invoke(enforced, level.getServer());
    }

    int countParts(LivingEntity holder) {
        if (!(holder instanceof Player) && npc != null) return (int) invoke(npc.countParts, holder);
        if (holder instanceof ServerPlayer player && enforced(player.serverLevel())) {
            return heldParts(player, registry(player.serverLevel())).size();
        }
        return (int) CorpsePower.PART_IDS.stream().filter(id -> (boolean) invoke(hasPart, holder, id)).count();
    }

    boolean hostingLoveTrain(LivingEntity holder) {
        return (boolean) invoke(hostingLoveTrain, holder);
    }

    /**
     * What D4C does itself once its effect is off a player: the light wall and the vessel's role go, and the Corpse returns
     * to where it was taken from. A second call finds nothing left to return.
     */
    void afterLoveTrain(ServerPlayer player) {
        invoke(clearLoveTrain, player);
        invoke(returnLoveTrainCorpse, player);
    }

    List<Entry> entries(Object registry, Item item) {
        return ((List<?>) invoke(instances, registry, item)).stream().map(this::entry).toList();
    }

    private Entry entry(Object entry) {
        return new Entry((UUID) invoke(token, entry), (int) invoke(version, entry),
                ((Enum<?>) invoke(state, entry)).name(), ((Enum<?>) invoke(holderKind, entry)).name(),
                (UUID) invoke(holder, entry), (ResourceKey<?>) invoke(dimension, entry), (BlockPos) invoke(position, entry),
                (boolean) invoke(sealed, entry), (boolean) invoke(pending, entry), (boolean) invoke(stored, entry));
    }

    @Nullable Entry stackEntry(Object registry, ItemStack stack) {
        UUID id = stackToken(stack);
        if (id == null || stack.getCount() != 1 || !ITEMS.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
            return null;
        }
        return stackEntry(registry, stack.getItem(), id, stackVersion(stack));
    }

    @Nullable Entry stackEntry(Object registry, Item item, UUID id, int revision) {
        return entries(registry, item).stream()
                .filter(entry -> id.equals(entry.token()) && entry.version() == revision && entry.isStack())
                .findFirst().orElse(null);
    }

    @Nullable Entry bodyEntry(Object registry, ServerPlayer player, Item item) {
        if (!isAbsorbed(player, BuiltInRegistries.ITEM.getKey(item))) {
            return null;
        }
        return entries(registry, item).stream().filter(entry -> entry.isBodyOf(player)).findFirst().orElse(null);
    }

    Set<ResourceLocation> heldParts(ServerPlayer player, Object registry) {
        var parts = new HashSet<ResourceLocation>();
        for (ResourceLocation id : CorpsePower.PART_IDS) {
            if (bodyEntry(registry, player, BuiltInRegistries.ITEM.get(id)) != null) {
                parts.add(id);
            }
        }
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            addCarriedPart(parts, registry, player, inventory.getItem(slot));
        }
        addCarriedPart(parts, registry, player, player.containerMenu.getCarried());
        return parts;
    }

    private void addCarriedPart(Set<ResourceLocation> parts, Object registry, ServerPlayer player, ItemStack stack) {
        Entry current = stackEntry(registry, stack);
        if (current == null || !current.isCarriedBy(player)) {
            return;
        }
        ResourceLocation item = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (item.equals(COMPLETE)) {
            parts.addAll(CorpsePower.PART_IDS);
        } else if (item.equals(EYE_BUNDLE)) {
            parts.add(CorpsePower.LEFT_EYE);
            parts.add(CorpsePower.RIGHT_EYE);
        } else {
            parts.add(item);
        }
    }

    private static @Nullable MethodHandle wholeCorpseMethod(MethodHandles.Lookup lookup, Class<?> events)
            throws IllegalAccessException {
        try {
            return lookup.findStatic(events, "absorbAllSilently", MethodType.methodType(boolean.class, ServerPlayer.class));
        } catch (NoSuchMethodException olderVersion) {
            // Older versions still support individual writes.
            return null;
        }
    }

    public static boolean supportsWholeCorpse() {
        var bridge = get();
        return bridge != null && bridge.absorbAll != null;
    }

    public static boolean absorbAllSilently(ServerPlayer player) {
        var bridge = get();
        return bridge != null && bridge.absorbAll != null && (boolean) invoke(bridge.absorbAll, player);
    }

    boolean absorb(ServerPlayer player, ItemStack stack) {
        return ((ItemStack) invoke(absorb, player, stack)).isEmpty();
    }

    ItemStack extract(ServerPlayer player, Item item) {
        return (ItemStack) invoke(takeOut, player.serverLevel(), player.getUUID(), player,
                item, player, player.blockPosition());
    }

    static boolean isAbsorbed(LivingEntity entity, ResourceLocation id) {
        var attachment = NeoForgeRegistries.ATTACHMENT_TYPES.get(ABSORBED);
        return attachment != null && entity.getExistingDataOrNull(attachment) instanceof Set<?> parts
                && parts.contains(id);
    }

    static boolean isSealed(ItemStack stack) {
        var component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(SEALED_STAND);
        return component != null && stack.has(component);
    }

    static @Nullable UUID stackToken(ItemStack stack) {
        var component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(TOKEN);
        return component != null && stack.get(component) instanceof UUID value ? value : null;
    }

    static int stackVersion(ItemStack stack) {
        var component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(VERSION);
        return component != null && stack.get(component) instanceof Integer value ? value : 0;
    }

    static DataComponentPatch carriedComponents(ItemStack stack) {
        return stack.getComponentsPatch().forget(component -> {
            ResourceLocation id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(component);
            return TOKEN.equals(id) || VERSION.equals(id);
        });
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD, path);
    }

    private static List<ResourceLocation> items() {
        var items = new ArrayList<>(CorpsePower.PART_IDS);
        items.add(COMPLETE);
        items.add(EYE_BUNDLE);
        return List.copyOf(items);
    }

    private static Object invoke(MethodHandle method, Object... arguments) {
        try {
            return method.invokeWithArguments(arguments);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Saint's Corpse method failed", failure);
        }
    }

    record Entry(@Nullable UUID token, int version, String state, String kind, @Nullable UUID holder,
                 @Nullable ResourceKey<?> dimension, @Nullable BlockPos position, boolean sealed,
                 boolean pending, boolean stored) {
        boolean isStack() {
            return state.equals("STACK") && token != null && !pending;
        }

        boolean isCarriedBy(ServerPlayer owner) {
            return isStack() && kind.equals("PLAYER") && owner.getUUID().equals(holder);
        }

        boolean isBodyOf(ServerPlayer owner) {
            return state.equals("ABSORBED") && kind.equals("PLAYER") && token != null && !pending
                    && owner.getUUID().equals(holder);
        }

        boolean isDrop(UUID entity, ResourceKey<Level> in) {
            return isStack() && kind.equals("ITEM_ENTITY") && entity.equals(holder) && in.equals(dimension);
        }
    }
}
