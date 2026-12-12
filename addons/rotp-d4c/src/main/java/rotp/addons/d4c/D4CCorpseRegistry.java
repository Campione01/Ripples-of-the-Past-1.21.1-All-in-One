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

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.core.mechanics.standdisc.StandWrittenOnDisc;

/** Authority for issued parts across all dimensions of a save. Server-thread only. */
public final class D4CCorpseRegistry extends SavedData {
    static final String NAME = "rotp_d4c_saint_corpse";

    public enum State { UNASSIGNED, STACK, IN_COMPLETE, IN_EYE_BUNDLE, ABSORBED, LOVE_TRAIN, RESERVED }
    public enum HolderKind { NONE, PLAYER, ITEM_ENTITY, CLAIM_DROP, CONTAINER, ENDER_CHEST }
    public enum Verdict { REAL, ADOPTED, REPLICA, NOT_ENFORCED }

    public static final class Entry {
        State state = State.UNASSIGNED;
        @Nullable UUID token;
        HolderKind holderKind = HolderKind.NONE;
        @Nullable UUID holder;
        @Nullable UUID claimDrop;
        @Nullable ResourceKey<Level> dimension;
        @Nullable BlockPos pos;
        @Nullable UUID group;
        long since;
        long verified = -1;
        int version;
        boolean provisional;
        boolean evidence;
        boolean pending;
        boolean eyeKnown;
        boolean sealed;
        @Nullable Tag sealPayload;

        public State state() { return state; }
        public @Nullable UUID holder() { return holder; }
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
        public boolean forgottenEligible() { return state == State.STACK && evidence && storedEvidence() && !provisional && !sealed; }
        public boolean sealed() { return sealed; }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("State", state.name());
            if (token != null) tag.putUUID("Token", token);
            tag.putString("HolderKind", holderKind.name());
            if (holder != null) tag.putUUID("Holder", holder);
            if (claimDrop != null) tag.putUUID("ClaimDrop", claimDrop);
            if (group != null) tag.putUUID("Group", group);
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
            return tag;
        }

