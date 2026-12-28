package rotp.addons.twoh.overwrite.revive;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.LedgerData;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;

/** Overworld-owned revive state, used only on the server thread. */
public final class ReviveRecords extends LedgerData<ReviveRecords.Past> {
    public static final String DATA_NAME = "rotp_twoh_revive_records";
    static final String CONVERSION_KEY = "Conversion";
    static final Factory<ReviveRecords> FACTORY = new Factory<>(ReviveRecords::new, ReviveRecords::load);

    public enum Category {
        GENERAL, FOLLOWER, PLAYER;

        @Nullable
        static Category fromSaved(String saved) {
            return switch (saved) {
                case "GENERAL" -> GENERAL;
                case "FOLLOWER" -> FOLLOWER;
                case "PLAYER" -> PLAYER;
                default -> null;
            };
        }
    }

    public record Limits(int maxEntityMarks, int maxDeadRecords, int maxFollowerSnapshots, int maxPlayerSnapshots) {
        public static final Limits DEFAULT = new Limits(32, 32, 16, 8);

        public Limits {
            if (maxEntityMarks < TwohConfig.UNLIMITED || maxDeadRecords < TwohConfig.UNLIMITED
                    || maxFollowerSnapshots < TwohConfig.UNLIMITED || maxPlayerSnapshots < TwohConfig.UNLIMITED) {
                throw new IllegalArgumentException("Invalid revive record limit");
            }
        }

        private int forBucket(Bucket bucket) {
            return switch (bucket) {
                case GENERAL_LIVE -> maxEntityMarks;
                case GENERAL_DEAD -> maxDeadRecords;
                case FOLLOWER -> maxFollowerSnapshots;
                case PLAYER -> maxPlayerSnapshots;
            };
        }

        boolean accepts(Category category) {
            return forBucket(Bucket.of(category, true)) != 0 && forBucket(Bucket.of(category, false)) != 0;
        }
    }

    public record EntityReference(ResourceKey<Level> dimension, UUID uuid) {
        public EntityReference {
            Objects.requireNonNull(dimension);
            Objects.requireNonNull(uuid);
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("Dimension", dimension.location().toString());
            tag.putUUID("Entity", uuid);
            return tag;
        }

        @Nullable
        private static EntityReference load(CompoundTag tag) {
            ResourceKey<Level> dimension = levelKey(tag);
            UUID uuid = readUuid(tag, "Entity");
            return dimension != null && uuid != null ? new EntityReference(dimension, uuid) : null;
        }
    }

    /** Slot -1 is loot. A reference can move an existing ItemEntity but never create a stack. */
    public record Drop(EntityReference item, int slot, int count) {
        public Drop {
            Objects.requireNonNull(item);
            if (slot < -1 || count <= 0) {
                throw new IllegalArgumentException("Invalid revive drop slot or count");
            }
        }
    }

    public record DeadRecord(UUID id, UUID author, ReviveSnapshot snapshot, UUID deathId) {
        public UUID identity() {
            return snapshot.identity();
        }

        public Category category() {
            return snapshot.category();
        }
    }

    /** Death details are shared by all rows from one death. */
    public record DeathData(UUID id, UUID identity, long gameTime, long wallTime, ResourceKey<Level> dimension,
                            Vec3 position, int kindBits, @Nullable GameType playerMode, CompoundTag overlay,
                            List<Drop> drops) {
        public DeathData {
            if (playerMode != null) {
                // A player death can link to a conversion without retaining player entity NBT.
                UUID conversion = readUuid(overlay, CONVERSION_KEY);
                overlay = new CompoundTag();
                if (conversion != null) {
                    overlay.putUUID(CONVERSION_KEY, conversion);
                }
            } else {
                overlay = overlay.copy();
            }
            drops = List.copyOf(drops);
        }

        @Override
        public CompoundTag overlay() {
            return overlay.copy();
        }

        @Nullable
        public UUID conversionId() {
            return readUuid(overlay, CONVERSION_KEY);
        }

        private DeathData withDrops(List<Drop> drops) {
            return new DeathData(id, identity, gameTime, wallTime, dimension, position, kindBits, playerMode, overlay, drops);
        }
    }

