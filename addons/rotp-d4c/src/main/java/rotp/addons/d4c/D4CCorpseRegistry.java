package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;
import rotp.core.mechanics.standdisc.StandWrittenOnDisc;
import rotp.core.util.mod.LogOnce;

/** Authority for issued parts across all dimensions of a save. Server-thread only. */
public final class D4CCorpseRegistry extends SavedData {
    static final String NAME = "rotp_d4c_saint_corpse";
    private static final Logger LOGGER = LogUtils.getLogger();

    public enum State { UNASSIGNED, STACK, ABSORBED, LOVE_TRAIN, RESERVED, SPRING }
    public enum HolderKind { NONE, PLAYER, ITEM_ENTITY, CLAIM_DROP, CONTAINER, ENDER_CHEST, NPC }
    /** WAITS: the place it is booked to cannot be asked. It stays what it is, booked there, until somebody asks again or uses it. */
    public enum Verdict { REAL, ADOPTED, REPLICA, WAITS, NOT_ENFORCED }

    public static final class Entry {
        State state = State.UNASSIGNED;
        @Nullable UUID token;
        HolderKind holderKind = HolderKind.NONE;
        @Nullable UUID holder;
        @Nullable UUID lastPlayer;
        @Nullable UUID claimDrop;
        @Nullable ResourceKey<Level> dimension;
        @Nullable BlockPos pos;
        long since;
        long verified = -1;
        int version;
        boolean provisional;
        boolean evidence;
        boolean pending;
        boolean eyeKnown;
        boolean sealed;
        @Nullable Tag sealPayload;
        @Nullable GlobalPos spring;
        @Nullable UUID trial;
        final Set<UUID> closedTrials = new LinkedHashSet<>();
        int recalledThrough = -1;
        boolean delivery;

        public @Nullable UUID trial() { return trial; }
        public @Nullable GlobalPos spring() { return spring; }

        public State state() { return state; }
        public @Nullable UUID holder() { return holder; }
        /** The player who had the part last, so whoever put it into a container; null for one no player had since R778. */
        public @Nullable UUID lastPlayer() { return lastPlayer; }
        public HolderKind holderKind() { return holderKind; }
        public @Nullable ResourceKey<Level> dimension() { return dimension; }
        public @Nullable BlockPos pos() { return pos; }
        public @Nullable UUID token() { return token; }
        public int version() { return version; }
        public long since() { return since; }
        public long lastVerified() { return verified; }
        public boolean provisional() { return provisional; }
        public boolean pendingConfirmation() { return pending; }
        public @Nullable UUID storageId() { return holderKind == HolderKind.CONTAINER ? holder : null; }
        public boolean storedEvidence() { return holderKind == HolderKind.CONTAINER && verified >= 0 && !pending; }
        public boolean forgottenEligible() { return trial == null && state == State.STACK && evidence && storedEvidence() && !provisional && !sealed; }
        public boolean sealed() { return sealed; }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("State", state.name());
            if (token != null) tag.putUUID("Token", token);
            tag.putString("HolderKind", holderKind.name());
            if (holder != null) tag.putUUID("Holder", holder);
            if (lastPlayer != null) tag.putUUID("LastPlayer", lastPlayer);
            if (claimDrop != null) tag.putUUID("ClaimDrop", claimDrop);
            if (dimension != null && pos != null) {
                tag.putString("Dimension", dimension.location().toString());
                tag.putLong("Pos", pos.asLong());
            }
            tag.putLong("Since", since);
            tag.putLong("Verified", verified);
            tag.putInt("Version", version);
            tag.putBoolean("Provisional", provisional);
            tag.putBoolean("Evidence", evidence);
            tag.putBoolean("Pending", pending);
            tag.putBoolean("EyeKnown", eyeKnown);
            tag.putBoolean("Sealed", sealed);
            if (sealPayload != null) tag.put("SealPayload", sealPayload.copy());
            if (spring != null) {
                tag.putString("SpringDimension", spring.dimension().location().toString());
                tag.putLong("SpringPos", spring.pos().asLong());
            }
            if (trial != null) tag.putUUID("SpringTrial", trial);
            if (!closedTrials.isEmpty()) {
                ListTag trials = new ListTag();
                closedTrials.forEach(id -> trials.add(net.minecraft.nbt.NbtUtils.createUUID(id)));
                tag.put("ClosedTrials", trials);
            }
            if (recalledThrough >= 0) tag.putInt("RecalledThrough", recalledThrough);
            if (delivery) tag.putBoolean("SpringDelivery", true);
            return tag;
        }

        void restoreFrom(Entry saved) {
            state = saved.state;
            token = saved.token;
            holderKind = saved.holderKind;
            holder = saved.holder;
            lastPlayer = saved.lastPlayer;
            claimDrop = saved.claimDrop;
            dimension = saved.dimension;
            pos = saved.pos;
            since = saved.since;
            verified = saved.verified;
            version = saved.version;
            provisional = saved.provisional;
            evidence = saved.evidence;
            pending = saved.pending;
            eyeKnown = saved.eyeKnown;
            sealed = saved.sealed;
            sealPayload = saved.sealPayload;
            spring = saved.spring;
            trial = saved.trial;
            closedTrials.clear();
            closedTrials.addAll(saved.closedTrials);
            recalledThrough = saved.recalledThrough;
            delivery = saved.delivery;
        }