        static Entry load(CompoundTag tag) {
            Entry entry = new Entry();
            try {
                entry.state = State.valueOf(tag.getString("State"));
                entry.holderKind = HolderKind.valueOf(tag.getString("HolderKind"));
            } catch (IllegalArgumentException unknown) {
                return entry;
            }
            entry.token = readUuid(tag, "Token");
            entry.holder = readUuid(tag, "Holder");
            entry.claimDrop = readUuid(tag, "ClaimDrop");
            entry.group = readUuid(tag, "Group");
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
            return entry;
        }
    }

    private record Pair(UUID original, UUID replacement) {}
    private record Slot(Item item, @Nullable Entry original) {}

    private static volatile boolean testEnforcement;
    private final Map<Item, LinkedHashMap<UUID, Entry>> instances = new LinkedHashMap<>();
    private final Map<Item, Pair> pairs = new HashMap<>();
    private final Map<Item, Integer> limits = new HashMap<>();
    private final Map<Item, String> limitEditors = new HashMap<>();
    private final Map<UUID, Set<ResourceLocation>> pendingRemovals = new HashMap<>();
    private final Map<UUID, Set<ResourceLocation>> absorbedHistory = new HashMap<>();
    private final D4CCorpseStorage storage = new D4CCorpseStorage(this);
    private final List<CompoundTag> finderPalms = new ArrayList<>();
    private static final int FINDER_PALM_LIMIT = 64;
    private UUID worldId = UUID.randomUUID();
    private long revision;

    private D4CCorpseRegistry() {
        D4CSaintCorpse.parts().forEach(part -> instances.put(part, new LinkedHashMap<>()));
        instances.put(D4CAddon.COMPLETE_SAINT_CORPSE.get(), new LinkedHashMap<>());
        instances.put(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get(), new LinkedHashMap<>());
    }

    public static D4CCorpseRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(D4CCorpseRegistry::new, D4CCorpseRegistry::load, null), NAME);
    }

    public static boolean enforced(@Nullable MinecraftServer server) {
        return server != null && D4CConfig.corpseUniqueness()
                && (!(server instanceof GameTestServer) || testEnforcement);
    }

    static void setTestEnforcement(boolean on) { testEnforcement = on; }

    void resetForTest() {
        instances.values().forEach(Map::clear);
        pairs.clear();
        limits.clear();
        limitEditors.clear();
        absorbedHistory.clear();
        pendingRemovals.clear();
        storage.clear();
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

    public Entry completeEntry() { return entry(D4CAddon.COMPLETE_SAINT_CORPSE.get()); }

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
        if (ordinaryUsed(item) < limit(item)) return new Slot(item, null);
        if (!allowForgotten || limit(item) == 0 || server == null || pairs.containsKey(item)) return null;
        Entry original = instances(item).stream().filter(e -> eligible(item, e, server))
                .min(Comparator.comparingLong(Entry::lastVerified).thenComparing(Entry::token)).orElse(null);
        return original == null ? null : new Slot(item, original);
    }

    private boolean eligible(Item item, Entry entry, MinecraftServer server) {
        if (!entry.forgottenEligible() || entry.group != null || entry.dimension == null || entry.pos == null
                || D4CSaintCorpse.isEye(item) && (!entry.eyeKnown || entry.sealed)) return false;
        ServerLevel level = server.getLevel(entry.dimension);
        return level != null && storage.confirmsReplacement(level, entry.pos, entry.holder, entry.token);
    }

    public boolean mayIssue(Item item, boolean allowForgotten, MinecraftServer server) {
        if (!enforced(server)) return D4CSaintCorpse.isPart(item) || D4CSaintCorpse.isComplete(item);
        expire(server.overworld().getGameTime());
        if (D4CSaintCorpse.isComplete(item)) {
            return D4CSaintCorpse.parts().stream().allMatch(part -> available(part, false, server) != null);
        }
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
        if (!D4CSaintCorpse.isCorpse(stack) || D4CSaintCorpse.isEyeBundle(stack.getItem())
                || stack.getCount() != 1 || stack.has(D4CSaintCorpse.TOKEN.get())
                || stack.has(D4CSaintCorpse.SEALED_STAND.get())) return false;
        Item item = stack.getItem();
        if (!mayIssue(item, allowForgotten, level.getServer())) return false;
        Entry entry;
        if (D4CSaintCorpse.isComplete(item)) {
            entry = create(item, State.STACK);
            for (Item part : D4CSaintCorpse.parts()) {
                Entry child = create(part, State.IN_COMPLETE);
                child.group = entry.token;
                child.eyeKnown = D4CSaintCorpse.isEye(part);
            }
        } else {
            Slot slot = available(item, allowForgotten, level.getServer());
            if (slot == null) return false;
            entry = allocate(slot, State.STACK);
        }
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
        return D4CSaintCorpse.parts().stream().filter(item -> available(item, true, level.getServer()) != null).toList();
    }

    ItemStack issueRandom(ServerLevel level, @Nullable BlockPos at, RandomSource random) {
        List<Item> free = discoverable(level);
        if (free.isEmpty()) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(free.get(random.nextInt(free.size())));
        return issueStack(stack, true, HolderKind.NONE, null, level, at) ? stack : ItemStack.EMPTY;
    }

    ItemStack issueArchaeology(Item item, ServerLevel level, BlockPos at) {
        ItemStack stack = new ItemStack(item);
        return issueStack(stack, false, HolderKind.NONE, null, level, at) ? stack : ItemStack.EMPTY;
    }

    boolean reserve(ServerPlayer player, Item part) {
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
        if (e == null || stack.getCount() != 1 || e.state != State.STACK || stackVersion(stack) != e.version) return null;
        if (isWrapper(stack.getItem()) && (stack.has(D4CSaintCorpse.SEALED_STAND.get())
                || groupedChildren(stack.getItem(), e).isEmpty())) return null;
        return e;
    }

    boolean activeStack(ItemStack stack) { return valid(stack) != null; }

    boolean mayUseStack(ServerPlayer player, ItemStack stack) {
        return !enforced(player.server) || sight(stack, HolderKind.PLAYER, player.getUUID(),
                player.serverLevel(), player.blockPosition()) != Verdict.REPLICA;
    }

    boolean moveWithinSlots(ServerPlayer player, ItemStack stack) {
        if (stack.has(D4CSaintCorpse.TOKEN.get())) {
            Entry entry = valid(stack);
            if (entry == null || !craftInputIsAvailable(entry, stack, player, player.serverLevel(),
                    player.blockPosition())) return false;
        }
        return mayUseStack(player, stack);
    }

    Verdict sight(ItemStack stack, HolderKind kind, @Nullable UUID holder, ServerLevel level, @Nullable BlockPos at) {
        if (!enforced(level.getServer()) || !D4CSaintCorpse.isCorpse(stack)) return Verdict.NOT_ENFORCED;
        if (stack.get(D4CSaintCorpse.TOKEN.get()) == null) {
            if (isWrapper(stack.getItem())) return Verdict.REPLICA;
            return issueStack(stack, false, kind, holder, level, at) ? Verdict.ADOPTED : Verdict.REPLICA;
        }
        Entry e = valid(stack);
        if (e == null) {
            Entry known = instance(stack.getItem(), stack.get(D4CSaintCorpse.TOKEN.get()));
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

    private boolean stillHeldElsewhere(Entry entry, MinecraftServer server, ItemStack seen) {
        if (entry.holder == null) return false;
        if (entry.holderKind == HolderKind.PLAYER || entry.holderKind == HolderKind.ENDER_CHEST) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.holder);
            if (player == null && entry.dimension != null) {
                ServerLevel knownLevel = server.getLevel(entry.dimension);
                if (knownLevel != null) {
                    player = knownLevel.players().stream().filter(p -> entry.holder.equals(p.getUUID())).findFirst().orElse(null);
                }
            }
            if (player == null) return true;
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
        if (entry.holderKind == HolderKind.CONTAINER) {
            return level == null || entry.pos == null || storage.confirms(level, entry.pos, entry.holder, entry.token);
        }
        if (entry.holderKind == HolderKind.ITEM_ENTITY || entry.holderKind == HolderKind.CLAIM_DROP) {
            UUID id = entry.holderKind == HolderKind.CLAIM_DROP ? entry.claimDrop : entry.holder;
            Entity entity = level == null || id == null ? null : level.getEntity(id);
            if (level == null || entry.pos != null && !level.hasChunkAt(entry.pos)) return true;
            return entity instanceof ItemEntity item && !item.isRemoved() && item.getItem() != seen
                    && entry.token.equals(item.getItem().get(D4CSaintCorpse.TOKEN.get()));
        }
        return false;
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
        entry.holderKind = kind;
        entry.holder = holder;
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
        Verdict verdict = sight(stack, HolderKind.CONTAINER, container, level, pos);
        if (verdict == Verdict.REPLICA) return D4CCorpseEvents.replicaOf(stack);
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

    void noteConflictingSeal(Item item, UUID token) {
        if (!D4CSaintCorpse.isEye(item)) return;
        Entry e = instance(item, token);
        if (e != null && !e.sealed) {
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

    void destroyed(ItemStack stack, UUID entity) {
        Entry e = valid(stack);
        if (e != null && (e.holderKind == HolderKind.ITEM_ENTITY && entity.equals(e.holder) || entity.equals(e.claimDrop))) {
            retire(stack.getItem(), e);
        }
    }

    private void retire(Item item, Entry entry) {
        if (instances.get(item).remove(entry.token) == null) return;
        if (isWrapper(item)) {
            for (Item part : wrappedKinds(item)) {
                for (Entry child : instances(part)) if (entry.token.equals(child.group)) retire(part, child);
            }
        }
        if (entry.state == State.ABSORBED && entry.holder != null) removeLater(entry.holder, item);
        Pair pair = pairs.get(item);
        if (pair != null && paired(item, entry)) {
            pairs.remove(item);
            Entry replacement = instance(item, pair.replacement());
            if (replacement != null) replacement.provisional = false;
        }
        changed();
    }

    public boolean release(Item item) {
        var list = instances(item).stream().filter(e -> !grouped(e.state)).toList();
        return list.size() == 1 && release(item, list.getFirst().token);
    }

    public boolean release(Item item, UUID token) {
        Entry e = instance(item, token);
        if (e == null || grouped(e.state)) return false;
        retire(item, e);
        return true;
    }

    static boolean isWrapper(Item item) {
        return D4CSaintCorpse.isComplete(item) || D4CSaintCorpse.isEyeBundle(item);
    }

    private static List<Item> eyes() {
        return List.of(D4CAddon.SAINT_CORPSE_LEFT_EYE.get(), D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
    }

    static List<Item> wrappedKinds(Item item) {
        return D4CSaintCorpse.isComplete(item) ? D4CSaintCorpse.parts() : eyes();
    }

    private static boolean grouped(State state) {
        return state == State.IN_COMPLETE || state == State.IN_EYE_BUNDLE;
    }

    @Nullable Entry custody(Entry entry) {
        return switch (entry.state) {
            case IN_COMPLETE -> instance(D4CAddon.COMPLETE_SAINT_CORPSE.get(), entry.group);
            case IN_EYE_BUNDLE -> instance(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get(), entry.group);
            default -> entry;
        };
    }

    private static State wrappedState(Item wrapper) {
        return D4CSaintCorpse.isComplete(wrapper) ? State.IN_COMPLETE : State.IN_EYE_BUNDLE;
    }

    private Map<Item, Entry> groupedChildren(Item wrapper, Entry parent) {
        Map<Item, Entry> children = new LinkedHashMap<>();
        State state = wrappedState(wrapper);
        for (Item kind : wrappedKinds(wrapper)) {
            for (Entry child : instances(kind)) {
                if (!parent.token.equals(child.group)) continue;
                if (child.state != state || child.sealed || paired(kind, child)
                        || children.putIfAbsent(kind, child) != null) return Map.of();
            }
            if (!children.containsKey(kind)) return Map.of();
        }
        return children;
    }

    public boolean canAssemble(List<ItemStack> ingredients) {
        return craftChildren(D4CAddon.COMPLETE_SAINT_CORPSE.get(), ingredients, true) != null;
    }

    public boolean canCombineEyes(List<ItemStack> ingredients) {
        return craftChildren(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get(), ingredients, true) != null;
    }

    @Nullable
    Map<Item, Entry> craftChildren(Item result, List<ItemStack> ingredients, boolean enforce) {
        if (ingredients.size() != (D4CSaintCorpse.isComplete(result) ? 9 : 2)) return null;
        Map<Item, Entry> children = new LinkedHashMap<>();
        for (ItemStack stack : ingredients) {
            Item item = stack.getItem();
            if (stack.getCount() != 1 || stack.has(D4CSaintCorpse.SEALED_STAND.get())) return null;
            Entry known = valid(stack);
            if (known == null && (enforce || stack.has(D4CSaintCorpse.TOKEN.get()))) return null;
            if (D4CSaintCorpse.isEyeBundle(item) && D4CSaintCorpse.isComplete(result)) {
                Map<Item, Entry> fromBundle = known == null ? Map.of() : groupedChildren(item, known);
                for (Item eye : eyes()) {
                    if (children.containsKey(eye)) return null;
                    children.put(eye, fromBundle.get(eye));
                }
            } else {
                if (!wrappedKinds(result).contains(item) || D4CSaintCorpse.isComplete(result) && D4CSaintCorpse.isEye(item)
                        || children.containsKey(item) || known != null && (known.sealed || paired(item, known))) return null;
                children.put(item, known);
            }
        }
        return children.keySet().containsAll(wrappedKinds(result)) ? children : null;
    }

    record Assembly(ItemStack result, Entry wrapper, @Nullable Entry usedBundle, Map<Item, Entry> childrenBefore) {}

    @Nullable
    Assembly assemble(List<ItemStack> ingredients, ItemStack result, @Nullable ServerPlayer player,
            ServerLevel level, BlockPos pos) {
        Item item = result.getItem();
        if (!isWrapper(item) || result.getCount() != 1 || result.has(D4CSaintCorpse.TOKEN.get())
                || result.has(D4CSaintCorpse.VERSION.get()) || result.has(D4CSaintCorpse.SEALED_STAND.get())) return null;
        Map<Item, Entry> children = craftChildren(item, ingredients, enforced(level.getServer()));
        if (children == null) return null;

        Entry usedBundle = null;
        for (ItemStack stack : ingredients) {
            Entry known = valid(stack);
            if (known != null && !craftInputIsAvailable(known, stack, player, level, pos)) return null;
            if (D4CSaintCorpse.isEyeBundle(stack.getItem())) {
                usedBundle = known;
            }
        }
        Map<Item, Entry> previous = new LinkedHashMap<>();
        Entry wrapper = create(item, State.STACK);
        hold(wrapper, player == null ? HolderKind.NONE : HolderKind.PLAYER, player == null ? null : player.getUUID(),
                level, pos);
        for (var member : children.entrySet()) {
            Item kind = member.getKey();
            Entry child = member.getValue();
            previous.put(kind, child == null ? null : Entry.load(child.save()));
            if (child == null) child = create(kind, wrappedState(item));
            else child.version++;
            child.state = wrappedState(item);
            child.group = wrapper.token;
            child.holder = null;
            child.claimDrop = null;
            child.holderKind = HolderKind.NONE;
            child.dimension = null;
            child.pos = null;
            child.evidence = false;
            child.pending = false;
            child.eyeKnown = D4CSaintCorpse.isEye(kind);
        }
        if (usedBundle != null) instances.get(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get()).remove(usedBundle.token);
        changed();
        stamp(result, wrapper);
        return new Assembly(result, wrapper, usedBundle, previous);
    }

    private boolean craftInputIsAvailable(Entry entry, ItemStack stack, @Nullable ServerPlayer player,
            ServerLevel level, BlockPos pos) {
        if (player != null && D4CCorpseEvents.carriesToken(player, entry.token, stack)) return false;
        return !stillHeldElsewhere(entry, level.getServer(), stack)
                || player == null && entry.holderKind == HolderKind.CONTAINER
                    && level.dimension().equals(entry.dimension) && pos.equals(entry.pos)
                    && storage.holdsCraftInput(level, pos, entry.holder, stack);
    }

    void rollbackAssembly(Assembly assembly) {
        ItemStack result = assembly.result();
        Item item = result.getItem();
        Entry wrapper = assembly.wrapper();
        for (var member : assembly.childrenBefore().entrySet()) {
            Item kind = member.getKey();
            instances.get(kind).values().removeIf(child -> wrapper.token.equals(child.group));
            Entry prior = member.getValue();
            if (prior != null) instances.get(kind).put(prior.token, prior);
        }
        instances.get(item).remove(wrapper.token);
        if (assembly.usedBundle() != null) {
            Entry bundle = assembly.usedBundle();
            instances.get(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get()).put(bundle.token, bundle);
        }
        result.remove(D4CSaintCorpse.TOKEN.get());
        result.remove(D4CSaintCorpse.VERSION.get());
        changed();
    }

    public boolean craftedByMachine(RecipeInput input, ItemStack result, ServerLevel level, BlockPos pos) {
        return assemble(D4CCorpseAssembly.ingredients(input), result, null, level, pos) != null;
    }

    public boolean splitEyes(ServerPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!D4CSaintCorpse.isEyeBundle(stack.getItem()) || stack.getCount() != 1
                || stack.has(D4CSaintCorpse.SEALED_STAND.get())) return false;
        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        Entry wrapper = valid(stack);
        if (wrapper == null && (enforced(player.server) || stack.has(D4CSaintCorpse.TOKEN.get()))
                || wrapper != null && !craftInputIsAvailable(wrapper, stack, player, level, pos)) return false;

        Item leftKind = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
        Item rightKind = D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
        ItemStack left = new ItemStack(leftKind);
        ItemStack right = new ItemStack(rightKind);

        int slot = player.getInventory().getFreeSlot();
        ItemEntity overflow = slot >= 0 ? null : new ItemEntity(level, player.getX(), player.getY(), player.getZ(), right);
        if (overflow != null) overflow.setDefaultPickUpDelay();
        Map<Item, Entry> children = wrapper == null ? Map.of() : groupedChildren(stack.getItem(), wrapper);
        Entry leftEntry = children.get(leftKind);
        Entry rightEntry = children.get(rightKind);
        if (wrapper != null && (leftEntry == null || rightEntry == null)) return false;

        if (wrapper != null) {
            Entry leftBefore = Entry.load(leftEntry.save());
            Entry rightBefore = Entry.load(rightEntry.save());
            instances.get(stack.getItem()).remove(wrapper.token);
            unpackPart(leftEntry, left, HolderKind.PLAYER, player.getUUID(), level, pos);
            unpackPart(rightEntry, right, overflow == null ? HolderKind.PLAYER : HolderKind.ITEM_ENTITY,
                    overflow == null ? player.getUUID() : overflow.getUUID(), level, pos);
            changed();
            if (overflow != null && !level.addFreshEntity(overflow)) {
                instances.get(stack.getItem()).put(wrapper.token, wrapper);
                instances.get(leftKind).put(leftBefore.token, leftBefore);
                instances.get(rightKind).put(rightBefore.token, rightBefore);
                changed();
                return false;
            }
        } else if (overflow != null && !level.addFreshEntity(overflow)) {
            return false;
        }

        player.setItemInHand(hand, left);
        if (slot >= 0) player.getInventory().setItem(slot, right);
        return true;
    }

    /** Moves the identities already inside a carried composite into its empty anatomical slots. */
    Map<Item, ItemStack> unbundleForSlots(ServerPlayer player, ItemStack stack) {
        Item wrapper = stack.getItem();
        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        Entry parent = valid(stack);
        if (stack.getCount() != 1 || stack.has(D4CSaintCorpse.SEALED_STAND.get())
                || parent == null && (enforced(player.server) || stack.has(D4CSaintCorpse.TOKEN.get()))
                || parent != null && !craftInputIsAvailable(parent, stack, player, level, pos)) {
            return Map.of();
        }
        Map<Item, Entry> children = parent == null ? Map.of() : groupedChildren(wrapper, parent);
        Map<Item, ItemStack> result = new LinkedHashMap<>();
        for (Item part : wrappedKinds(wrapper)) {
            ItemStack output = new ItemStack(part);
            if (parent != null) unpackPart(children.get(part), output, HolderKind.PLAYER, player.getUUID(), level, pos);
            result.put(part, output);
        }
        if (parent != null) retire(wrapper, parent);
        return result;
    }

    private void unpackPart(Entry entry, ItemStack output, HolderKind kind, UUID holder, ServerLevel level, BlockPos pos) {
        entry.state = State.STACK;
        entry.group = null;
        entry.version++;
        hold(entry, kind, holder, level, pos);
        stamp(output, entry);
    }

    // SavedData is the authority for absorbed instances. The existing attachment is the part-ID view.

    private static boolean bodyState(Entry entry) { return entry.state == State.ABSORBED || entry.state == State.LOVE_TRAIN; }

    @Nullable
    Entry body(Item item, UUID player) {
        return instances(item).stream().filter(e -> bodyState(e) && player.equals(e.holder)).findFirst().orElse(null);
    }

    boolean canAdoptBody(ServerPlayer player, Item item) {
        return !bodyWasTracked(player.getUUID(), item) && ordinaryUsed(item) < limit(item);
    }

    boolean bodyWasTracked(UUID player, Item item) {
        return absorbedHistory.getOrDefault(player, Set.of()).contains(D4CSaintCorpse.id(item));
    }

    private void absorbEntry(Item item, Entry entry, ServerPlayer player) {
        entry.state = State.ABSORBED;
        entry.group = null;
        entry.version++;
        hold(entry, HolderKind.PLAYER, player.getUUID(), player.serverLevel(), player.blockPosition());
        absorbedHistory.computeIfAbsent(player.getUUID(), ignored -> new LinkedHashSet<>()).add(D4CSaintCorpse.id(item));
        changed();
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
        Entry entry = valid(stack);
        Item item = stack.getItem();
        if (entry == null || !craftInputIsAvailable(entry, stack, player, player.serverLevel(), player.blockPosition())) {
            return false;
        }
        if (!isWrapper(item)) {
            if (!D4CSaintCorpse.isPart(item) || body(item, player.getUUID()) != null
                    || D4CSaintCorpse.isEye(item) && !sealMatches(entry, stack, player.serverLevel())) {
                return false;
            }
            if (entry.sealed) {
                var stand = D4CCorpseAwakenings.sealedIn(stack);
                if (!D4CCorpseAwakenings.grant(player, stand, D4CSaintCorpse.id(item))) return false;
            }
            absorbEntry(item, entry, player);
            if (D4CSaintCorpse.isEye(item)) {
                entry.sealed = false;
                entry.sealPayload = null;
            }
            return true;
        }
        Map<Item, Entry> children = groupedChildren(item, entry);
        if (children.isEmpty() || children.keySet().stream().anyMatch(part -> body(part, player.getUUID()) != null)) {
            return false;
        }
        children.forEach((part, child) -> absorbEntry(part, child, player));
        retire(item, entry);
        return true;
    }

    ItemStack drawnOut(Item item, ServerLevel level, UUID owner, @Nullable ServerPlayer receiver, BlockPos at) {
        ItemStack stack = new ItemStack(item);
        if (!enforced(level.getServer())) return stack;
        Entry e = body(item, owner);
        if (e == null || e.state != State.ABSORBED) return ItemStack.EMPTY;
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
        ServerLevel level = player.serverLevel();
        ItemEntity drop = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), stack);
        drop.setDefaultPickUpDelay();
        D4CCorpseEvents.scatterDeathDrop(drop);
        Entry before = entry == null ? null : Entry.load(entry.save());
        if (entry != null) {
            entry.state = State.STACK;
            entry.version++;
            hold(entry, HolderKind.ITEM_ENTITY, drop.getUUID(), level, drop.blockPosition());
            stamp(stack, entry);
            changed();
        }
        if (level.addFreshEntity(drop)) return true;
        if (before != null) {
            instances.get(stack.getItem()).put(before.token, before);
            changed();
        }
        return false;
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

    private boolean deliverClaim(ItemStack stack, @Nullable Entry entry, ServerPlayer to) {
        Item item = stack.getItem();
        Entry before = entry == null ? null : Entry.load(entry.save());
        ServerLevel level = to.serverLevel();
        // Claims have always supplied a token even with uniqueness disabled. A normal move reuses a
        // known entry, while an unrestricted first claim assigns a new token without applying quota.
        if (entry == null && !enforced(to.server)) {
            entry = create(item, State.STACK);
            if (isWrapper(item)) {
                for (Item part : wrappedKinds(item)) {
                    Entry child = create(part, wrappedState(item));
                    child.group = entry.token;
                    child.eyeKnown = D4CSaintCorpse.isEye(part);
                }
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
        if (before != null) {
            instances.get(item).put(before.token, before);
            changed();
        } else if (entry != null) {
            retire(item, entry);
        }
        return false;
    }

    boolean loveTrainConsumed(ServerPlayer player, ItemStack stack) {
        Entry e = valid(stack);
        if (e == null) return false;
        e.state = State.LOVE_TRAIN;
        e.version++;
        hold(e, HolderKind.PLAYER, player.getUUID(), player.serverLevel(), player.blockPosition());
        changed();
        return true;
    }

    boolean loveTrainConsumedBody(ServerPlayer player) {
        absorbed(player, new LinkedHashSet<>(D4CSaintCorpse.parts()));
        List<Entry> body = D4CSaintCorpse.parts().stream().map(part -> body(part, player.getUUID())).toList();
        if (body.stream().anyMatch(e -> e == null || e.state != State.ABSORBED)) return false;
        for (Entry e : body) {
            e.state = State.LOVE_TRAIN;
            e.version++;
        }
        changed();
        return true;
    }

    boolean loveTrainReturned(ServerPlayer player, UUID previousHolder, boolean bodyForm, ItemStack returned) {
        if (bodyForm) {
            List<Item> parts = D4CSaintCorpse.parts();
            List<Entry> held = parts.stream().map(part -> body(part, previousHolder)).toList();
            if (held.stream().anyMatch(e -> e == null || e.state != State.LOVE_TRAIN)
                    || !previousHolder.equals(player.getUUID())
                        && parts.stream().anyMatch(part -> body(part, player.getUUID()) != null)) return false;
            for (int i = 0; i < parts.size(); i++) absorbEntry(parts.get(i), held.get(i), player);
            return true;
        }
        Entry entry = body(returned.getItem(), previousHolder);
        return resetLoveTrainStack(entry, player.serverLevel(), player.blockPosition(), HolderKind.PLAYER,
                player.getUUID(), returned);
    }

    boolean loveTrainConsumedElsewhere(ServerLevel level, BlockPos at, ItemStack stack, UUID vessel) {
        Entry entry = valid(stack);
        if (entry == null) return false;
        entry.state = State.LOVE_TRAIN;
        entry.version++;
        hold(entry, HolderKind.NONE, vessel, level, at);
        changed();
        return true;
    }

    boolean loveTrainReturnedElsewhere(ServerLevel level, BlockPos at, ItemStack returned, UUID vessel) {
        return resetLoveTrainStack(body(returned.getItem(), vessel), level, at, HolderKind.NONE, vessel, returned);
    }

    private boolean resetLoveTrainStack(@Nullable Entry e, ServerLevel level, BlockPos at, HolderKind kind,
            UUID holder, ItemStack stack) {
        if (e == null || e.state != State.LOVE_TRAIN) return false;
        e.state = State.STACK;
        e.version++;
        hold(e, kind, holder, level, at);
        changed();
        stamp(stack, e);
        return true;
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

    void recordFinderPalm(ServerLevel level, BlockPos pos) {
        CompoundTag palm = new CompoundTag();
        palm.putString("Dimension", level.dimension().location().toString());
        palm.putLong("Pos", pos.asLong());
        finderPalms.add(palm);
        while (finderPalms.size() > FINDER_PALM_LIMIT) finderPalms.remove(0);
        changed();
    }

    @Nullable
    BlockPos finderPalmNear(ServerLevel level, BlockPos pos, double radius) {
        return findFinderPalm(level, at -> at.distSqr(pos) <= radius * radius);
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
            Entry at = custody(e);
            if (at != null && at.pos != null && at.dimension != null && e.state != State.RESERVED) {
                view.put(D4CSaintCorpse.id(part), at);
            }
        }
        return view;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putUUID("WorldId", worldId);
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
                if (id != null) registry.restore(BuiltInRegistries.ITEM.get(id), Entry.load(row));
            }
        } else {
            Entry complete = Entry.load(tag.getCompound("Complete"));
            registry.restore(D4CAddon.COMPLETE_SAINT_CORPSE.get(), complete);
            CompoundTag legacy = tag.getCompound("Parts");
            for (Item item : D4CSaintCorpse.parts()) {
                Entry e = Entry.load(legacy.getCompound(D4CSaintCorpse.id(item).toString()));
                if (e.state == State.IN_COMPLETE) {
                    e.group = complete.token;
                    e.token = UUID.randomUUID();
                }
                registry.restore(item, e);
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
        registry.storage.load(tag.getCompound("Storages"));
        ListTag palms = tag.getList("FinderPalms", Tag.TAG_COMPOUND);
        for (int i = 0; i < palms.size(); i++) registry.finderPalms.add(palms.getCompound(i));
        return registry;
    }

    private void restore(Item item, Entry entry) {
        if (!instances.containsKey(item) || entry.state == State.UNASSIGNED) return;
        if (entry.token == null) entry.token = UUID.randomUUID();
        instances.get(item).putIfAbsent(entry.token, entry);
        if (bodyState(entry) && entry.holder != null && D4CSaintCorpse.isPart(item)) {
            absorbedHistory.computeIfAbsent(entry.holder, ignored -> new LinkedHashSet<>()).add(D4CSaintCorpse.id(item));
        }
    }

    D4CCorpseRegistry roundTrip(HolderLookup.Provider registries) {
        return load(save(new CompoundTag(), registries), registries);
    }
}