    private record LiveEntry(ReviveSnapshot snapshot, long order) {}
    private record DeadEntry(DeadRecord row, long order) {}
    private record Candidate(UUID id, long order, boolean live) {}

    /** One author's row of a death after which the being came back. */
    record Past(DeadEntry entry, DeathData death) {}

    private enum Bucket {
        GENERAL_LIVE, GENERAL_DEAD, FOLLOWER, PLAYER;

        private static Bucket of(Category category, boolean live) {
            return switch (category) {
                case GENERAL -> live ? GENERAL_LIVE : GENERAL_DEAD;
                case FOLLOWER -> FOLLOWER;
                case PLAYER -> PLAYER;
            };
        }
    }

    private static final class AuthorEntries {
        private static final Comparator<Candidate> OLDEST_FIRST = Comparator.comparingLong(Candidate::order)
                .thenComparing(Candidate::live).thenComparing(Candidate::id);
        private final Map<Bucket, NavigableSet<Candidate>> byBucket = new EnumMap<>(Bucket.class);
        private final NavigableSet<Candidate> live = new TreeSet<>(OLDEST_FIRST);
        private final NavigableSet<DeadEntry> dead = new TreeSet<>(Comparator.comparingLong(DeadEntry::order)
                .thenComparing(entry -> entry.row().id()));

        private void add(Bucket bucket, Candidate entry) {
            byBucket.computeIfAbsent(bucket, ignored -> new TreeSet<>(OLDEST_FIRST)).add(entry);
            if (entry.live()) live.add(entry);
        }

        private void remove(Bucket bucket, Candidate entry) {
            var entries = byBucket.get(bucket);
            entries.remove(entry);
            if (entry.live()) live.remove(entry);
            if (entries.isEmpty()) {
                byBucket.remove(bucket);
            }
        }
    }

    private static final class DeathEntry {
        private DeathData data;
        private final Set<UUID> rows = new HashSet<>();

        private DeathEntry(DeathData data) {
            this.data = data;
        }
    }

    // The identity index routes deaths. Per-author ordered indexes keep eviction and listing local.
    private final Map<UUID, Map<UUID, LiveEntry>> liveByIdentity = new HashMap<>();
    private final Map<UUID, AuthorEntries> authors = new HashMap<>();
    private final Map<UUID, DeadEntry> deadById = new HashMap<>();
    private final Map<UUID, DeathEntry> deaths = new HashMap<>();
    private final Map<UUID, Set<UUID>> deathsByIdentity = new HashMap<>();
    private final Set<UUID> back = new HashSet<>();
    private long updateOrder;
    @Nullable private MinecraftServer server;

    public static ReviveRecords get(MinecraftServer server) {
        var records = server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
        records.server = server;
        return records;
    }

    /** Whoever the rewind left alone is registered, dead or back as he is now. */
    public static Consumer<Left> beforeRewind(MinecraftServer server) {
        ReviveRecords before = get(server);
        return left -> {
            ReviveRecords now = get(server);
            if (now != before) now.merge(before, left);
        };
    }