        static Entry load(CompoundTag tag) {
            Entry entry = new Entry();
            if (tag.isEmpty()) return entry;
            String unreadable = null;
            try {
                entry.state = State.valueOf(tag.getString("State"));
            } catch (IllegalArgumentException unknown) {
                entry.state = State.STACK;
                unreadable = "State";
            }
            try {
                entry.holderKind = HolderKind.valueOf(tag.getString("HolderKind"));
            } catch (IllegalArgumentException unknown) {
                if (unreadable == null) unreadable = "HolderKind";
            }
            entry.token = readUuid(tag, "Token");
            entry.holder = readUuid(tag, "Holder");
            entry.lastPlayer = readUuid(tag, "LastPlayer");
            entry.claimDrop = readUuid(tag, "ClaimDrop");
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("Dimension"));
            if (dim != null && tag.contains("Pos")) {
                entry.dimension = ResourceKey.create(Registries.DIMENSION, dim);
                entry.pos = BlockPos.of(tag.getLong("Pos"));
            }
            entry.since = tag.getLong("Since");
            entry.verified = tag.contains("Verified") ? tag.getLong("Verified") : -1;
            entry.version = tag.getInt("Version");
            entry.provisional = tag.getBoolean("Provisional");
            entry.evidence = tag.getBoolean("Evidence");
            entry.pending = tag.getBoolean("Pending");
            entry.eyeKnown = tag.getBoolean("EyeKnown");
            entry.sealed = tag.getBoolean("Sealed");
            Tag payload = tag.get("SealPayload");
            if (payload != null) entry.sealPayload = payload.copy();
            // An unknown state keeps no spring: it would protect the part from release for good.
            if (tag.contains("SpringPos") && !"State".equals(unreadable)) {
                ResourceLocation source = ResourceLocation.tryParse(tag.getString("SpringDimension"));
                if (source != null) {
                    entry.spring = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, source), BlockPos.of(tag.getLong("SpringPos")));
                    entry.trial = readUuid(tag, "SpringTrial");
                } else {
                    if (entry.state == State.SPRING) entry.state = State.STACK;
                    unreadable = "SpringDimension";
                }
            }
            for (Tag id : tag.getList("ClosedTrials", Tag.TAG_INT_ARRAY)) {
                entry.closedTrials.add(net.minecraft.nbt.NbtUtils.loadUUID(id));
            }
            if (tag.contains("RecalledThrough")) entry.recalledThrough = tag.getInt("RecalledThrough");
            entry.delivery = tag.getBoolean("SpringDelivery");
            if (unreadable != null) {
                // The part still exists somewhere. Its own stack finds this record again, and it can be released.
                entry.holderKind = HolderKind.NONE;
                entry.holder = null;
                entry.claimDrop = null;
                entry.evidence = false;
                LogOnce.warn(LOGGER, tag, "The saved record of a corpse part has an unreadable {}. The part stays issued, "
                        + "its place is unknown: {}", unreadable, tag);
            }
            return entry;
        }
    }

    private record Pair(UUID original, UUID replacement) {}
    private record Slot(Item item, @Nullable Entry original) {}

    private static volatile boolean testEnforcement;
    private final Map<Item, LinkedHashMap<UUID, Entry>> instances = new LinkedHashMap<>();
    private final Set<UUID> interruptedTrains = new LinkedHashSet<>();
    private final Map<Item, Pair> pairs = new HashMap<>();
    private final Map<Item, Integer> limits = new HashMap<>();
    private final Map<Item, String> limitEditors = new HashMap<>();
    private final Map<UUID, Set<ResourceLocation>> pendingRemovals = new HashMap<>();
    private final Map<UUID, Set<ResourceLocation>> absorbedHistory = new HashMap<>();
    private final D4CCorpseStorage storage = new D4CCorpseStorage(this);
    private final LongOpenHashSet lootedPalms = new LongOpenHashSet();
    private final List<CompoundTag> finderPalms = new ArrayList<>();
    private static final int FINDER_PALM_LIMIT = 64;
    private UUID worldId = UUID.randomUUID();
    private long revision;
    private boolean springChanges;

    private D4CCorpseRegistry() {
        D4CSaintCorpse.parts().forEach(part -> instances.put(part, new LinkedHashMap<>()));
    }

    private static final SavedData.Factory<D4CCorpseRegistry> FACTORY =
            new SavedData.Factory<>(D4CCorpseRegistry::new, D4CCorpseRegistry::load, null);

    public static D4CCorpseRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** A preview must not create a registry in a world without a single original. */
    static @Nullable D4CCorpseRegistry existing(MinecraftServer server) {
        return server.overworld().getDataStorage().get(FACTORY, NAME);
    }

    public static boolean enforced(@Nullable MinecraftServer server) {
        return server != null && enforcedFor(server.getClass(), D4CConfig.corpseUniqueness());
    }

    static boolean enforcedFor(Class<? extends MinecraftServer> serverType, boolean configured) {
        return configured && (!GameTestServer.class.isAssignableFrom(serverType) || testEnforcement);
    }

    public interface GameTestScope extends AutoCloseable {
        @Override void close();
    }

    /**
     * GameTests only. Use in try-with-resources on the server thread to apply the configured
     * uniqueness rules on a GameTestServer. Closing restores the previous test setting.
     * This does not change the server configuration or clear any registry entries.
     */
    public static GameTestScope enforceForGameTest() {
        boolean previous = testEnforcement;
        setTestEnforcement(true);
        return () -> setTestEnforcement(previous);
    }

    static void setTestEnforcement(boolean on) { testEnforcement = on; }

    void resetForTest() {
        instances.values().forEach(Map::clear);
        pairs.clear();
        springChanges = false;
        interruptedTrains.clear();
        limits.clear();
        limitEditors.clear();
        absorbedHistory.clear();
        pendingRemovals.clear();
        storage.clear();
        lootedPalms.clear();
        changed();
    }

    public List<Entry> instances(Item item) {
        var values = instances.get(item);
        return values == null ? List.of() : List.copyOf(values.values());
    }

    /** Compatibility view for consumers that only ask for the first instance of a kind. */
    public Entry entry(Item item) {
        var values = instances.get(item);
        return values == null ? null : values.values().stream().findFirst().orElseGet(Entry::new);
    }

    public Map<ResourceLocation, Entry> entries() {
        Map<ResourceLocation, Entry> view = new LinkedHashMap<>();
        D4CSaintCorpse.parts().forEach(item -> view.put(D4CSaintCorpse.id(item), entry(item)));
        return java.util.Collections.unmodifiableMap(view);
    }

    @Nullable
    Entry instance(Item item, @Nullable UUID token) {
        var map = instances.get(item);
        return map == null || token == null ? null : map.get(token);
    }

    public UUID worldId() { return worldId; }
    public long revision() { return revision; }
    D4CCorpseStorage storage() { return storage; }

    public int limit(Item item) { return limits.getOrDefault(item, 1); }

    public int ordinaryUsed(Item item) {
        return (int) instances(item).stream().filter(entry -> !entry.provisional).count();
    }

    public boolean setLimit(Item item, int value) { return setLimit(item, value, "server"); }

    public boolean setLimit(Item item, int value, String actor) {
        if (!D4CSaintCorpse.isPart(item) || value < 0 || value > 64 || value < ordinaryUsed(item)) return false;
        if (value != limit(item)) {
            limits.put(item, value);
            limitEditors.put(item, actor);
            changed();
        }
        return true;
    }

    private void changed() {
        revision++;
        setDirty();
    }

    private static boolean springPart(Item item) {
        return item == D4CAddon.SAINT_CORPSE_EARS.get() || item == D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
    }

    // Sugar Mountain contributes the two items when installed. Without it the tag is empty.
    private static final TagKey<Item> SPRING_RELICS = TagKey.create(Registries.ITEM, D4CAddon.id("spring_relics"));

    static boolean springOnly(Item item) {
        return springPart(item) && item.builtInRegistryHolder().is(SPRING_RELICS);
    }

    /** Initial award only. Allocation, binding and delivery share one server-thread call. */
    public @Nullable UUID issueAtSpring(GlobalPos source, Item part, ServerPlayer recipient, UUID trial) {
        if (!springPart(part) || !enforced(recipient.server)) return null;
        // A finder target saved before the spring was installed can no longer be filled.
        for (Entry entry : instances(part)) {
            if (entry.state == State.RESERVED && springOnly(part)) retire(part, entry);
        }
        if (!instances(part).isEmpty()) return null;
        ItemStack stack = new ItemStack(part);
        if (!allocateFromExternal(stack, recipient)) return null;
        return award(valid(stack), stack, source, recipient, trial);
    }

    /** Only the exact source may release its original. Old trials cannot be replayed. */
    public @Nullable UUID claimReturned(GlobalPos source, Item part, ServerPlayer recipient, UUID nextTrial) {
        if (!springPart(part) || !enforced(recipient.server)) return null;
        for (Entry entry : instances(part)) {
            if (entry.state == State.SPRING && source.equals(entry.spring) && !entry.closedTrials.contains(nextTrial)) {
                return award(entry, new ItemStack(part), source, recipient, nextTrial);
            }
        }
        return null;
    }

    private UUID award(Entry entry, ItemStack stack, GlobalPos source, ServerPlayer recipient, UUID trial) {
        entry.spring = source;
        entry.trial = trial;
        deliverOriginal(entry, stack, recipient);
        D4CCorpseEvents.refreshHeld(recipient);
        return entry.token;
    }

    // Keep an unacknowledged handoff in SavedData. If the save precedes the player's inventory save,
    // login can finish the same delivery. Any subsequent observed transfer supersedes this intent.
    private void deliverOriginal(Entry entry, ItemStack stack, ServerPlayer recipient) {
        moveOriginal(entry, recipient, stack);
        entry.delivery = true;
        int free = recipient.getInventory().getFreeSlot();
        if (free >= 0) recipient.getInventory().setItem(free, stack);
        else D4CCorpseEvents.keepUntilInventorySpace(recipient, stack);
    }

    private @Nullable Entry outstanding(UUID token, UUID trial) {
        for (Item part : D4CSaintCorpse.parts()) {
            if (!springPart(part)) continue;
            Entry entry = instance(part, token);
            if (entry != null && entry.trial != null && entry.trial.equals(trial)) return entry;
        }
        return null;
    }

    /** The caller has verified a fair exchange. A gift or inventory move must never invoke this. */
    public boolean settleTrade(UUID token, UUID trial) {
        Entry entry = outstanding(token, trial);
        if (entry == null) return false;
        entry.closedTrials.add(trial);
        entry.trial = null;
        entry.spring = null;
        changed();
        return true;
    }

    /** Invalidate the representation first, even if its holder or chunk is offline. */
    public boolean returnToSource(MinecraftServer server, UUID token, UUID trial) {
        Entry entry = outstanding(token, trial);
        if (entry == null) return false;
        HolderKind previousKind = entry.holderKind;
        UUID holder = entry.holder;
        UUID drop = entry.claimDrop;
        ResourceKey<Level> dimension = entry.dimension;
        BlockPos at = entry.pos;
        if (entry.state == State.ABSORBED && entry.holderKind == HolderKind.PLAYER) removeLater(holder, springItem(entry));
        // The train ends for it, and gives the parts it still has back one by one.
        if (entry.state == State.LOVE_TRAIN) interruptedTrains.add(holder);
        springChanges = true;
        entry.recalledThrough = entry.version;
        entry.version++;
        entry.state = State.SPRING;
        entry.closedTrials.add(trial);
        entry.trial = null;
        entry.holderKind = HolderKind.NONE;
        entry.holder = null;
        entry.lastPlayer = null;
        entry.claimDrop = null;
        entry.evidence = entry.pending = entry.delivery = false;
        entry.dimension = entry.spring.dimension();
        entry.pos = entry.spring.pos();
        entry.since = entry.verified = server.overworld().getGameTime();
        changed();
        if (holder != null && previousKind == HolderKind.CONTAINER && dimension != null && at != null) {
            storage.reconcileSpring(server.getLevel(dimension), holder);
        } else {
            D4CCorpseEvents.reconcileSpring(server, this, holder, drop);
        }
        return true;
    }

    private Item springItem(Entry entry) {
        return instance(D4CAddon.SAINT_CORPSE_EARS.get(), entry.token) == entry
                ? D4CAddon.SAINT_CORPSE_EARS.get() : D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
    }

    boolean recalled(ItemStack stack) {
        if (!springChanges) return false;
        UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
        if (token == null) return false;
        Entry entry = instance(stack.getItem(), token);
        return entry != null && (entry.state == State.SPRING || entry.recalledThrough >= 0 && stackVersion(stack) <= entry.recalledThrough);
    }

    boolean hasSpringChanges() {
        return springChanges;
    }

    boolean interrupted(UUID holder) {
        if (!interruptedTrains.remove(holder)) return false;
        changed();
        return true;
    }

    void resumeSpringDelivery(ServerPlayer player) {
        for (Item part : D4CSaintCorpse.parts()) {
            for (Entry entry : instances(part)) {
                if (entry.delivery && entry.state == State.STACK && !entry.pending
                        && player.getUUID().equals(entry.holder)
                        && !D4CCorpseEvents.carriesToken(player, entry.token, ItemStack.EMPTY)) {
                    springChanges = true;
                    entry.recalledThrough = entry.version;
                    deliverOriginal(entry, new ItemStack(part), player);
                }
            }
        }
    }

    // Issuance and reservations share the same capacity check.

    private Entry create(Item item, State state) {
        Entry entry = new Entry();
        entry.token = UUID.randomUUID();
        entry.version = 1;
        entry.state = state;
        instances.get(item).put(entry.token, entry);
        return entry;
    }

    private void expire(long now) {
        for (Item item : D4CSaintCorpse.parts()) {
            for (Entry e : instances(item)) {
                if (e.state == State.RESERVED && now - e.since >= D4CConfig.reservationLapseTicks()) retire(item, e);
            }
        }
    }

    @Nullable
    private Slot available(Item item, boolean allowForgotten, @Nullable MinecraftServer server) {
        if (!D4CSaintCorpse.isPart(item)) return null;
        if (springPart(item) && instances(item).stream().anyMatch(entry -> entry.state == State.SPRING)) return null;
        if (ordinaryUsed(item) < limit(item)) return new Slot(item, null);
        if (!allowForgotten || limit(item) == 0 || server == null || pairs.containsKey(item)) return null;
        Entry original = instances(item).stream().filter(e -> eligible(item, e, server))
                .min(Comparator.comparingLong(Entry::lastVerified).thenComparing(Entry::token)).orElse(null);
        return original == null ? null : new Slot(item, original);
    }

    private boolean eligible(Item item, Entry entry, MinecraftServer server) {
        if (!entry.forgottenEligible() || entry.dimension == null || entry.pos == null
                || D4CSaintCorpse.isEye(item) && (!entry.eyeKnown || entry.sealed)) return false;
        ServerLevel level = server.getLevel(entry.dimension);
        return level != null && storage.confirmsReplacement(level, entry.pos, entry.holder, entry.token);
    }

    public boolean mayIssue(Item item, boolean allowForgotten, MinecraftServer server) {
        if (!enforced(server)) return D4CSaintCorpse.isPart(item);
        expire(server.overworld().getGameTime());
        return available(item, allowForgotten, server) != null;
    }

    /** External producers request ordinary quota. Only trusted vanilla and natural paths may borrow a slot. */
    public boolean allocateFromExternal(ItemStack stack, ServerPlayer player) {
        return allocateForIssue(stack, false, player);
    }

    /** D4C command and creative hooks. */
    public boolean allocateForIssue(ItemStack stack, boolean allowForgotten, ServerPlayer player) {
        if (!enforced(player.server)) return D4CSaintCorpse.isCorpse(stack);
        return issueStack(stack, allowForgotten, HolderKind.NONE, null, player.serverLevel(), player.blockPosition());
    }

    private boolean issueStack(ItemStack stack, boolean allowForgotten, HolderKind kind, @Nullable UUID holder,
            ServerLevel level, @Nullable BlockPos at) {
        if (!D4CSaintCorpse.isCorpse(stack)
                || stack.getCount() != 1 || stack.has(D4CSaintCorpse.TOKEN.get())
                || stack.has(D4CSaintCorpse.SEALED_STAND.get())) return false;
        Item item = stack.getItem();
        if (!mayIssue(item, allowForgotten, level.getServer())) return false;
        Slot slot = available(item, allowForgotten, level.getServer());
        if (slot == null) return false;
        Entry entry = allocate(slot, State.STACK);
        hold(entry, kind, holder, level, at);
        rememberEyes(item, entry, stack);
        changed();
        stamp(stack, entry);
        return true;
    }

    private Entry allocate(Slot slot, State state) {
        Entry entry = create(slot.item(), state);
        if (slot.original() != null) {
            pairs.put(slot.item(), new Pair(slot.original().token, entry.token));
            entry.provisional = true;
        }
        return entry;
    }

    public void cancelIssue(ItemStack stack, ServerPlayer player) {
        Entry e = instance(stack.getItem(), stack.get(D4CSaintCorpse.TOKEN.get()));
        if (e != null && e.state == State.STACK && e.version == stackVersion(stack)
                && player.serverLevel().dimension().equals(e.dimension)
                && (e.holderKind == HolderKind.NONE
                    || e.holderKind == HolderKind.ITEM_ENTITY && player.serverLevel().getEntity(e.holder) == null)) {
            retire(stack.getItem(), e);
        }
    }

    public boolean mayKeepCreativeStack(ItemStack submitted, ItemStack existing, ServerPlayer player) {
        Entry e = valid(submitted);
        return e != null && e.holderKind == HolderKind.PLAYER && player.getUUID().equals(e.holder)
                && ItemStack.matches(submitted, existing);
    }

    List<Item> unassigned(long now) {
        expire(now);
        return D4CSaintCorpse.parts().stream().filter(item -> available(item, false, null) != null).toList();
    }

    List<Item> discoverable(ServerLevel level) {
        expire(level.getGameTime());
        return D4CSaintCorpse.parts().stream().filter(item -> !springOnly(item))
                .filter(item -> available(item, true, level.getServer()) != null).toList();
    }

    ItemStack issueRandom(ServerLevel level, @Nullable BlockPos at, RandomSource random) {
        List<Item> free = discoverable(level);
        if (free.isEmpty()) return ItemStack.EMPTY;
        return issueChest(new ItemStack(free.get(random.nextInt(free.size()))), level, at);
    }

    ItemStack issueChest(ItemStack stack, ServerLevel level, @Nullable BlockPos at) {
        return issueStack(stack, true, HolderKind.NONE, null, level, at) ? stack : ItemStack.EMPTY;
    }

    ItemStack issueArchaeology(Item item, ServerLevel level, BlockPos at) {
        ItemStack stack = new ItemStack(item);
        return issueStack(stack, false, HolderKind.NONE, null, level, at) ? stack : ItemStack.EMPTY;
    }

    boolean reserve(ServerPlayer player, Item part) {
        if (springOnly(part)) return false;
        if (reservedFor(player, part)) return true;
        Slot slot = available(part, true, player.server);
        if (slot == null) return false;
        Entry e = allocate(slot, State.RESERVED);
        hold(e, HolderKind.PLAYER, player.getUUID(), player.serverLevel(), player.blockPosition());
        changed();
        return true;
    }

    private @Nullable Entry reservation(ServerPlayer player, Item part) {
        return instances(part).stream().filter(e -> e.state == State.RESERVED && player.getUUID().equals(e.holder))
                .findFirst().orElse(null);
    }

    boolean reservedFor(ServerPlayer player, Item part) {
        expire(player.serverLevel().getGameTime());
        return reservation(player, part) != null;
    }

    ItemStack issueReserved(ServerPlayer player, Item part, ServerLevel level, BlockPos chest) {
        expire(level.getGameTime());
        Entry e = reservation(player, part);
        if (e == null) return ItemStack.EMPTY;
        if (e.provisional) {
            Pair pair = pairs.get(part);
            Entry original = pair == null ? null : instance(part, pair.original());
            if (original == null || !eligible(part, original, player.server)) {
                retire(part, e);
                return ItemStack.EMPTY;
            }
        }
        e.state = State.STACK;
        hold(e, HolderKind.NONE, null, level, chest);
        ItemStack stack = new ItemStack(part);
        rememberEyes(part, e, stack);
        changed();
        stamp(stack, e);
        return stack;
    }

    void dropReservations(UUID player) {
        for (Item part : D4CSaintCorpse.parts()) {
            for (Entry e : instances(part)) {
                if (e.state == State.RESERVED && player.equals(e.holder)) retire(part, e);
            }
        }
    }

    // Version zero accepts pre-migration stacks. Earlier revisions of a current token are replicas.

    private static int stackVersion(ItemStack stack) { return stack.getOrDefault(D4CSaintCorpse.VERSION.get(), 0); }

    private static void stamp(ItemStack stack, Entry entry) {
        stack.set(D4CSaintCorpse.TOKEN.get(), entry.token);
        stack.set(D4CSaintCorpse.VERSION.get(), entry.version);
    }

    private @Nullable Entry valid(ItemStack stack) {
        Entry e = instance(stack.getItem(), stack.get(D4CSaintCorpse.TOKEN.get()));
        return e == null || stack.getCount() != 1 || e.state != State.STACK || stackVersion(stack) != e.version ? null : e;
    }

    // Custody writes can only move a known original. sight() would also issue an unmarked stack.
    @Nullable Entry npcStack(LivingEntity npc, ItemStack stack) {
        Entry entry = valid(stack);
        if (entry == null || entry.pending || D4CNpcCustody.isOnlyACopy(npc) || !sealMatches(entry, stack, (ServerLevel) npc.level())) return null;
        if (entry.holderKind == HolderKind.NPC && npc.getUUID().equals(entry.holder)
                || entry.holderKind == HolderKind.CONTAINER && storage.carries(npc, entry.holder, entry.token, stack)) {
            return entry;
        }
        return stillHeldElsewhere(entry, ((ServerLevel) npc.level()).getServer(), ItemStack.EMPTY) ? null : entry;
    }

    void moveOriginal(Entry entry, LivingEntity to, @Nullable ItemStack stack) {
        entry.state = stack == null ? State.ABSORBED : State.STACK;
        entry.version++;
        hold(entry, to instanceof ServerPlayer ? HolderKind.PLAYER : HolderKind.NPC,
                to.getUUID(), (ServerLevel) to.level(), to.blockPosition());
        if (stack != null) stamp(stack, entry);
        changed();
    }

    boolean activeStack(ItemStack stack) { return valid(stack) != null; }

    /** Strict physical evidence. Do not adopt an unobserved move, repair a stamp or resolve a competing claim. */
    @Nullable Entry observedStack(LivingEntity holder, ItemStack stack) {
        Entry entry = valid(stack);
        if (entry == null || entry.pending || !sealMatches(entry, stack, (ServerLevel) holder.level())) return null;
        HolderKind kind = holder instanceof ServerPlayer ? HolderKind.PLAYER : HolderKind.NPC;
        if (entry.holderKind == kind && holder.getUUID().equals(entry.holder)) return entry;
        return kind == HolderKind.NPC && entry.holderKind == HolderKind.CONTAINER
                && storage.carries(holder, entry.holder, entry.token, stack) ? entry : null;
    }

    boolean mayUseStack(ServerPlayer player, ItemStack stack) {
        return !enforced(player.server) || sight(stack, HolderKind.PLAYER, player.getUUID(),
                player.serverLevel(), player.blockPosition()) != Verdict.REPLICA;
    }

    Verdict sight(ItemStack stack, HolderKind kind, @Nullable UUID holder, ServerLevel level, @Nullable BlockPos at) {
        if (!enforced(level.getServer()) || !D4CSaintCorpse.isCorpse(stack)) return Verdict.NOT_ENFORCED;
        if (stack.get(D4CSaintCorpse.TOKEN.get()) == null) {
            return issueStack(stack, false, kind, holder, level, at) ? Verdict.ADOPTED : Verdict.REPLICA;
        }
        Entry e = valid(stack);
        if (e == null) {
            Entry known = instance(stack.getItem(), stack.get(D4CSaintCorpse.TOKEN.get()));
            if (recalled(stack)) return Verdict.REPLICA;
            if (known != null && known.holderKind == kind && holder != null && holder.equals(known.holder)
                    && known.version != stackVersion(stack) && !known.pending) {
                known.pending = true;
                changed();
            }
            return Verdict.REPLICA;
        }
        if (kind == HolderKind.ITEM_ENTITY && holder != null && holder.equals(e.claimDrop)) {
            observe(e, level, at);
            return Verdict.REAL;
        }
        boolean same = e.holderKind == kind && Objects.equals(e.holder, holder);
        if (!same && isSilent(e, level.getServer())) return Verdict.WAITS;
        if (!same && stillHeldElsewhere(e, level.getServer(), stack)) return Verdict.REPLICA;
        if (!same) {
            e.version++;
            hold(e, kind, holder, level, at);
            changed();
            stamp(stack, e);
        } else {
            observe(e, level, at);
        }
        rememberEyes(stack.getItem(), e, stack);
        return Verdict.REAL;
    }

    private void rememberEyes(Item item, Entry entry, ItemStack stack) {
        if (!D4CSaintCorpse.isEye(item)) return;
        boolean sealed = stack.has(D4CSaintCorpse.SEALED_STAND.get());
        if (!entry.eyeKnown || sealed && !entry.sealed) {
            entry.eyeKnown = true;
            entry.sealed |= sealed;
            changed();
        }
    }

    /**
     * Whether nobody can say now if this original is still where it is booked: its holder is not online, or neither the
     * holder nor the place is loaded.
     */
    boolean placeIsSilent(ItemStack stack, MinecraftServer server) {
        Entry entry = valid(stack);
        return entry != null && isSilent(entry, server);
    }

    private boolean isSilent(Entry entry, MinecraftServer server) {
        if (entry.holder == null || entry.holderKind == HolderKind.NONE) return false;
        if (entry.holderKind == HolderKind.PLAYER || entry.holderKind == HolderKind.ENDER_CHEST) {
            return onlineHolder(entry, server) == null;
        }
        if (entry.dimension == null) return false;
        if (entry.holderKind == HolderKind.CONTAINER) {
            return !storage.canBeAsked(server, entry.holder);
        }
        ServerLevel level = server.getLevel(entry.dimension);
        if (level == null) return true;
        UUID id = entry.holderKind == HolderKind.CLAIM_DROP ? entry.claimDrop : entry.holder;
        return (id == null || level.getEntity(id) == null) && entry.pos != null
                && !level.areEntitiesLoaded(ChunkPos.asLong(entry.pos));
    }

    private static @Nullable ServerPlayer onlineHolder(Entry entry, MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayer(entry.holder);
        ServerLevel level = player != null || entry.dimension == null ? null : server.getLevel(entry.dimension);
        return level == null ? player
                : level.players().stream().filter(other -> entry.holder.equals(other.getUUID())).findFirst().orElse(null);
    }

    /** Whether this stack, out of the place it was in, is an original that is known to be nowhere else. */
    boolean isTheOriginal(ItemStack stack, MinecraftServer server) {
        Entry entry = valid(stack);
        return entry != null && !stillHeldElsewhere(entry, server, stack);
    }

    // Silence is no proof: only a place that can be asked and still has it. Whoever uses the original meanwhile has it.
    private boolean stillHeldElsewhere(Entry entry, MinecraftServer server, ItemStack seen) {
        if (entry.holder == null || isSilent(entry, server)) return false;
        if (entry.holderKind == HolderKind.PLAYER || entry.holderKind == HolderKind.ENDER_CHEST) {
            ServerPlayer player = onlineHolder(entry, server);
            if (entry.holderKind == HolderKind.PLAYER) return D4CCorpseEvents.carriesToken(player, entry.token, seen);
            var ender = player.getEnderChestInventory();
            for (int i = 0; i < ender.getContainerSize(); i++) {
                ItemStack previous = ender.getItem(i);
                if (previous != seen && valid(previous) == entry) return true;
            }
            return false;
        }
        if (entry.dimension == null) return false;
        ServerLevel level = server.getLevel(entry.dimension);
        if (entry.holderKind == HolderKind.NPC) {
            return level.getEntity(entry.holder) instanceof LivingEntity npc && D4CNpcCustody.carries(npc, entry.token, seen);
        }
        if (entry.holderKind == HolderKind.CONTAINER) {
            return level == null || entry.pos == null || storage.confirms(level, entry.pos, entry.holder, entry.token);
        }
        if (entry.holderKind == HolderKind.ITEM_ENTITY || entry.holderKind == HolderKind.CLAIM_DROP) {
            UUID id = entry.holderKind == HolderKind.CLAIM_DROP ? entry.claimDrop : entry.holder;
            ItemStack there = id == null ? ItemStack.EMPTY : lyingIn(level.getEntity(id));
            return there != seen && entry.token.equals(there.get(D4CSaintCorpse.TOKEN.get()));
        }
        return false;
    }

    // An item frame is booked like an item on the ground.
    private static ItemStack lyingIn(@Nullable Entity entity) {
        if (entity == null || entity.isRemoved()) return ItemStack.EMPTY;
        return entity instanceof ItemEntity item ? item.getItem() : entity instanceof ItemFrame frame ? frame.getItem()
                : ItemStack.EMPTY;
    }

    void leftHolder(Entry entry, ServerPlayer player) {
        if (entry.holderKind == HolderKind.PLAYER && player.getUUID().equals(entry.holder) && !entry.pending) {
            // Some external inventories are not observable. Keep the quota until we see the transfer.
            entry.pending = true;
            place(entry, player.serverLevel(), player.blockPosition());
            changed();
        }
    }

    private void hold(Entry entry, HolderKind kind, @Nullable UUID holder, ServerLevel level, @Nullable BlockPos at) {
        entry.delivery = false;
        entry.holderKind = kind;
        entry.holder = holder;
        if (kind == HolderKind.PLAYER) entry.lastPlayer = holder;
        entry.claimDrop = null;
        entry.evidence = false;
        entry.pending = false;
        entry.verified = level.getGameTime();
        place(entry, level, at);
    }

    private void observe(Entry entry, ServerLevel level, @Nullable BlockPos at) {
        if (entry.pending || !Objects.equals(at, entry.pos) || !level.dimension().equals(entry.dimension)) {
            boolean confirmed = entry.pending;
            entry.pending = false;
            entry.verified = level.getGameTime();
            place(entry, level, at);
            if (confirmed) changed();
            else setDirty();
        }
    }

    private static void place(Entry entry, ServerLevel level, @Nullable BlockPos at) {
        entry.dimension = level.dimension();
        entry.pos = at == null ? null : at.immutable();
        entry.since = level.getGameTime();
    }

    // The storage observer supplies actual, server-observed slots.

    ItemStack sightInStorage(ItemStack stack, ServerLevel level, BlockPos pos, UUID container, boolean eligible) {
        if (recalled(stack)) return ItemStack.EMPTY;
        Verdict verdict = sight(stack, HolderKind.CONTAINER, container, level, pos);
        if (verdict == Verdict.REPLICA) return D4CCorpseEvents.replicaOf(stack);
        if (verdict == Verdict.WAITS) return stack;
        Entry e = valid(stack);
        boolean eligiblePart = eligible && D4CSaintCorpse.isPart(stack.getItem());
        if (e != null && e.evidence != eligiblePart) {
            e.evidence = eligiblePart;
            e.verified = level.getGameTime();
            changed();
        }
        return stack;
    }

    boolean matchesStorageStamp(UUID token, UUID container, ItemStack raw) {
        Entry e = valid(raw);
        return e != null && token.equals(e.token) && e.holderKind == HolderKind.CONTAINER && container.equals(e.holder);
    }

    void storageScanned(UUID container, Set<UUID> seen) {
        for (var part : instances.values()) {
            for (Entry e : part.values()) {
                if (e.holderKind == HolderKind.CONTAINER && container.equals(e.holder) && !seen.contains(e.token)
                        && (e.evidence || !e.pending)) {
                    e.evidence = false;
                    e.pending = true;
                    changed();
                }
            }
        }
    }

    void reconcileStorage(UUID container, Map<UUID, Runnable> tokenRemovals) {
        reconcilePairs(tokenRemovals, Map.of(), null);
    }

    void reconcilePlayer(ServerPlayer player, Map<UUID, Runnable> inventory, Map<UUID, Runnable> equipped) {
        reconcilePairs(inventory, equipped, player.getUUID());
    }

    private void reconcilePairs(Map<UUID, Runnable> ordinary, Map<UUID, Runnable> equipped, @Nullable UUID player) {
        for (var row : List.copyOf(pairs.entrySet())) {
            Item item = row.getKey();
            Pair pair = row.getValue();
            Entry original = instance(item, pair.original());
            Entry replacement = instance(item, pair.replacement());
            if (original == null || replacement == null || original.sealed || replacement.sealed) continue;
            int originalRank = rank(original, ordinary, equipped, player);
            int replacementRank = rank(replacement, ordinary, equipped, player);
            if (originalRank == 0 || replacementRank == 0) continue;
            Entry loser = originalRank >= replacementRank ? replacement : original;
            Runnable remove = equipped.getOrDefault(loser.token, ordinary.get(loser.token));
            retire(item, loser);
            if (remove != null) remove.run();
        }
    }

    private static int rank(Entry e, Map<UUID, Runnable> ordinary, Map<UUID, Runnable> equipped, @Nullable UUID player) {
        if (player != null && !player.equals(e.holder)) return 0;
        if (player != null && bodyState(e)) return 3;
        if (equipped.containsKey(e.token)) return 2;
        return ordinary.containsKey(e.token) ? 1 : 0;
    }

    boolean canSeal(ItemStack eyes, ServerLevel level) {
        if (!eyes.is(D4CAddon.SAINT_CORPSE_LEFT_EYE.get()) || eyes.has(D4CSaintCorpse.SEALED_STAND.get())) return false;
        if (!enforced(level.getServer())) return true;
        Entry e = valid(eyes);
        return e != null && !e.sealed && !paired(eyes.getItem(), e);
    }

    // Only a sealed copy of the current loose stack competes with it. An older copy cannot reach a grouped or absorbed eye.
    void noteConflictingSeal(ItemStack copy) {
        Item item = copy.getItem();
        if (!D4CSaintCorpse.isEye(item)) return;
        Entry e = instance(item, copy.get(D4CSaintCorpse.TOKEN.get()));
        if (e != null && !e.sealed && e.state == State.STACK && stackVersion(copy) == e.version) {
            e.eyeKnown = true;
            e.sealed = true;
            changed();
        }
    }

    void sealed(ItemStack eyes, StandWrittenOnDisc stand, ServerLevel level) {
        if (!eyes.is(D4CAddon.SAINT_CORPSE_LEFT_EYE.get())) return;
        Entry e = valid(eyes);
        if (e != null) {
            e.eyeKnown = true;
            e.sealed = true;
            e.sealPayload = encodeSeal(stand, level);
            e.version++;
            changed();
            stamp(eyes, e);
        }
    }

    static boolean untrackedEye(ServerPlayer player, ItemStack eye) {
        return !enforced(player.server) && D4CSaintCorpse.isEye(eye.getItem())
                && eye.getCount() == 1 && !eye.has(D4CSaintCorpse.TOKEN.get());
    }

    boolean releaseSeal(ServerPlayer player, ItemStack eye) {
        if (eye != player.getMainHandItem() && eye != player.getOffhandItem()
                || !D4CSaintCorpse.isEye(eye.getItem()) || !eye.has(D4CSaintCorpse.SEALED_STAND.get())
                || recalled(eye)) return false;
        Entry entry = valid(eye);
        if (entry == null) {
            if (!untrackedEye(player, eye)) return false;
        } else {
            if (!isOnlyHere(entry, eye, player) || !canConsumeSeal(entry, eye, player.serverLevel())) return false;
            clearSeal(entry);
            moveOriginal(entry, player, eye);
        }
        eye.remove(D4CSaintCorpse.SEALED_STAND.get());
        return true;
    }

    private static void clearSeal(Entry entry) {
        entry.sealed = false;
        entry.sealPayload = null;
    }

    private boolean canConsumeSeal(Entry entry, ItemStack eye, ServerLevel level) {
        // An unreadable seal can only be dissolved, never granted.
        var stand = eye.get(D4CSaintCorpse.SEALED_STAND.get());
        if (stand != null && !stand.isValid()) return entry.sealed;
        return sealMatches(entry, eye, level);
    }

    private static @Nullable Tag encodeSeal(StandWrittenOnDisc stand, ServerLevel level) {
        return StandWrittenOnDisc.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()), stand)
                .result().orElse(null);
    }

    private boolean sealMatches(Entry entry, ItemStack eye, ServerLevel level) {
        StandWrittenOnDisc stand = eye.get(D4CSaintCorpse.SEALED_STAND.get());
        if (stand == null) return !entry.sealed;
        return entry.sealed && entry.sealPayload != null && entry.sealPayload.equals(encodeSeal(stand, level));
    }

    private boolean paired(Item item, Entry e) {
        Pair pair = pairs.get(item);
        return pair != null && (e.token.equals(pair.original()) || e.token.equals(pair.replacement()));
    }

    // Removal and assembling target exact instances.

    public void cleared(ItemStack stack, ServerPlayer player) {
        Entry e = valid(stack);
        if (e == null || D4CCorpseEvents.carriesToken(player, e.token, ItemStack.EMPTY)) return;
        if (e.holderKind == HolderKind.PLAYER && player.getUUID().equals(e.holder)
                || !stillHeldElsewhere(e, player.server, stack)) retire(stack.getItem(), e);
    }

    void destroyed(ItemStack stack, UUID entity, MinecraftServer server) {
        Entry e = valid(stack);
        if (e != null && (e.holderKind == HolderKind.ITEM_ENTITY && entity.equals(e.holder) || entity.equals(e.claimDrop)
                || isSilent(e, server))) {
            retire(stack.getItem(), e);
        }
    }

    private void retire(Item item, Entry entry) {
        if (entry.spring != null || instances.get(item).remove(entry.token) == null) return;
        if (entry.state == State.ABSORBED && entry.holderKind == HolderKind.PLAYER && entry.holder != null) {
            removeLater(entry.holder, item);
        }
        Pair pair = pairs.get(item);
        if (pair != null && paired(item, entry)) {
            pairs.remove(item);
            Entry replacement = instance(item, pair.replacement());
            if (replacement != null) replacement.provisional = false;
        }
        changed();
    }

    public boolean release(Item item) {
        var list = instances(item);
        return list.size() == 1 && release(item, list.getFirst().token);
    }

    public boolean release(Item item, UUID token) {
        Entry e = instance(item, token);
        if (e == null || e.spring != null) return false;
        retire(item, e);
        return true;
    }

    // One known to be anywhere else too cannot be used here.
    private boolean isOnlyHere(Entry entry, ItemStack stack, ServerPlayer player) {
        return !D4CCorpseEvents.carriesToken(player, entry.token, stack) && !stillHeldElsewhere(entry, player.server, stack);
    }

    // SavedData is the authority for absorbed instances. The existing attachment is the part-ID view.

    private static boolean bodyState(Entry entry) { return entry.state == State.ABSORBED || entry.state == State.LOVE_TRAIN; }

    @Nullable
    Entry body(Item item, UUID player) {
        return instances(item).stream().filter(e -> bodyState(e) && player.equals(e.holder)).findFirst().orElse(null);
    }

    /** A creature brought back from a copy may still name parts that fell when it died. */
    void restoreNpcBody(LivingEntity npc) {
        var body = new LinkedHashSet<ResourceLocation>();
        instances.forEach((item, values) -> {
            for (Entry entry : values.values()) {
                if (entry.holderKind != HolderKind.NPC || !npc.getUUID().equals(entry.holder)) continue;
                if (entry.state != State.STACK || D4CNpcCustody.carries(npc, entry.token, ItemStack.EMPTY)) {
                    observe(entry, (ServerLevel) npc.level(), npc.blockPosition());
                }
                if (entry.state == State.ABSORBED) body.add(D4CSaintCorpse.id(item));
            }
        });
        var copied = D4CSaintCorpse.absorbed(npc);
        if (!body.equals(copied)) {
            for (var id : copied) {
                Item item = D4CSaintCorpse.part(id);
                if (item != null && !body.contains(id)) D4CNpcCustody.clearComponents(npc, item);
            }
            D4CSaintCorpse.setAbsorbed(npc, body);
        }
    }

    /** A player has another id from now on: what is booked to the former one is theirs. */
    void playerGoesOnAs(UUID former, UUID player) {
        for (var entries : instances.values()) {
            for (Entry entry : entries.values()) {
                if (former.equals(entry.holder)) entry.holder = player;
                if (former.equals(entry.lastPlayer)) entry.lastPlayer = player;
            }
        }
        for (var partsByPlayer : List.of(pendingRemovals, absorbedHistory)) {
            Set<ResourceLocation> parts = partsByPlayer.remove(former);
            if (parts != null) partsByPlayer.computeIfAbsent(player, ignored -> new LinkedHashSet<>()).addAll(parts);
        }
        if (interruptedTrains.remove(former)) interruptedTrains.add(player);
        changed();
    }

    boolean canAdoptBody(ServerPlayer player, Item item) {
        return !bodyWasTracked(player.getUUID(), item) && ordinaryUsed(item) < limit(item);
    }

    boolean bodyWasTracked(UUID player, Item item) {
        return absorbedHistory.getOrDefault(player, Set.of()).contains(D4CSaintCorpse.id(item));
    }

    void absorbEntry(Item item, Entry entry, LivingEntity holder) {
        moveOriginal(entry, holder, null);
        if (holder instanceof ServerPlayer) {
            absorbedHistory.computeIfAbsent(holder.getUUID(), ignored -> new LinkedHashSet<>()).add(D4CSaintCorpse.id(item));
        }
    }

    /** A part an NPC absorbed while uniqueness was off. It takes a free ordinary slot like any unmarked stack. */
    boolean adoptNpcBody(LivingEntity npc, Item item) {
        if (!D4CSaintCorpse.isPart(item) || springOnly(item) || body(item, npc.getUUID()) != null) return false;
        expire(npc.level().getGameTime());
        if (available(item, false, null) == null) return false;
        absorbEntry(item, create(item, State.ABSORBED), npc);
        return true;
    }

    void observeCompanion(LivingEntity companion) {
        var level = (ServerLevel) companion.level();
        for (var entries : instances.values()) {
            for (Entry entry : entries.values()) {
                if (entry.holderKind != HolderKind.NPC || !companion.getUUID().equals(entry.holder)) continue;
                if (entry.state == State.STACK && !D4CNpcCustody.carries(companion, entry.token, ItemStack.EMPTY)) {
                    if (!entry.pending) {
                        entry.pending = true;
                        changed();
                    }
                } else {
                    observe(entry, level, companion.blockPosition());
                }
            }
        }
    }

    void absorbed(ServerPlayer player, Set<Item> parts) {
        for (Item item : parts) {
            Entry existing = body(item, player.getUUID());
            if (existing != null) {
                if (existing.state != State.ABSORBED) absorbEntry(item, existing, player);
            } else if (canAdoptBody(player, item)) {
                absorbEntry(item, create(item, State.ABSORBED), player);
            }
        }
    }

    boolean absorbStack(ServerPlayer player, ItemStack stack) {
        return absorbStack(player, player, stack);
    }

    boolean absorbStack(ServerPlayer player, LivingEntity holder, ItemStack stack) {
        Entry entry = valid(stack);
        if (entry == null) return false;
        Runnable take = prepareAbsorption(player, holder, stack, entry);
        if (take == null) return false;
        if (entry.sealed && !D4CCorpseAwakenings.acceptSeal(player, holder, stack)) return false;
        take.run();
        return true;
    }

    // The Stand user takes one of each kind in the same server call. Even a first sight must wait for all of them.
    @Nullable
    Runnable prepareUnsealedAbsorption(ServerPlayer player, ItemStack stack) {
        if (recalled(stack)) return null;
        Entry entry = valid(stack);
        if (stack.has(D4CSaintCorpse.SEALED_STAND.get())
                && (entry == null ? !untrackedEye(player, stack) : !D4CSaintCorpse.isEye(stack.getItem()))) return null;
        if (entry != null) return prepareAbsorption(player, player, stack, entry);
        if (!enforced(player.server)) return () -> {};
        Item item = stack.getItem();
        if (stack.has(D4CSaintCorpse.TOKEN.get()) || stack.getCount() != 1 || body(item, player.getUUID()) != null) return null;
        Slot slot = available(item, false, player.server);
        if (slot == null) return null;
        return () -> {
            Entry adopted = allocate(slot, State.STACK);
            rememberEyes(item, adopted, stack);
            absorbEntry(item, adopted, player);
        };
    }

    @Nullable
    private Runnable prepareAbsorption(ServerPlayer player, LivingEntity holder, ItemStack stack, Entry entry) {
        if (!isOnlyHere(entry, stack, player)) return null;
        Item item = stack.getItem();
        if (!D4CSaintCorpse.isPart(item) || body(item, holder.getUUID()) != null
                || D4CSaintCorpse.isEye(item) && !canConsumeSeal(entry, stack, player.serverLevel())) return null;
        return () -> {
            if (D4CSaintCorpse.isEye(item)) clearSeal(entry);
            absorbEntry(item, entry, holder);
        };
    }

    // A seal still recorded on a body travels with its eye. Absorption normally consumes the seal.
    boolean restoreSeal(Entry entry, ItemStack stack, ServerLevel level) {
        if (!entry.sealed) return true;
        if (entry.sealPayload == null) return false;
        var stand = StandWrittenOnDisc.CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()),
                entry.sealPayload).result();
        stand.ifPresent(value -> stack.set(D4CSaintCorpse.SEALED_STAND.get(), value));
        return stand.isPresent();
    }

    ItemStack drawnOut(Item item, ServerLevel level, UUID owner, @Nullable ServerPlayer receiver, BlockPos at) {
        ItemStack stack = new ItemStack(item);
        Entry e = body(item, owner);
        // A part tracked while uniqueness was on leaves the body with its entry, even with uniqueness now off;
        // otherwise turning it back on would return the original to the body and demote this stack.
        if (!enforced(level.getServer()) && (e == null || e.state != State.ABSORBED)) return stack;
        if (e == null || e.state != State.ABSORBED || !restoreSeal(e, stack, level)) return ItemStack.EMPTY;
        e.state = State.STACK;
        e.version++;
        hold(e, receiver == null ? HolderKind.NONE : HolderKind.PLAYER, receiver == null ? null : receiver.getUUID(), level, at);
        changed();
        stamp(stack, e);
        return stack;
    }

    boolean dropAbsorbedOnDeath(ServerPlayer player, Item part) {
        Entry entry = body(part, player.getUUID());
        if (entry == null && enforced(player.server) && canAdoptBody(player, part)) {
            absorbed(player, Set.of(part));
            entry = body(part, player.getUUID());
        }
        if (entry == null && enforced(player.server)) return true;
        return entry != null && entry.state != State.ABSORBED
                || dropAtDeath(player, new ItemStack(part), entry);
    }

    boolean dropCarriedOnDeath(ServerPlayer player, ItemStack stack) {
        if (!mayUseStack(player, stack)) return true;
        return dropAtDeath(player, stack.copy(), valid(stack));
    }

    private boolean dropAtDeath(ServerPlayer player, ItemStack stack, @Nullable Entry entry) {
        return dropOriginal(player.serverLevel(), player.position(), stack, entry);
    }

    /**
     * Lets a part this body carries fall.
     *
     * @param at where it falls straight down
     * @param remove takes the stack out of its slot
     * @return false when nothing has changed
     */
    boolean dropCarried(LivingEntity body, ItemStack stack, net.minecraft.world.phys.Vec3 at, Runnable remove) {
        ServerLevel level = (ServerLevel) body.level();
        Entry entry = body instanceof ServerPlayer player
                ? mayUseStack(player, stack) ? valid(stack) : null
                : npcStack(body, stack);
        if (entry == null && enforced(level.getServer())
                || !dropStraight(level, at, stack.copy(), entry)) return false;
        remove.run();
        return true;
    }

    /** As {@link #dropOriginal}, without the toss of a death. */
    boolean dropStraight(ServerLevel level, net.minecraft.world.phys.Vec3 at, ItemStack stack, @Nullable Entry entry) {
        return dropOriginal(level, new ItemEntity(level, at.x, at.y, at.z, stack, 0.0D, 0.0D, 0.0D), entry);
    }

    boolean dropOriginal(ServerLevel level, net.minecraft.world.phys.Vec3 at, ItemStack stack, @Nullable Entry entry) {
        ItemEntity drop = new ItemEntity(level, at.x, at.y, at.z, stack);
        D4CCorpseEvents.scatterDeathDrop(drop);
        return dropOriginal(level, drop, entry);
    }

    private boolean dropOriginal(ServerLevel level, ItemEntity drop, @Nullable Entry entry) {
        ItemStack stack = drop.getItem();
        drop.setDefaultPickUpDelay();
        Entry before = entry == null ? null : Entry.load(entry.save());
        if (entry != null) {
            entry.state = State.STACK;
            entry.version++;
            hold(entry, HolderKind.ITEM_ENTITY, drop.getUUID(), level, drop.blockPosition());
            stamp(stack, entry);
            changed();
        }
        if (level.addFreshEntity(drop)) return true;
        // A death listener may have settled the trial while the drop was joining.
        if (recalled(stack)) return true;
        if (before != null) rollBack(stack.getItem(), entry, before);
        return false;
    }

    // Callers keep their reference after a failed handoff, so the registered object itself must roll back.
    private void rollBack(Item item, Entry entry, Entry before) {
        entry.restoreFrom(before);
        instances.get(item).put(entry.token, entry);
        changed();
    }

    boolean claimCarried(LivingEntity from, ItemStack stack, ServerPlayer to) {
        if (!D4CSaintCorpse.isCorpse(stack)) return false;
        boolean player = from instanceof ServerPlayer;
        Verdict verdict = sight(stack, player ? HolderKind.PLAYER : HolderKind.NONE, player ? from.getUUID() : null,
                (ServerLevel) from.level(), from.blockPosition());
        return verdict != Verdict.REPLICA && deliverClaim(stack.copyWithCount(1), valid(stack), to);
    }

    boolean claimAbsorbed(ServerPlayer from, Item item, ServerPlayer to) {
        Entry e = body(item, from.getUUID());
        if (e == null && enforced(from.server) && canAdoptBody(from, item)) {
            absorbed(from, Set.of(item));
            e = body(item, from.getUUID());
        }
        return (!enforced(from.server) || e != null && e.state == State.ABSORBED)
                && deliverClaim(new ItemStack(item), e, to);
    }

    boolean deliverClaim(ItemStack stack, @Nullable Entry entry, ServerPlayer to) {
        Item item = stack.getItem();
        Entry before = entry == null ? null : Entry.load(entry.save());
        ServerLevel level = to.serverLevel();
        // Claims have always supplied a token even with uniqueness disabled. A normal move reuses a
        // known entry, while an unrestricted first claim assigns a new token without applying quota.
        if (entry == null && !enforced(to.server)) {
            var stand = stack.get(D4CSaintCorpse.SEALED_STAND.get());
            Tag seal = null;
            if (stand != null && D4CSaintCorpse.isEye(item)) {
                // A first claim keeps the seal, but cannot give an obsolete copy a fresh token.
                if (!untrackedEye(to, stack)) return false;
                seal = encodeSeal(stand, level);
                if (seal == null) return false;
            }
            entry = create(item, State.STACK);
            if (seal != null) {
                entry.eyeKnown = true;
                entry.sealed = true;
                entry.sealPayload = seal;
            }
        }
        int slot = to.getInventory().getFreeSlot();
        if (entry != null) {
            entry.state = State.STACK;
            entry.version++;
            hold(entry, HolderKind.PLAYER, to.getUUID(), level, to.blockPosition());
            changed();
            stamp(stack, entry);
        }
        if (slot >= 0 && to.getInventory().add(slot, stack)) return true;
        ItemEntity drop = new ItemEntity(level, to.getX(), to.getY(), to.getZ(), stack);
        drop.setDefaultPickUpDelay();
        if (entry != null) {
            hold(entry, HolderKind.CLAIM_DROP, to.getUUID(), level, drop.blockPosition());
            entry.claimDrop = drop.getUUID();
            changed();
        }
        if (level.addFreshEntity(drop)) return true;
        // A death listener may have settled the trial while the drop was joining.
        if (recalled(stack)) return true;
        if (before != null) {
            rollBack(item, entry, before);
        } else if (entry != null) {
            retire(item, entry);
        }
        return false;
    }

    // The goods of Love Train (D4CCorpseLoan): while it runs, an original is booked to whoever lent it.

    /** The original of this kind in the player's body. One taken in before anybody looked is booked first, as by a scan. */
    @Nullable Entry bodyToLend(ServerPlayer player, Item part) {
        if (body(part, player.getUUID()) == null) absorbed(player, Set.of(part));
        Entry entry = body(part, player.getUUID());
        return entry != null && entry.state == State.ABSORBED ? entry : null;
    }

    /** The original this stack of the holder's is, or null for a copy. */
    @Nullable Entry stackToLend(LivingEntity holder, ItemStack stack) {
        HolderKind kind = holder instanceof ServerPlayer ? HolderKind.PLAYER : HolderKind.NPC;
        return recalled(stack) || sight(stack, kind, holder.getUUID(), (ServerLevel) holder.level(), holder.blockPosition())
                == Verdict.REPLICA ? null : valid(stack);
    }

    void lend(Entry entry, LivingEntity lender) {
        entry.state = State.LOVE_TRAIN;
        entry.version++;
        hold(entry, lender instanceof ServerPlayer ? HolderKind.PLAYER : HolderKind.NONE, lender.getUUID(),
                (ServerLevel) lender.level(), lender.blockPosition());
        changed();
    }

    /** What this lender lent of that kind, or null when it has been called back or let go since. */
    @Nullable Entry lent(Item part, UUID lender) {
        return instances(part).stream().filter(entry -> entry.state == State.LOVE_TRAIN && lender.equals(entry.holder))
                .findFirst().orElse(null);
    }

    void removeLater(UUID owner, Item part) {
        pendingRemovals.computeIfAbsent(owner, key -> new LinkedHashSet<>()).add(D4CSaintCorpse.id(part));
        changed();
    }

    Set<ResourceLocation> takePendingRemovals(UUID owner) {
        Set<ResourceLocation> removed = pendingRemovals.remove(owner);
        if (removed != null) changed();
        return removed != null ? removed : Set.of();
    }

    Set<ResourceLocation> pendingRemovals(UUID owner) { return pendingRemovals.getOrDefault(owner, Set.of()); }

    void recordLootedPalm(BlockPos center) {
        if (lootedPalms.add(ChunkPos.asLong(center))) {
            changed();
        }
    }

    boolean palmLooted(long start) {
        return lootedPalms.contains(start);
    }

    void recordFinderPalm(ServerLevel level, BlockPos pos) {
        CompoundTag palm = new CompoundTag();
        palm.putString("Dimension", level.dimension().location().toString());
        palm.putLong("Pos", pos.asLong());
        finderPalms.add(palm);
        while (finderPalms.size() > FINDER_PALM_LIMIT) finderPalms.remove(0);
        changed();
    }

    @Nullable
    BlockPos findFinderPalm(ServerLevel level, Predicate<BlockPos> matches) {
        String dimension = level.dimension().location().toString();
        for (CompoundTag palm : finderPalms) {
            BlockPos at = BlockPos.of(palm.getLong("Pos"));
            if (dimension.equals(palm.getString("Dimension")) && matches.test(at)) return at;
        }
        return null;
    }

    List<Entry> knownInstances() {
        return instances.values().stream().flatMap(values -> values.values().stream())
                .filter(e -> e.state != State.UNASSIGNED && e.state != State.RESERVED && e.pos != null && e.dimension != null)
                .toList();
    }

    /** Compatibility view for callers that use part IDs to recover a location. */
    Map<ResourceLocation, Entry> knownPlaces() {
        Map<ResourceLocation, Entry> view = new LinkedHashMap<>();
        for (Item part : D4CSaintCorpse.parts()) {
            Entry e = entry(part);
            if (e.pos != null && e.dimension != null && e.state != State.RESERVED) view.put(D4CSaintCorpse.id(part), e);
        }
        return view;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putUUID("WorldId", worldId);
        ListTag trains = new ListTag();
        interruptedTrains.forEach(id -> trains.add(net.minecraft.nbt.NbtUtils.createUUID(id)));
        tag.put("InterruptedTrains", trains);
        tag.putLong("Revision", revision);
        ListTag rows = new ListTag();
        instances.forEach((item, values) -> values.values().forEach(e -> {
            CompoundTag row = e.save();
            row.putString("Item", D4CSaintCorpse.id(item).toString());
            rows.add(row);
        }));
        tag.put("Instances", rows);
        CompoundTag quota = new CompoundTag();
        limits.forEach((item, cap) -> quota.putInt(D4CSaintCorpse.id(item).toString(), cap));
        tag.put("Limits", quota);
        CompoundTag editors = new CompoundTag();
        limitEditors.forEach((item, editor) -> editors.putString(D4CSaintCorpse.id(item).toString(), editor));
        tag.put("LimitEditors", editors);
        CompoundTag pairing = new CompoundTag();
        pairs.forEach((item, pair) -> {
            CompoundTag row = new CompoundTag();
            row.putUUID("Original", pair.original());
            row.putUUID("Replacement", pair.replacement());
            pairing.put(D4CSaintCorpse.id(item).toString(), row);
        });
        tag.put("Pairs", pairing);
        tag.put("Storages", storage.save());
        tag.put("PendingRemovals", savePartsByPlayer(pendingRemovals));
        tag.put("AbsorbedHistory", savePartsByPlayer(absorbedHistory));
        ListTag palms = new ListTag();
        palms.addAll(finderPalms);
        tag.put("FinderPalms", palms);
        tag.putLongArray("LootedPalms", lootedPalms.toLongArray());
        return tag;
    }

    private static CompoundTag savePartsByPlayer(Map<UUID, Set<ResourceLocation>> lookup) {
        CompoundTag tag = new CompoundTag();
        lookup.forEach((owner, ids) -> {
            ListTag list = new ListTag();
            ids.forEach(id -> list.add(StringTag.valueOf(id.toString())));
            tag.put(owner.toString(), list);
        });
        return tag;
    }

    private static void loadPartsByPlayer(CompoundTag tag, Map<UUID, Set<ResourceLocation>> lookup) {
        for (String owner : tag.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(owner);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            Set<ResourceLocation> parts = new LinkedHashSet<>();
            ListTag list = tag.getList(owner, Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                ResourceLocation part = ResourceLocation.tryParse(list.getString(i));
                if (part != null && D4CSaintCorpse.part(part) != null) parts.add(part);
            }
            if (!parts.isEmpty()) lookup.put(id, parts);
        }
    }

    private static @Nullable UUID readUuid(CompoundTag tag, String key) {
        return tag.hasUUID(key) ? tag.getUUID(key) : null;
    }

    static D4CCorpseRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        D4CCorpseRegistry registry = new D4CCorpseRegistry();
        if (tag.hasUUID("WorldId")) registry.worldId = tag.getUUID("WorldId");
        registry.revision = tag.getLong("Revision");
        for (Tag id : tag.getList("InterruptedTrains", Tag.TAG_INT_ARRAY)) {
            registry.interruptedTrains.add(net.minecraft.nbt.NbtUtils.loadUUID(id));
        }
        loadPartsByPlayer(tag.getCompound("PendingRemovals"), registry.pendingRemovals);
        loadPartsByPlayer(tag.getCompound("AbsorbedHistory"), registry.absorbedHistory);
        CompoundTag limits = tag.getCompound("Limits");
        CompoundTag editors = tag.getCompound("LimitEditors");
        for (Item item : D4CSaintCorpse.parts()) {
            String id = D4CSaintCorpse.id(item).toString();
            if (limits.contains(id)) registry.limits.put(item, net.minecraft.util.Mth.clamp(limits.getInt(id), 0, 64));
            if (editors.contains(id)) registry.limitEditors.put(item, editors.getString(id));
        }
        if (tag.contains("Instances", Tag.TAG_LIST)) {
            ListTag records = tag.getList("Instances", Tag.TAG_COMPOUND);
            for (int i = 0; i < records.size(); i++) {
                CompoundTag row = records.getCompound(i);
                ResourceLocation id = ResourceLocation.tryParse(row.getString("Item"));
                if (id != null) registry.restore(BuiltInRegistries.ITEM.get(id), row);
            }
        } else {
            CompoundTag legacy = tag.getCompound("Parts");
            for (Item item : D4CSaintCorpse.parts()) {
                registry.restore(item, legacy.getCompound(D4CSaintCorpse.id(item).toString()));
            }
        }
        CompoundTag pairing = tag.getCompound("Pairs");
        for (Item part : D4CSaintCorpse.parts()) {
            CompoundTag row = pairing.getCompound(D4CSaintCorpse.id(part).toString());
            UUID original = readUuid(row, "Original");
            UUID replacement = readUuid(row, "Replacement");
            if (registry.instance(part, original) != null && registry.instance(part, replacement) != null) {
                registry.pairs.put(part, new Pair(original, replacement));
            } else {
                registry.instances(part).forEach(e -> e.provisional = false);
            }
        }
        registry.springChanges = !registry.interruptedTrains.isEmpty()
                || registry.instances.values().stream().flatMap(rows -> rows.values().stream())
                        .anyMatch(entry -> entry.recalledThrough >= 0);
        registry.storage.load(tag.getCompound("Storages"));
        for (long start : tag.getLongArray("LootedPalms")) registry.lootedPalms.add(start);
        ListTag palms = tag.getList("FinderPalms", Tag.TAG_COMPOUND);
        for (int i = 0; i < palms.size(); i++) registry.finderPalms.add(palms.getCompound(i));
        return registry;
    }

    // Until R778 there was a joined corpse and a joined pair of eyes. An original bound in one is free to be found again.
    private static final Set<String> BOUND_IN_DELETED_ITEM = Set.of("IN_COMPLETE", "IN_EYE_BUNDLE");

    private void restore(Item item, CompoundTag row) {
        if (!instances.containsKey(item) || BOUND_IN_DELETED_ITEM.contains(row.getString("State"))) return;
        Entry entry = Entry.load(row);
        if (entry.state == State.UNASSIGNED) return;
        if (entry.token == null) entry.token = UUID.randomUUID();
        instances.get(item).putIfAbsent(entry.token, entry);
        if (entry.state == State.ABSORBED && entry.holderKind == HolderKind.PLAYER && entry.holder != null) {
            absorbedHistory.computeIfAbsent(entry.holder, ignored -> new LinkedHashSet<>()).add(D4CSaintCorpse.id(item));
        }
    }

    D4CCorpseRegistry roundTrip(HolderLookup.Provider registries) {
        return load(save(new CompoundTag(), registries), registries);
    }
}