    private void merge(ReviveRecords before, Left left) {
        takeOver(before);
        var beings = Stream.of(this, before)
                .flatMap(records -> Stream.of(records.liveByIdentity.keySet(), records.deathsByIdentity.keySet(), records.back))
                .flatMap(Set::stream).filter(left::being).collect(Collectors.toSet());
        for (UUID being : beings) {
            removeLiveSnapshots(being);
            deathsOf(being).forEach(past -> forgetDead(past.entry().row().id()));
            if (before.back.contains(being)) back.add(being);
            else back.remove(being);
            before.liveByIdentity.getOrDefault(being, Map.of()).forEach((author, entry) -> {
                insertLive(author, entry);
                rowsChanged(author);
            });
            for (Past past : before.deathsOf(being)) {
                insertDead(past.entry(), past.death());
                rowsChanged(past.entry().row().author());
            }
        }
        // Alive again by the rewind, and still dead on the disk.
        before.deathsByIdentity.keySet().stream().filter(being -> !hasDeadForIdentity(being))
                .forEach(being -> before.deathsOf(being).forEach(past -> givenBack(being, past)));
        updateOrder = Math.max(updateOrder, before.updateOrder);
        setDirty();
    }

    /** Only the active overworld store publishes changes. Loading a snapshot never sends packets. */
    private void rowsChanged(UUID author) {
        setDirty();
        if (server != null) ReviveService.registrationChanged(server, author);
    }

    /** Queries loaded entities without loading chunks. */
    static boolean hasLoadedLivingEntity(MinecraftServer server, UUID identity) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(identity);
            if (entity instanceof LivingEntity living && living.isAlive()
                    && (!(living instanceof ServerPlayer player) || !player.isSpectator())) {
                return true;
            }
        }
        return false;
    }

    /** With a death on record as well, the server died before the world was saved with the one that came back. */
    public boolean isBack(UUID identity) {
        return back.contains(identity) && !hasDeadForIdentity(identity);
    }

    /** Commit only after a successful return, and before taking its new mark. */
    void markBack(UUID identity) {
        back.add(identity);
        removeLiveSnapshots(identity);
        dropDeadForIdentity(identity);
        writeSoon();
    }

    /** If the server died, this can be the being from before its death. Then it is registered as it was. */
    void seenAlive(UUID identity) {
        boolean beforeDeath = isUnsure(identity) && !back.contains(identity);
        sure(identity);
        if (beforeDeath) {
            for (Past past : deathsOf(identity)) {
                DeadRecord row = past.entry().row();
                if (live(row.author(), identity) == null) {
                    insertLive(row.author(), new LiveEntry(row.snapshot(), past.entry().order()));
                }
            }
        }
        dropDeadForIdentity(identity);
    }

    /** Call only on a non-cancelled death. Unload and dimension changes leave the back set intact. */
    void clearBackOnDeath(UUID identity) {
        if (back.remove(identity)) {
            setDirty();
        }
    }

    public boolean hasSnapshots(UUID identity) {
        return liveByIdentity.containsKey(identity);
    }

    public boolean hasDeadForIdentity(UUID identity) {
        return deathsByIdentity.containsKey(identity);
    }

    @Nullable
    public ReviveSnapshot live(UUID author, UUID identity) {
        LiveEntry entry = liveByIdentity.getOrDefault(identity, Map.of()).get(author);
        return entry != null ? entry.snapshot() : null;
    }

    /** Registrations for this author only, most recently registered first. */
    public List<ReviveSnapshot> liveFor(UUID author) {
        var entries = authors.get(author);
        return entries == null ? List.of() : entries.live.descendingSet().stream()
                .map(candidate -> liveByIdentity.get(candidate.id()).get(author).snapshot()).toList();
    }

    /** An explicit registration replaces the previous snapshot, even in the same game tick. */
    public boolean remember(UUID author, ReviveSnapshot snapshot, Limits limits) {
        if (!limits.accepts(snapshot.category())) return false;
        insertLive(author, new LiveEntry(snapshot, ++updateOrder));
        trim(author, Bucket.of(snapshot.category(), true), limits);
        rowsChanged(author);
        writeSoon();
        return live(author, snapshot.identity()) == snapshot;
    }

    public void forgetLiveSnapshot(UUID author, UUID identity) {
        if (removeLive(author, identity)) rowsChanged(author);
    }

    /** The registered identity still routes a death when the mark or its author is gone. */
    public List<DeadRecord> recordDeath(LivingEntity entity, CompoundTag overlay, Limits limits) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return List.of();
        }
        return recordDeath(entity, level, overlay, limits, level.getServer().isHardcore());
    }

    List<DeadRecord> recordDeath(LivingEntity entity, ServerLevel level, CompoundTag overlay, Limits limits,
            boolean hardcore) {
        UUID identity = entity.getUUID();
        clearBackOnDeath(identity);
        // Detach once before replacing each live row with its death record.
        var snapshots = liveByIdentity.remove(identity);
        if (snapshots == null) {
            return List.of();
        }
        snapshots.forEach((author, entry) -> unlinkLive(author, identity, entry));
        GameType mode = null;
        if (entity instanceof ServerPlayer player) {
            mode = player.gameMode.getGameModeForPlayer();
            if (!hardcore || !isReviveMode(mode)) {
                snapshots.keySet().forEach(this::rowsChanged);
                return List.of();
            }
        }

        // It leaves the world with its chunk or its player, long before a full save, and dies only once.
        sure(identity);
        changed(identity);
        writeSoon();
        UUID deathId = UUID.randomUUID();
        DeathData death = new DeathData(deathId, identity, level.getGameTime(), System.currentTimeMillis(),
                level.dimension(), entity.position(), ReviveSnapshot.kindBitsOf(entity), mode, overlay, List.of());
        List<DeadRecord> records = new ArrayList<>(snapshots.size());
        for (var snapshot : snapshots.entrySet()) {
            DeadRecord row = new DeadRecord(UUID.randomUUID(), snapshot.getKey(), snapshot.getValue().snapshot(), deathId);
            insertDead(new DeadEntry(row, ++updateOrder), death);
            records.add(row);
        }
        for (DeadRecord row : records) {
            trim(row.author(), Bucket.of(row.category(), false), limits);
        }
        snapshots.keySet().forEach(this::rowsChanged);
        return records.stream().filter(row -> deadById.containsKey(row.id())).toList();
    }

    /** It lives. The file keeps its death until the world is saved with it. */
    public void dropDeadForIdentity(UUID identity) {
        for (Past past : deathsOf(identity)) {
            givenBack(identity, past);
            forgetDead(past.entry().row().id());
        }
    }

    private List<Past> deathsOf(UUID identity) {
        return deathsByIdentity.getOrDefault(identity, Set.of()).stream().map(deaths::get)
                .flatMap(death -> death.rows.stream().map(rowId -> new Past(deadById.get(rowId), death.data))).toList();
    }

    @Nullable
    public DeadRecord findDead(UUID author, UUID rowId) {
        DeadEntry entry = deadById.get(rowId);
        return entry != null && entry.row().author().equals(author) ? entry.row() : null;
    }

    /** Most recently updated first. */
    public List<DeadRecord> deadFor(UUID author) {
        var entries = authors.get(author);
        return entries == null ? List.of() : entries.dead.descendingSet().stream().map(DeadEntry::row).toList();
    }

    public boolean forgetDead(UUID rowId) {
        DeadEntry entry = deadById.get(rowId);
        if (entry == null) {
            return false;
        }
        removeDead(entry);
        rowsChanged(entry.row().author());
        return true;
    }

    private void removeDead(DeadEntry entry) {
        DeadRecord row = entry.row();
        UUID rowId = row.id();
        deadById.remove(rowId);
        var entries = authors.get(row.author());
        entries.dead.remove(entry);
        entries.remove(Bucket.of(row.category(), false), new Candidate(rowId, entry.order(), false));
        releaseAuthor(row.author(), entries);
        DeathEntry death = deaths.get(row.deathId());
        death.rows.remove(rowId);
        if (death.rows.isEmpty()) {
            deaths.remove(row.deathId());
            Set<UUID> related = deathsByIdentity.get(row.identity());
            related.remove(row.deathId());
            if (related.isEmpty()) {
                deathsByIdentity.remove(row.identity());
            }
        }
    }

    @Nullable
    public DeathData death(UUID deathId) {
        DeathEntry entry = deaths.get(deathId);
        return entry != null ? entry.data : null;
    }

    public void setDrops(UUID deathId, List<Drop> drops) {
        DeathEntry entry = deaths.get(deathId);
        if (entry != null && !entry.data.drops().equals(drops)) {
            entry.data = entry.data.withDrops(drops);
            setDirty();
        }
    }

    public void trimToLimits(Limits limits) {
        for (UUID author : List.copyOf(authors.keySet())) {
            boolean removed = false;
            for (Bucket bucket : Bucket.values()) {
                removed |= trim(author, bucket, limits);
            }
            if (removed) rowsChanged(author);
        }
    }

    private boolean trim(UUID author, Bucket bucket, Limits limits) {
        int limit = limits.forBucket(bucket);
        var entries = authors.get(author);
        if (limit == TwohConfig.UNLIMITED || entries == null) {
            return false;
        }
        var candidates = entries.byBucket.get(bucket);
        boolean removed = false;
        while (candidates != null && candidates.size() > limit) {
            Candidate stale = candidates.getFirst();
            if (stale.live()) {
                removeLive(author, stale.id());
            } else {
                removeDead(deadById.get(stale.id()));
            }
            removed = true;
        }
        return removed;
    }

    private void insertLive(UUID author, LiveEntry entry) {
        UUID identity = entry.snapshot().identity();
        var previous = liveByIdentity.computeIfAbsent(identity, ignored -> new HashMap<>()).put(author, entry);
        var entries = authors.computeIfAbsent(author, ignored -> new AuthorEntries());
        if (previous != null) {
            // Re-registration can move an identity between the general and follower buckets.
            entries.remove(Bucket.of(previous.snapshot().category(), true), new Candidate(identity, previous.order(), true));
        }
        entries.add(Bucket.of(entry.snapshot().category(), true), new Candidate(identity, entry.order(), true));
    }

    private void removeLiveSnapshots(UUID identity) {
        var removed = liveByIdentity.remove(identity);
        if (removed != null) {
            removed.forEach((author, entry) -> unlinkLive(author, identity, entry));
            removed.keySet().forEach(this::rowsChanged);
        }
    }

    private boolean removeLive(UUID author, UUID identity) {
        LiveEntry removed = removeEntry(liveByIdentity, identity, author);
        if (removed != null) {
            unlinkLive(author, identity, removed);
        }
        return removed != null;
    }

    private void unlinkLive(UUID author, UUID identity, LiveEntry entry) {
        var entries = authors.get(author);
        Category category = entry.snapshot().category();
        entries.remove(Bucket.of(category, true), new Candidate(identity, entry.order(), true));
        releaseAuthor(author, entries);
    }

    private void releaseAuthor(UUID author, AuthorEntries entries) {
        if (entries.byBucket.isEmpty()) {
            authors.remove(author);
        }
    }

    @Nullable
    private static <T> T removeEntry(Map<UUID, Map<UUID, T>> index, UUID owner, UUID id) {
        Map<UUID, T> entries = index.get(owner);
        if (entries == null) {
            return null;
        }
        T removed = entries.remove(id);
        if (entries.isEmpty()) {
            index.remove(owner);
        }
        return removed;
    }

    private void insertDead(DeadEntry entry, DeathData data) {
        DeadRecord row = entry.row();
        deadById.put(row.id(), entry);
        var entries = authors.computeIfAbsent(row.author(), ignored -> new AuthorEntries());
        entries.dead.add(entry);
        entries.add(Bucket.of(row.category(), false), new Candidate(row.id(), entry.order(), false));
        deaths.computeIfAbsent(row.deathId(), ignored -> new DeathEntry(data)).rows.add(row.id());
        deathsByIdentity.computeIfAbsent(row.identity(), ignored -> new HashSet<>()).add(row.deathId());
    }

    static boolean isReviveMode(@Nullable GameType mode) {
        return mode == GameType.SURVIVAL || mode == GameType.ADVENTURE;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        ListTag live = new ListTag();
        authors.forEach((author, entries) -> {
            for (Candidate candidate : entries.live) {
                LiveEntry entry = liveByIdentity.get(candidate.id()).get(author);
                live.add(saveRow(author, entry.snapshot(), entry.order(), ops));
            }
        });
        ListTag dead = new ListTag();
        for (DeadEntry entry : deadById.values()) {
            dead.add(saveDead(entry, ops));
        }
        ListTag details = new ListTag();
        for (DeathEntry death : deaths.values()) {
            details.add(saveDeath(death.data));
        }
        Map<UUID, UUID> lastDeaths = new HashMap<>();
        for (Past past : heldBack()) {
            DeathData death = past.death();
            UUID last = lastDeaths.putIfAbsent(death.identity(), death.id());
            // Nobody asks for an earlier death of the same being.
            if (hasDeadForIdentity(death.identity()) || last != null && !last.equals(death.id())) continue;
            dead.add(saveDead(past.entry(), ops));
            if (last == null) details.add(saveDeath(death));
        }
        ListTag returned = new ListTag();
        for (UUID identity : back) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Identity", identity);
            returned.add(entry);
        }
        tag.put("Live", live);
        tag.put("Dead", dead);
        tag.put("Deaths", details);
        tag.put("Back", returned);
        saveUnsure(tag);
        return tag;
    }

    private static CompoundTag saveDead(DeadEntry entry, RegistryOps<Tag> ops) {
        DeadRecord row = entry.row();
        CompoundTag tag = saveRow(row.author(), row.snapshot(), entry.order(), ops);
        tag.putUUID("Id", row.id());
        tag.putUUID("Death", row.deathId());
        return tag;
    }

    private static CompoundTag saveRow(UUID author, ReviveSnapshot snapshot, long order, RegistryOps<Tag> ops) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Registered", true);
        tag.putUUID("Author", author);
        tag.putLong("Order", order);
        tag.put("Snapshot", snapshot.save(ops));
        return tag;
    }

    private static CompoundTag saveDeath(DeathData death) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", death.id());
        tag.putUUID("Identity", death.identity());
        tag.putLong("GameTime", death.gameTime());
        tag.putLong("WallTime", death.wallTime());
        tag.putString("Dimension", death.dimension().location().toString());
        tag.putDouble("X", death.position().x);
        tag.putDouble("Y", death.position().y);
        tag.putDouble("Z", death.position().z);
        tag.putInt("KindBits", death.kindBits());
        if (death.playerMode() != null) {
            tag.putInt("PlayerMode", death.playerMode().getId());
        }
        tag.put("Overlay", death.overlay());
        ListTag drops = new ListTag();
        for (Drop drop : death.drops()) {
            CompoundTag entry = drop.item().save();
            entry.putInt("Slot", drop.slot());
            entry.putInt("Count", drop.count());
            drops.add(entry);
        }
        tag.put("Drops", drops);
        return tag;
    }

    @Nullable
    private static ReviveSnapshot loadRegistration(CompoundTag row, RegistryOps<Tag> ops) {
        // Earlier live and dead rows came from contact alone, including players and pets.
        if (!row.getBoolean("Registered")) return null;
        return ReviveSnapshot.load(row.getCompound("Snapshot"), ops);
    }

    public static ReviveRecords load(CompoundTag tag, HolderLookup.Provider registries) {
        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        ReviveRecords data = new ReviveRecords();
        Map<UUID, DeathData> details = new HashMap<>();
        for (Tag entry : tag.getList("Deaths", Tag.TAG_COMPOUND)) {
            DeathData death = loadDeath((CompoundTag) entry);
            if (death != null) {
                details.put(death.id(), death);
            }
        }
        for (Tag entry : tag.getList("Back", Tag.TAG_COMPOUND)) {
            UUID identity = readUuid((CompoundTag) entry, "Identity");
            if (identity != null) {
                data.back.add(identity);
            }
        }
        for (Tag entry : tag.getList("Live", Tag.TAG_COMPOUND)) {
            CompoundTag rowTag = (CompoundTag) entry;
            UUID author = readUuid(rowTag, "Author");
            ReviveSnapshot snapshot = loadRegistration(rowTag, ops);
            if (author != null && snapshot != null) {
                long order = rowTag.getLong("Order");
                data.insertLive(author, new LiveEntry(snapshot, order));
                data.updateOrder = Math.max(data.updateOrder, order);
            }
        }
        for (Tag entry : tag.getList("Dead", Tag.TAG_COMPOUND)) {
            CompoundTag rowTag = (CompoundTag) entry;
            UUID id = readUuid(rowTag, "Id");
            UUID author = readUuid(rowTag, "Author");
            DeathData death = details.get(readUuid(rowTag, "Death"));
            ReviveSnapshot snapshot = loadRegistration(rowTag, ops);
            if (id != null && author != null && death != null && snapshot != null
                    && death.identity().equals(snapshot.identity())
                    && (snapshot.category() == Category.PLAYER) == (death.playerMode() != null)
                    && !data.deadById.containsKey(id)) {
                long order = rowTag.getLong("Order");
                data.insertDead(new DeadEntry(new DeadRecord(id, author, snapshot, death.id()), order), death);
                data.updateOrder = Math.max(data.updateOrder, order);
            }
        }
        data.loadUnsure(tag);
        return data;
    }

    @Nullable
    private static DeathData loadDeath(CompoundTag tag) {
        UUID id = readUuid(tag, "Id");
        UUID identity = readUuid(tag, "Identity");
        ResourceKey<Level> dimension = levelKey(tag);
        Vec3 position = new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
        if (id == null || identity == null || dimension == null || !Double.isFinite(position.x)
                || !Double.isFinite(position.y) || !Double.isFinite(position.z)) {
            return null;
        }
        GameType mode = null;
        if (tag.contains("PlayerMode", Tag.TAG_INT)) {
            int modeId = tag.getInt("PlayerMode");
            mode = GameType.byId(modeId);
            if (modeId != mode.getId() || !isReviveMode(mode)) {
                return null;
            }
        }
        List<Drop> drops = new ArrayList<>();
        for (Tag entry : tag.getList("Drops", Tag.TAG_COMPOUND)) {
            CompoundTag drop = (CompoundTag) entry;
            EntityReference item = EntityReference.load(drop);
            int slot = drop.getInt("Slot");
            int count = drop.getInt("Count");
            if (item != null && drop.contains("Slot", Tag.TAG_INT) && slot >= -1 && count > 0) {
                drops.add(new Drop(item, slot, count));
            }
        }
        return new DeathData(id, identity, tag.getLong("GameTime"), tag.getLong("WallTime"), dimension, position,
                tag.getInt("KindBits"), mode, tag.getCompound("Overlay"), drops);
    }

    @Nullable
    private static ResourceKey<Level> levelKey(CompoundTag tag) {
        if (!tag.contains("Dimension", Tag.TAG_STRING) || tag.getString("Dimension").isEmpty()) {
            return null;
        }
        ResourceLocation location = ResourceLocation.tryParse(tag.getString("Dimension"));
        return location != null ? ResourceKey.create(Registries.DIMENSION, location) : null;
    }

    @Nullable
    static UUID readUuid(CompoundTag tag, String key) {
        if (tag.hasUUID(key)) {
            return tag.getUUID(key);
        }
        if (tag.contains(key, Tag.TAG_STRING)) {
            try {
                return UUID.fromString(tag.getString(key));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }
}
