package rotp.addons.twoh.overwrite;

import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohCorpsePower;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohOvertimePreferences;
import rotp.addons.twoh.TwohPayloads;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.temporal.TemporalSuspensionInvalidationEvent;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class OverwriteMarks {
    static final String PROFILE_SECTION = "twohOverwriteMarks";

    private static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final Map<UUID, AuthorMarks> ACTIVE = new HashMap<>();
    private static final Map<UUID, Set<UUID>> AUTHORS_BY_TARGET = new HashMap<>();
    private static final Map<UUID, Transfer> TRANSFERS = new HashMap<>();
    // A barrage can refresh many targets in one tick. Send their new deadlines in one delta.
    private static final Map<UUID, Set<UUID>> BARRAGE_UPDATES = new HashMap<>();
    /** The limit each author has been told he reached; forgotten once a new mark finds room again. */
    private static final Map<UUID, Integer> FULL_NOTICES = new HashMap<>();
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final String SAVED_MARKS_NAME = "living_marks";
    /** The author's marks as of the last logout; read back and removed at the next login. */
    private static final Supplier<AttachmentType<List<SavedMark>>> SAVED_MARKS = ATTACHMENTS.register(SAVED_MARKS_NAME,
            () -> AttachmentType.<List<SavedMark>>builder(() -> List.of())
                    .serialize(SavedMark.CODEC.listOf(), marks -> !marks.isEmpty()).build());
    private static final int UNBOUND = -1;
    private static final int BIND_INTERVAL_TICKS = 5;
    // D4C publishes the held corpse parts from a 20-tick player scan and does not save them; a capacity read at
    // login would count none, so the restored list meets the limit after the first scan.
    private static final int RESTORE_TRIM_DELAY_TICKS = 21;
    private static final int LEGACY_SCAN_TICKS = RESTORE_TRIM_DELAY_TICKS + 20;
    private static final Set<UUID> UNBOUND_AUTHORS = new HashSet<>();
    private static final Map<UUID, Integer> RESTORE_TRIMS = new HashMap<>();
    private static final NavigableSet<MarkExpiry> EXPIRIES = new TreeSet<>(
            Comparator.comparingLong(MarkExpiry::expiresAt).thenComparing(MarkExpiry::authorId)
                    .thenComparing(MarkExpiry::targetId));
    private static long revision;
    private static Map<DamageContainer, Contact> incoming = new WeakHashMap<>();
    private static BiConsumer<ServerPlayer, MarksChange> sync = (player, change) -> {};
    private static BiFunction<ServerPlayer, LivingEntity, OverwriteAvailability.Code> held =
            (author, target) -> OverwriteAvailability.Code.TARGET_LOST;
    @Nullable private static ProfilerFiller testProfiler;

    public record Mark(UUID targetId, long contactGameTime, long expiresAt) {}

    public record TraceInfo(Component name, ResourceLocation type, boolean player, ResourceLocation dimension,
                            long expiresAt) {}

    public record MarksChange(List<Mark> added, List<UUID> removed, boolean invalidated) {
        public MarksChange(List<Mark> added, List<UUID> removed) {
            this(added, removed, false);
        }

        public MarksChange {
            added = List.copyOf(added);
            removed = List.copyOf(removed);
        }
    }

    /** A mark as it is saved with its author: identity, last known name and kind, dimension and position. */
    private record SavedMark(UUID target, Component name, ResourceLocation type, boolean player,
                             ResourceKey<Level> dimension, Vec3 position, long contactGameTime, long traceExpiresAt,
                             long duration, boolean indexed) {
        private static final Codec<SavedMark> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("target").forGetter(SavedMark::target),
                SavedNames.CODEC.fieldOf("name").forGetter(SavedMark::name),
                ResourceLocation.CODEC.fieldOf("type").forGetter(SavedMark::type),
                Codec.BOOL.optionalFieldOf("player", false).forGetter(SavedMark::player),
                Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(SavedMark::dimension),
                Vec3.CODEC.fieldOf("position").forGetter(SavedMark::position),
                Codec.LONG.fieldOf("contact_game_time").forGetter(SavedMark::contactGameTime),
                Codec.LONG.optionalFieldOf("trace_expires_at", -1L).forGetter(SavedMark::traceExpiresAt),
                Codec.LONG.optionalFieldOf("duration", 0L).forGetter(SavedMark::duration),
                Codec.BOOL.optionalFieldOf("indexed", false).forGetter(SavedMark::indexed)
        ).apply(instance, SavedMark::new));

        private boolean trace() {
            return traceExpiresAt >= 0;
        }

        private long expiresAt() {
            long end = duration == Long.MAX_VALUE ? Long.MAX_VALUE : contactGameTime + duration;
            return trace() ? Math.min(end, traceExpiresAt) : end;
        }

        private static SavedMark returned(LivingEntity target, long now, long duration) {
            return new SavedMark(target.getUUID(), target.getName(), EntityType.getKey(target.getType()),
                    target instanceof ServerPlayer, target.level().dimension(), target.position(), now, -1, duration, true);
        }

        private SavedMark forReturnTo(ServerPlayer author, int traceTicks) {
            if (dimension.equals(author.level().dimension())) return this;
            return new SavedMark(target, name, type, player, dimension, position, contactGameTime,
                    contactGameTime + (traceTicks > 0 ? traceTicks : TwohCorpsePower.of(author).traceTicks()), duration, true);
        }
    }

    /** Player data cannot be edited while its owner is offline. Only indexed, still-live pairs may rebind.
     *  A return that happened during logout also carries the new contact until its author next joins. */
    private record OfflineMark(UUID author, UUID target, long expiresAt, Optional<SavedMark> returned,
                               int heldParts, int traceTicks) {
        private static final Codec<List<OfflineMark>> CODEC = RecordCodecBuilder.<OfflineMark>create(instance ->
                instance.group(
                        UUIDUtil.CODEC.fieldOf("author").forGetter(OfflineMark::author),
                        UUIDUtil.CODEC.fieldOf("target").forGetter(OfflineMark::target),
                        Codec.LONG.fieldOf("expires_at").forGetter(OfflineMark::expiresAt),
                        SavedMark.CODEC.optionalFieldOf("returned").forGetter(OfflineMark::returned),
                        Codec.intRange(0, CorpsePower.PART_COUNT).optionalFieldOf("parts", 0).forGetter(OfflineMark::heldParts),
                        Codec.INT.optionalFieldOf("trace_ticks", 0).forGetter(OfflineMark::traceTicks)
                ).apply(instance, OfflineMark::new)).listOf();
    }

    static final class OfflineMarks extends SavedData {
        static final String FILE = "rotp_twoh_offline_marks";
        private static final Factory<OfflineMarks> FACTORY = new Factory<>(OfflineMarks::new, OfflineMarks::load);
        private final Map<UUID, LinkedHashMap<UUID, OfflineMark>> byAuthor = new HashMap<>();
        private final Map<UUID, Set<UUID>> byTarget = new HashMap<>();

        static OfflineMarks get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
        }

        @Nullable
        private static OfflineMarks find(MinecraftServer server) {
            return server.overworld().getDataStorage().get(FACTORY, FILE);
        }

        private void put(OfflineMark mark) {
            byAuthor.computeIfAbsent(mark.author(), ignored -> new LinkedHashMap<>()).putLast(mark.target(), mark);
            byTarget.computeIfAbsent(mark.target(), ignored -> new HashSet<>()).add(mark.author());
            setDirty();
        }

        private void returned(UUID author, LivingEntity target, long now) {
            var records = byAuthor.get(author);
            var pending = records == null ? null : records.get(target.getUUID());
            int parts = pending == null ? 0 : pending.heldParts();
            int traceTicks = pending == null ? 0 : pending.traceTicks();
            var returned = SavedMark.returned(target, now, TwohConfig.markDurationTicks(parts));
            put(new OfflineMark(author, target.getUUID(), returned.expiresAt(), Optional.of(returned), parts, traceTicks));
        }

        private Map<UUID, OfflineMark> take(UUID author) {
            var records = byAuthor.remove(author);
            if (records == null) return Map.of();
            for (UUID target : records.keySet()) {
                var authors = byTarget.get(target);
                authors.remove(author);
                if (authors.isEmpty()) byTarget.remove(target);
            }
            setDirty();
            return records;
        }

        private void invalidate(UUID target) {
            var authors = byTarget.remove(target);
            if (authors == null) return;
            for (UUID author : authors) {
                var records = byAuthor.get(author);
                records.remove(target);
                if (records.isEmpty()) byAuthor.remove(author);
            }
            setDirty();
        }

        private void expire(long now) {
            byAuthor.entrySet().removeIf(entry -> {
                entry.getValue().values().removeIf(mark -> {
                    if (now < mark.expiresAt()) return false;
                    var authors = byTarget.get(mark.target());
                    authors.remove(mark.author());
                    if (authors.isEmpty()) byTarget.remove(mark.target());
                    setDirty();
                    return true;
                });
                return entry.getValue().isEmpty();
            });
        }

        static OfflineMarks load(CompoundTag tag, HolderLookup.Provider registries) {
            var index = new OfflineMarks();
            var ops = registries.createSerializationContext(NbtOps.INSTANCE);
            OfflineMark.CODEC.parse(ops, tag.getList("marks", CompoundTag.TAG_COMPOUND)).getOrThrow().forEach(index::put);
            return index;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var ops = registries.createSerializationContext(NbtOps.INSTANCE);
            var rows = byAuthor.values().stream().flatMap(records -> records.values().stream()).toList();
            tag.put("marks", OfflineMark.CODEC.encodeStart(ops, rows).getOrThrow());
            return tag;
        }
    }

    private static final class StoredMark {
        private int entityId;
        private long contactGameTime;
        private long contactOrder;
        private long duration;

        private long expiresAt() {
            long end = duration == Long.MAX_VALUE ? Long.MAX_VALUE : contactGameTime + duration;
            return trace == null ? end : Math.min(end, trace.expiresAt());
        }

        private Mark view(UUID id) {
            return new Mark(id, contactGameTime, expiresAt());
        }
        @Nullable private Trace trace;
        /** Set while a restored mark waits for its creature to load (entityId is UNBOUND). */
        @Nullable private SavedMark saved;

        private StoredMark(int entityId, long contactGameTime) {
            this.entityId = entityId;
            this.contactGameTime = contactGameTime;
        }
    }

    private record Trace(ResourceKey<Level> dimension, TraceInfo info) {
        long expiresAt() {
            return info.expiresAt();
        }
    }

    private record MarkExpiry(long expiresAt, UUID authorId, UUID targetId) {}

    private static final class Transfer {
        private final ServerLevel from;
        private final int departureId;
        private final ResourceLocation type;
        private final long leftAt;
        private WeakReference<LivingEntity> arrival = new WeakReference<>(null);

        private Transfer(LivingEntity departure, ServerLevel from) {
            this.from = from;
            departureId = departure.getId();
            type = EntityType.getKey(departure.getType());
            leftAt = from.getServer().overworld().getGameTime();
        }
    }

    private record Contact(UUID authorId, UUID targetId, int entityId, long gameTime, @Nullable Vec3 hitPosition) {}

    private static final class AuthorMarks {
        private final ResourceKey<Level> dimension;
        private final LinkedHashMap<UUID, StoredMark> marks = new LinkedHashMap<>();
        private long version;

        private AuthorMarks(ResourceKey<Level> dimension) {
            this.dimension = dimension;
        }

        private ResourceKey<Level> dimension() {
            return dimension;
        }

        private LinkedHashMap<UUID, StoredMark> marks() {
            return marks;
        }

        private void changed() {
            version = ++revision;
        }
    }

    private OverwriteMarks() {}

    public static void setSync(BiConsumer<ServerPlayer, MarksChange> listener) {
        sync = Objects.requireNonNull(listener);
    }

    /** @param page what {@link #pageReach} answers for one on whom the author has no mark; never null */
    public static void setHeld(BiFunction<ServerPlayer, LivingEntity, OverwriteAvailability.Code> page) {
        held = Objects.requireNonNull(page);
    }

    static BiConsumer<ServerPlayer, MarksChange> currentSync() {
        return sync;
    }

    public static void registerAttachment(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    /** The marks of a writer who has left lie in two places that only agree with each other: no rewind takes either back. */
    public static void registerForHistory() {
        HistoryPreservation.keepWorldData(OfflineMarks.FILE);
        HistoryPreservation.keepPlayerAttachments(TheWorldOverHeavenAddon.id(SAVED_MARKS_NAME).toString());
    }

    /** The touch action has already checked the Stand, aim and reach at the moment of contact. */
    public static boolean contact(ServerPlayer author, LivingEntity target) {
        return contact(author, target, null);
    }

    public static boolean contact(ServerPlayer author, LivingEntity target, @Nullable Vec3 contactPoint) {
        if (!canContact(author, target)) {
            return false;
        }
        var profiler = profiler(author.serverLevel());
        profiler.push(PROFILE_SECTION);
        try {
            return commit(author, target, capture(author, target, profiler,
                    () -> clampToTarget(target, contactPoint != null ? contactPoint : author.getEyePosition())), profiler, false,
                    true);
        } finally {
            profiler.pop();
        }
    }

    /**
     * A body that keeps the author's mark it had before (revived, or converted into a replacement): marked as a contact
     * marks, without the first-mark effect, which only a touch or hit that applies a new mark plays.
     */
    public static boolean carry(ServerPlayer author, LivingEntity target) {
        if (!canContact(author, target)) {
            return false;
        }
        var profiler = profiler(author.serverLevel());
        profiler.push(PROFILE_SECTION);
        try {
            return commit(author, target, capture(author, target, profiler, () -> null), profiler, false, false);
        } finally {
            profiler.pop();
        }
    }

    public static boolean canContact(ServerPlayer author, LivingEntity target) {
        return eligibleAuthor(author) && eligibleTarget(author, target);
    }

    /** A lethal contact still has its source and loaded target, even when ordinary hit marking is off. */
    public static @Nullable ServerPlayer defeatingAuthor(LivingDeathEvent event) {
        var target = event.getEntity();
        var source = event.getSource();
        if (!target.isDeadOrDying() || source instanceof StandLinkDamageSource
                || DamageSourceModified.isCountered(source, target)) return null;
        var author = contactAuthor(source);
        return author != null && eligibleAuthor(author) && sameLoadedTarget(author, target) ? author : null;
    }

    public static boolean hasPositionHistoryMark(LivingEntity target) {
        return AUTHORS_BY_TARGET.containsKey(target.getUUID());
    }

    public static boolean hasMark(ServerPlayer author, LivingEntity target) {
        finishTransfer(target.getUUID(), null);
        AuthorMarks state = authorMarks(author);
        StoredMark stored = state == null ? null : state.marks().get(target.getUUID());
        return stored != null && stored.trace == null && stored.entityId == target.getId()
                && author.server.overworld().getGameTime() < stored.expiresAt() && canContact(author, target);
    }

    /**
     * Whether the author can write from his open page on somebody who is alive and here: by his mark on him, however far away he
     * is, or because the page still stands at him after that mark has run out, and then as near as after a touch. Server.
     *
     * @return {@code OK}, {@code OUT_OF_REACH} for one at whom the page stands who is too far away, or {@code TARGET_LOST}
     */
    public static OverwriteAvailability.Code pageReach(ServerPlayer author, LivingEntity target) {
        return hasMark(author, target) ? OverwriteAvailability.Code.OK : held.apply(author, target);
    }

    /** Revision of the identities and order shown to this author. */
    public static long version(ServerPlayer author) {
        AuthorMarks state = authorMarks(author);
        return state == null || !eligibleAuthor(author) ? 0 : state.version;
    }

    /** Checks one identity without building the whole live/trace list. */
    public static boolean isVisible(ServerPlayer author, UUID targetId) {
        finishTransfer(targetId, null);
        AuthorMarks state = authorMarks(author);
        StoredMark stored = state == null ? null : state.marks().get(targetId);
        return stored != null && eligibleAuthor(author)
                && visible(author, targetId, stored, author.server.overworld().getGameTime());
    }

    /** Oldest contact first. Includes traces through their expiry even if their target unloads. */
    public static List<Mark> marks(ServerPlayer author) {
        AuthorMarks state = authorMarks(author);
        if (state == null || !eligibleAuthor(author)) {
            return List.of();
        }
        for (UUID targetId : List.copyOf(TRANSFERS.keySet())) {
            if (state.marks().containsKey(targetId)) {
                finishTransfer(targetId, null);
            }
        }
        long now = author.server.overworld().getGameTime();
        return state.marks().entrySet().stream()
                .filter(entry -> visible(author, entry.getKey(), entry.getValue(), now))
                .map(entry -> entry.getValue().view(entry.getKey()))
                .toList();
    }

    private static boolean visible(ServerPlayer author, UUID targetId, StoredMark stored, long now) {
        if (now >= stored.expiresAt()) return false;
        if (stored.trace != null) return true;
        LivingEntity target = loadedTarget(author, targetId, stored);
        return target != null && target.isAlive();
    }

    /** Resolve a just-landed contact for sync, including a lethal hit still awaiting the totem or death event. */
    @Nullable
    public static LivingEntity resolve(ServerPlayer author, Mark mark) {
        finishTransfer(mark.targetId(), null);
        AuthorMarks state = authorMarks(author);
        StoredMark stored = state == null ? null : state.marks().get(mark.targetId());
        return stored == null || !eligibleAuthor(author) || author.server.overworld().getGameTime() >= stored.expiresAt()
                ? null : loadedTarget(author, mark.targetId(), stored);
    }

    public static boolean isTrace(ServerPlayer author, UUID targetId) {
        return trace(author, targetId) != null;
    }

    @Nullable
    public static TraceInfo traceInfo(ServerPlayer author, UUID targetId) {
        Trace trace = trace(author, targetId);
        if (trace == null) return null;
        var info = trace.info();
        long until = authorMarks(author).marks().get(targetId).expiresAt();
        return until == info.expiresAt() ? info
                : new TraceInfo(info.name(), info.type(), info.player(), info.dimension(), until);
    }

    /** Only an in-window trace with the live target currently loaded in its last dimension can be pulled. */
    @Nullable
    public static LivingEntity resolveTrace(ServerPlayer author, UUID targetId) {
        Trace trace = trace(author, targetId);
        if (trace == null) {
            return null;
        }
        var level = author.server.getLevel(trace.dimension());
        return level != null && level.getEntity(targetId) instanceof LivingEntity target && target != author
                && target.isAlive() && validTarget(target) && target.getType() == BuiltInRegistries.ENTITY_TYPE.get(trace.info().type())
                ? target : null;
    }

    @Nullable
    private static Trace trace(ServerPlayer author, UUID targetId) {
        finishTransfer(targetId, null);
        AuthorMarks state = authorMarks(author);
        StoredMark stored = state == null ? null : state.marks().get(targetId);
        Trace trace = stored == null ? null : stored.trace;
        return trace != null && eligibleAuthor(author) && author.server.overworld().getGameTime() < stored.expiresAt()
                ? trace : null;
    }

    /** Removes contacts in this level. Called by a range operation on the server thread. */
    public static int forgetInRange(ServerLevel level, AABB region) {
        int removed = 0;
        for (UUID authorId : List.copyOf(ACTIVE.keySet())) {
            AuthorMarks state = ACTIVE.get(authorId);
            if (state == null || !state.dimension().equals(level.dimension())) {
                continue;
            }
            List<UUID> targets = state.marks().entrySet().stream()
                    .filter(entry -> entry.getValue().trace == null
                            && level.getEntity(entry.getKey()) instanceof LivingEntity target
                            && target.getId() == entry.getValue().entityId && target.isAlive()
                            && target.getBoundingBox().intersects(region))
                    .map(Map.Entry::getKey).toList();
            if (!targets.isEmpty()) {
                removed += remove(authorId, state, targets, loadedAuthor(level, authorId));
            }
        }
        return removed;
    }

    /** Drops the contacts this user may end, see {@link ZeroingContest}, reporting the count to each writer. */
    public static Map<UUID, Integer> zeroMarks(rotp.core.api.stand.ZeroingEvent event) {
        ServerLevel level = event.getLevel();
        LivingEntity user = event.getUser();
        Map<UUID, Integer> counts = new LinkedHashMap<>();
        for (UUID author : List.copyOf(ACTIVE.keySet())) {
            AuthorMarks state = ACTIVE.get(author);
            if (state == null || !state.dimension().equals(level.dimension())) {
                continue;
            }
            List<UUID> targets = state.marks().entrySet().stream()
                    .filter(entry -> entry.getValue().trace == null
                            && level.getEntity(entry.getKey()) instanceof LivingEntity target
                            && target.getId() == entry.getValue().entityId && target.isAlive()
                            && (ZeroingContest.isHimOrHisStand(user, target)
                                    || target.getBoundingBox().intersects(event.getRegion()))
                            && ZeroingContest.mayStop(user, author, () -> ZeroingContest.isHimOrHisStand(user, target)))
                    .map(Map.Entry::getKey).toList();
            if (!targets.isEmpty()) {
                int removed = remove(author, state, targets, loadedAuthor(level, author));
                if (removed > 0) {
                    counts.put(author, removed);
                }
            }
        }
        return Map.copyOf(counts);
    }

    public static boolean forget(ServerPlayer author, UUID target) {
        return forget(author, List.of(target)) != 0;
    }

    public static int forget(ServerPlayer author, Collection<UUID> targets) {
        AuthorMarks state = authorMarks(author);
        return state == null ? 0 : remove(author.getUUID(), state, targets, author);
    }

    public static void clear(ServerPlayer author) {
        clearAuthor(author, true);
    }

    @SubscribeEvent
    public static void onReload(AddReloadListenerEvent event) {
        event.addListener(new TouchAbilities.Loader());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncoming(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (!TwohConfig.enabled() || !(event.getEntity().level() instanceof ServerLevel level)
                || source instanceof StandLinkDamageSource || event.getOriginalAmount() <= 0) {
            return;
        }
        ServerPlayer author = contactAuthor(source);
        if (author == null || !TwohOvertimePreferences.get(author).marksEnabled()) {
            return;
        }
        LivingEntity hurt = event.getEntity();
        LivingEntity target = hurt instanceof StandEntity stand ? stand.getUser() : hurt;
        if (target == null || !canContact(author, target)) {
            return;
        }
        var profiler = profiler(level);
        profiler.push(PROFILE_SECTION);
        try {
            incoming.put(event.getContainer(), capture(author, target, profiler,
                    () -> damageHitPosition(author, hurt, source)));
        } finally {
            profiler.pop();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDamage(LivingDamageEvent.Post event) {
        LivingEntity hurt = event.getEntity();
        DamageSource source = event.getSource();
        if (source instanceof StandLinkDamageSource link && link.standEntity instanceof StandEntity stand
                && stand.getUser() == hurt) {
            // A linked Stand hurts its user inside setHealth, before the Stand's Post and the user's death event.
            hurt = stand;
            source = link.actualSource;
        }
        if (incoming.isEmpty() || hurt.damageContainers.isEmpty() || !(hurt.level() instanceof ServerLevel level)) {
            return;
        }
        DamageContainer container = hurt.damageContainers.peek();
        if (container.getSource() != source) {
            return;
        }
        Contact contact = incoming.remove(container);
        if (contact == null || DamageSourceModified.isCountered(source, hurt)) {
            return;
        }
        var profiler = profiler(level);
        profiler.push(PROFILE_SECTION);
        try {
            if (level.getEntity(contact.authorId()) instanceof ServerPlayer author
                    && TwohOvertimePreferences.get(author).marksEnabled()
                    && level.getEntity(contact.targetId()) instanceof LivingEntity target
                    && target.getId() == contact.entityId()) {
                boolean barrage = source instanceof DamageSourceModified hit && hit.jojo_ripples$barrageHitsCount() > 0;
                if (commit(author, target, contact, profiler, barrage, true) && hurt instanceof StandEntity stand) {
                    StandOverwriteMarks.record(author, stand, source);
                }
            }
        } finally {
            profiler.pop();
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // PlayerList saves the player right after this event, so the marks leave with the player data.
            save(player);
            clearAuthor(player, false);
            clearTarget(player.serverLevel(), player, false);
            FULL_NOTICES.remove(player.getUUID());
            UNBOUND_AUTHORS.remove(player.getUUID());
            RESTORE_TRIMS.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            restore(player);
        }
    }

    private static void save(ServerPlayer author) {
        // The D4C publication disappears at logout. A pending player's return uses the last published stage.
        int parts = CorpsePower.partIds(author).size();
        if (parts > 0) {
            for (UUID target : DisplacedPlayers.playerReturns(author)) {
                OfflineMarks.get(author.server).put(new OfflineMark(author.getUUID(), target, Long.MAX_VALUE,
                        Optional.empty(), parts, TwohCorpsePower.of(author).traceTicks()));
            }
        }
        AuthorMarks state = ACTIVE.get(author.getUUID());
        if (state == null || !state.dimension().equals(author.level().dimension())) {
            author.removeData(SAVED_MARKS);
            return;
        }
        long now = author.server.overworld().getGameTime();
        List<SavedMark> saved = new ArrayList<>(state.marks().size());
        state.marks().forEach((targetId, stored) -> {
            if (now >= stored.expiresAt()) return;
            if (stored.trace != null) {
                TraceInfo info = stored.trace.info();
                ServerLevel level = author.server.getLevel(stored.trace.dimension());
                Vec3 position = level != null && level.getEntity(targetId) instanceof LivingEntity remote
                        ? remote.position() : Vec3.ZERO;
                saved.add(new SavedMark(targetId, info.name(), info.type(), info.player(), stored.trace.dimension(),
                        position, stored.contactGameTime, info.expiresAt(), stored.duration, true));
            } else if (stored.saved != null) {
                var last = stored.saved;
                saved.add(new SavedMark(targetId, last.name(), last.type(), last.player(), last.dimension(),
                        last.position(), stored.contactGameTime, -1, stored.duration, true));
            } else {
                LivingEntity target = loadedTarget(author, targetId, stored);
                if (target != null) {
                    saved.add(new SavedMark(targetId, target.getName(), EntityType.getKey(target.getType()),
                            target instanceof ServerPlayer, state.dimension(), target.position(),
                            stored.contactGameTime, -1, stored.duration, true));
                }
            }
        });
        if (saved.isEmpty()) {
            author.removeData(SAVED_MARKS);
        } else {
            author.setData(SAVED_MARKS, List.copyOf(saved));
            var offline = OfflineMarks.get(author.server);
            for (SavedMark mark : saved) {
                offline.put(new OfflineMark(author.getUUID(), mark.target(), mark.expiresAt(), Optional.empty(), 0, 0));
            }
        }
    }

    /**
     * Brings back the marks saved at logout in their contact order. A creature that is not loaded yet keeps its mark
     * hidden until it loads; one that is no longer in its loaded chunk loses the mark, as an unloaded or gone target does.
     */
    private static void restore(ServerPlayer author) {
        UUID authorId = author.getUUID();
        var offline = OfflineMarks.find(author.server);
        Map<UUID, OfflineMark> indexed = offline == null ? Map.of() : offline.take(authorId);
        List<SavedMark> saved = new ArrayList<>();
        for (SavedMark mark : author.getExistingData(SAVED_MARKS).orElse(List.of())) {
            OfflineMark row = indexed.get(mark.target());
            // Older player data predates the world index. Its earned duration still applies.
            if (row == null ? !mark.indexed() : row.returned().isEmpty()) saved.add(mark);
        }
        author.removeData(SAVED_MARKS);
        for (OfflineMark row : indexed.values()) {
            row.returned().ifPresent(mark -> saved.add(mark.forReturnTo(author, row.traceTicks())));
        }
        if (saved.isEmpty() || ACTIVE.containsKey(authorId) || !eligibleAuthor(author)) {
            return;
        }
        AuthorMarks state = new AuthorMarks(author.level().dimension());
        long now = author.server.overworld().getGameTime();
        for (SavedMark mark : saved) {
            UUID targetId = mark.target();
            if (targetId.equals(authorId) || state.marks().containsKey(targetId)
                    || DisplacedPlayers.isErased(author.server, targetId)
                    || (mark.trace() ? now >= mark.traceExpiresAt() : !mark.dimension().equals(state.dimension()))) {
                continue;
            }
            addRestored(author, state, mark, now);
        }
        if (state.marks().isEmpty()) {
            return;
        }
        state.changed();
        ACTIVE.put(authorId, state);
        UNBOUND_AUTHORS.add(authorId);
        RESTORE_TRIMS.put(authorId, author.server.getTickCount() + RESTORE_TRIM_DELAY_TICKS);
        bindRestored(author, state, false);
    }

    private static void addRestored(ServerPlayer author, AuthorMarks state, SavedMark mark, long now) {
        UUID authorId = author.getUUID();
        UUID targetId = mark.target();
        StoredMark stored = new StoredMark(UNBOUND, mark.contactGameTime());
        // Player data from before stored durations: the mark lasts as long as the parts held earn, and the parts read
        // none until the first scan after login. It waits for that scan, which extends it as a new part does.
        stored.duration = mark.duration() != 0 ? mark.duration()
                : Math.max(durationTicks(author), Math.max(0, now - mark.contactGameTime()) + LEGACY_SCAN_TICKS);
        if (mark.trace()) {
            stored.trace = new Trace(mark.dimension(), new TraceInfo(mark.name(), mark.type(),
                    mark.player(), mark.dimension().location(), mark.traceExpiresAt()));
        } else {
            stored.saved = mark;
        }
        if (now >= stored.expiresAt()) return;
        stored.contactOrder = StandOverwriteMarks.nextContactOrder();
        state.marks().putLast(targetId, stored);
        AUTHORS_BY_TARGET.computeIfAbsent(targetId, ignored -> new HashSet<>()).add(authorId);
        schedule(authorId, targetId, stored);
    }

    private static void bindRestored(MinecraftServer server) {
        for (UUID authorId : List.copyOf(UNBOUND_AUTHORS)) {
            AuthorMarks state = ACTIVE.get(authorId);
            ServerLevel level = state == null ? null : server.getLevel(state.dimension());
            ServerPlayer author = level == null ? null : loadedAuthor(level, authorId);
            if (author == null) {
                UNBOUND_AUTHORS.remove(authorId);
            } else {
                bindRestored(author, state, true);
            }
        }
    }

    /** Binds restored marks whose creature has loaded; with dropMissing, drops those its loaded chunk no longer has. */
    private static void bindRestored(ServerPlayer author, AuthorMarks state, boolean dropMissing) {
        UUID authorId = author.getUUID();
        ServerLevel level = author.serverLevel();
        List<Mark> bound = new ArrayList<>();
        List<UUID> missing = new ArrayList<>();
        boolean waiting = false;
        for (var entry : state.marks().entrySet()) {
            StoredMark stored = entry.getValue();
            SavedMark last = stored.saved;
            if (last == null) {
                continue;
            }
            Entity found = level.getEntity(entry.getKey());
            boolean sameKind = found != null && EntityType.getKey(found.getType()).equals(last.type());
            if (sameKind && found instanceof LivingEntity target && target != author && target.isAlive()
                    && validTarget(target)) {
                stored.entityId = target.getId();
                stored.saved = null;
                bound.add(stored.view(entry.getKey()));
            } else if (dropMissing && (found == null
                    ? level.areEntitiesLoaded(ChunkPos.asLong(BlockPos.containing(last.position()))) : !sameKind)) {
                missing.add(entry.getKey());
            } else {
                waiting = true;
            }
        }
        if (!waiting) {
            UNBOUND_AUTHORS.remove(authorId);
        }
        if (!bound.isEmpty()) {
            state.changed();
            sync.accept(author, new MarksChange(bound, List.of()));
        }
        if (!missing.isEmpty()) {
            remove(authorId, state, missing, author);
        }
    }

    /** Apply the shared capacity after the first held-part scan. */
    private static void finishRestores(MinecraftServer server) {
        int now = server.getTickCount();
        for (var entry : List.copyOf(RESTORE_TRIMS.entrySet())) {
            if (entry.getValue() > now) {
                continue;
            }
            UUID authorId = entry.getKey();
            RESTORE_TRIMS.remove(authorId);
            AuthorMarks state = ACTIVE.get(authorId);
            ServerLevel level = state == null ? null : server.getLevel(state.dimension());
            ServerPlayer author = level == null ? null : loadedAuthor(level, authorId);
            if (author == null) {
                continue;
            }
            trimForStand(author);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            finishTransfer(player.getUUID(), null);
            if ((event.getFrom().equals(TwohRealm.DIMENSION) || event.getTo().equals(TwohRealm.DIMENSION))
                    && RealmService.isCasterRealmTransfer(player)) {
                keepTracesOnRealmTravel(player);
            } else {
                clearAuthor(player, true);
            }
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity target) {
            UUID id = target.getUUID();
            finishTransfer(id, target);
            Entity.RemovalReason reason = target.getRemovalReason();
            if (reason == Entity.RemovalReason.CHANGED_DIMENSION) {
                if (AUTHORS_BY_TARGET.containsKey(id)) {
                    TRANSFERS.put(id, new Transfer(target, level));
                }
            } else if (!DisplacedPlayers.isLeavingForErasure(target)) {
                // An erasure's own invalidation (onErased) removes these marks and says so.
                boolean unloading = reason == null || reason == Entity.RemovalReason.UNLOADED_TO_CHUNK;
                clearTarget(level, target, unloading);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity target) {
            Transfer transfer = TRANSFERS.get(target.getUUID());
            if (transfer != null && transfer.from != level && transfer.from.getServer() == level.getServer()
                    && transfer.type.equals(EntityType.getKey(target.getType()))) {
                transfer.arrival = new WeakReference<>(target);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level() instanceof ServerLevel level) {
            invalidateTarget(level.getServer(), target.getUUID());
            if (target instanceof ServerPlayer player) {
                clearAuthor(player, true);
            }
        }
    }

    /** Death and erasure end this identity's contacts, even while a transfer or a login is awaiting a binding. */
    private static void invalidateTarget(MinecraftServer server, UUID targetId) {
        TRANSFERS.remove(targetId);
        var offline = OfflineMarks.find(server);
        if (offline != null) offline.invalidate(targetId);
        Set<UUID> authors = AUTHORS_BY_TARGET.get(targetId);
        if (authors == null) return;
        for (UUID authorId : List.copyOf(authors)) {
            AuthorMarks state = ACTIVE.get(authorId);
            if (state == null) continue;
            ServerLevel level = server.getLevel(state.dimension());
            if (removeMark(authorId, state, targetId)) {
                publishRemoval(authorId, state, List.of(targetId), level == null ? null : loadedAuthor(level, authorId), true);
            }
        }
    }

    static void onErased(ServerPlayer author, LivingEntity target) {
        // Only the custody row can act on the erased identity until it returns.
        invalidateTarget(author.server, target.getUUID());
    }

    static void onRestored(MinecraftServer server, UUID authorId, LivingEntity target, @Nullable ServerPlayer authorHint) {
        if (!target.isAlive() || !validTarget(target) || authorId.equals(target.getUUID())) return;
        ServerPlayer author = authorHint != null && authorHint.getUUID().equals(authorId)
                ? authorHint : server.getPlayerList().getPlayer(authorId);
        if (author == null) {
            for (ServerLevel level : server.getAllLevels()) {
                author = loadedAuthor(level, authorId);
                if (author != null) break;
            }
        }
        long now = server.overworld().getGameTime();
        if (author == null) {
            OfflineMarks.get(server).returned(authorId, target, now);
            return;
        }
        if (!eligibleAuthor(author) || carry(author, target)) return;
        // A different dimension gives a trace. A newly added creature may still be waiting for its chunk.
        AuthorMarks state = authorMarks(author);
        if (state == null) {
            clearAuthor(author, true);
            state = new AuthorMarks(author.level().dimension());
            ACTIVE.put(authorId, state);
        }
        var returned = SavedMark.returned(target, now, durationTicks(author)).forReturnTo(author, 0);
        addRestored(author, state, returned, now);
        state.changed();
        if (!returned.trace()) UNBOUND_AUTHORS.add(authorId);
        trimForStandContact(author, state.marks().containsKey(target.getUUID()));
        var stored = state.marks().get(target.getUUID());
        if (stored != null && stored.trace != null) {
            sync.accept(author, new MarksChange(List.of(stored.view(target.getUUID())), List.of()));
        }
    }

    @SubscribeEvent
    public static void onStandChange(TemporalSuspensionInvalidationEvent event) {
        if (event.reason() == TemporalSuspensionInvalidationEvent.Reason.STAND_CHANGE
                && TheWorldOverHeavenAddon.isTwoh(event.player())) {
            clearAuthor(event.player(), true);
        }
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        // Invulnerability and cancellation can bypass the post-damage event.
        if (!incoming.isEmpty()) {
            incoming = new WeakHashMap<>();
        }
        for (UUID id : List.copyOf(TRANSFERS.keySet())) {
            finishTransfer(id, null);
            Transfer failed = TRANSFERS.remove(id);
            if (failed != null) {
                clearTarget(failed.from, id, failed.departureId, failed.type, false);
            }
        }
        if (!EXPIRIES.isEmpty()) {
            expireMarks(event.getServer());
        }
        if (event.getServer().getTickCount() % 1200 == 0) {
            var offline = OfflineMarks.find(event.getServer());
            if (offline != null) offline.expire(event.getServer().overworld().getGameTime());
        }
        if (!UNBOUND_AUTHORS.isEmpty() && event.getServer().getTickCount() % BIND_INTERVAL_TICKS == 0) {
            bindRestored(event.getServer());
        }
        if (!RESTORE_TRIMS.isEmpty()) {
            finishRestores(event.getServer());
        }
        if (!BARRAGE_UPDATES.isEmpty()) {
            BARRAGE_UPDATES.forEach((authorId, targets) -> {
                AuthorMarks state = ACTIVE.get(authorId);
                ServerLevel level = state == null ? null : event.getServer().getLevel(state.dimension());
                ServerPlayer author = level == null ? null : loadedAuthor(level, authorId);
                if (author == null) return;
                var updates = new ArrayList<Mark>();
                for (UUID id : targets) {
                    var stored = state.marks().get(id);
                    if (stored != null) updates.add(stored.view(id));
                }
                if (!updates.isEmpty()) sync.accept(author, new MarksChange(updates, List.of()));
            });
            BARRAGE_UPDATES.clear();
        }
    }

    private static void expireMarks(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (EXPIRIES.getFirst().expiresAt() > now) {
            return;
        }
        Map<UUID, List<UUID>> expired = new HashMap<>();
        while (!EXPIRIES.isEmpty() && EXPIRIES.getFirst().expiresAt() <= now) {
            MarkExpiry entry = EXPIRIES.pollFirst();
            expired.computeIfAbsent(entry.authorId(), ignored -> new ArrayList<>()).add(entry.targetId());
        }
        expired.forEach((authorId, targets) -> {
            AuthorMarks state = ACTIVE.get(authorId);
            if (state == null) {
                return;
            }
            targets.removeIf(targetId -> {
                StoredMark mark = state.marks().get(targetId);
                return mark == null || mark.expiresAt() > now;
            });
            if (targets.isEmpty()) {
                return;
            }
            ServerLevel level = server.getLevel(state.dimension());
            remove(authorId, state, targets, level == null ? null : loadedAuthor(level, authorId));
        });
    }

    @SubscribeEvent
    public static void onStop(ServerStoppedEvent event) {
        incoming.clear();
        ACTIVE.clear();
        FULL_NOTICES.clear();
        BARRAGE_UPDATES.clear();
        UNBOUND_AUTHORS.clear();
        RESTORE_TRIMS.clear();
        AUTHORS_BY_TARGET.clear();
        TRANSFERS.clear();
        EXPIRIES.clear();
        revision = 0;
    }

    @Nullable
    private static ServerPlayer contactAuthor(DamageSource source) {
        if (!(source.getDirectEntity() instanceof StandEntity stand)) {
            return TouchAbilities.attacker(source);
        }
        return source.is(ModDamageTypes.STAND_ATTACK) && !source.is(DamageTypeTags.IS_PROJECTILE)
                && !source.is(DamageTypeTags.IS_EXPLOSION) && source.getEntity() == stand
                && TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType())
                && stand.getUser() instanceof ServerPlayer player ? player : null;
    }

    private static boolean eligibleAuthor(ServerPlayer author) {
        return author.isAlive() && (!author.isSpectator() || ConversionService.keepsOverwriteAccess(author))
                && TwohConfig.enabled() && TheWorldOverHeavenAddon.isTwoh(author);
    }

    private static boolean eligibleTarget(ServerPlayer author, LivingEntity target) {
        return target.isAlive() && sameLoadedTarget(author, target);
    }

    private static boolean sameLoadedTarget(ServerPlayer author, LivingEntity target) {
        return author != target && validTarget(target) && target.level() == author.level()
                && author.serverLevel().getEntity(target.getUUID()) == target;
    }

    private static boolean validTarget(LivingEntity target) {
        return !(target instanceof StandEntity) && !target.isRemoved() && !target.isSpectator()
                && !OverwriteReach.isObject(target) && !target.getType().is(IMMUNE);
    }

    @Nullable
    private static AuthorMarks authorMarks(ServerPlayer author) {
        AuthorMarks state = ACTIVE.get(author.getUUID());
        return state != null && state.dimension().equals(author.level().dimension()) ? state : null;
    }

    @Nullable
    private static LivingEntity loadedTarget(ServerPlayer author, UUID targetId, StoredMark stored) {
        return stored.trace == null && author.serverLevel().getEntity(targetId) instanceof LivingEntity target
                && author != target && stored.entityId == target.getId() && validTarget(target) ? target : null;
    }

    private static Contact capture(ServerPlayer author, LivingEntity target,
            ProfilerFiller profiler, Supplier<Vec3> hitPosition) {
        UUID identity = target.getUUID();
        long now = author.server.overworld().getGameTime();
        profiler.incrementCounter("markLookups");
        AuthorMarks state = authorMarks(author);
        StoredMark stored = state == null ? null : state.marks().get(identity);
        if (stored != null && now >= stored.expiresAt()) {
            forget(author, identity);
            stored = null;
        }
        return new Contact(author.getUUID(), identity, target.getId(), now,
                stored == null || stored.trace != null || stored.entityId != target.getId() ? hitPosition.get() : null);
    }

    private static Vec3 damageHitPosition(ServerPlayer author, LivingEntity hurt, DamageSource source) {
        var direct = source.getDirectEntity();
        if (direct instanceof StandEntity stand && stand.getCurStandAction() != null) {
            var aim = stand.getCurStandAction().getTaskTarget(hurt.level());
            if (aim.getEntity() == hurt && aim.getClipPos().isPresent()) {
                return clampToTarget(hurt, aim.getClipPos().get());
            }
        }
        return clampToTarget(hurt, direct != null ? direct.getEyePosition() : author.getEyePosition());
    }

    private static Vec3 clampToTarget(LivingEntity target, Vec3 point) {
        AABB box = target.getBoundingBox();
        return new Vec3(Mth.clamp(point.x, box.minX, box.maxX), Mth.clamp(point.y, box.minY, box.maxY),
                Mth.clamp(point.z, box.minZ, box.maxZ));
    }

    /** Shared by direct Stand contacts and the mark on the Stand's user. */
    public static long durationTicks(ServerPlayer author) {
        return TwohConfig.markDurationTicks(CorpsePower.partIds(author).size());
    }

    /** Called only when the existing held-part publication gains a stage. Never renew a dead mark. */
    public static void extendForParts(ServerPlayer author) {
        StandOverwriteMarks.extendForParts(author);
        AuthorMarks state = authorMarks(author);
        if (state == null) return;
        long now = author.server.overworld().getGameTime();
        long duration = durationTicks(author);
        var updates = new ArrayList<Mark>();
        state.marks().forEach((targetId, mark) -> {
            if (duration <= mark.duration || now >= mark.expiresAt()) return;
            unschedule(author.getUUID(), targetId, mark);
            mark.duration = duration;
            schedule(author.getUUID(), targetId, mark);
            updates.add(mark.view(targetId));
        });
        if (!updates.isEmpty()) {
            state.changed();
            sync.accept(author, new MarksChange(updates, List.of()));
        }
    }

    public static int capacity(ServerPlayer author) {
        int base = TwohConfig.maxEntityMarks();
        return base == TwohConfig.UNLIMITED ? base
                : (int) Math.min(Integer.MAX_VALUE, Math.round(TwohCorpsePower.of(author).scaled(base, 4)));
    }

    private static boolean commit(ServerPlayer author, LivingEntity target, Contact contact, ProfilerFiller profiler,
            boolean barrage, boolean announce) {
        if (!eligibleAuthor(author) || !sameLoadedTarget(author, target)) {
            return false;
        }
        UUID authorId = author.getUUID();
        UUID targetId = contact.targetId();
        AuthorMarks state = ACTIVE.get(authorId);
        if (state != null && !state.dimension().equals(author.level().dimension())) {
            clearAuthor(author, true);
            state = null;
        }
        if (state == null) {
            state = new AuthorMarks(author.level().dimension());
            ACTIVE.put(authorId, state);
        }
        StoredMark previous = state.marks().get(targetId);
        boolean unlisted = previous == null;
        boolean added = previous == null || previous.trace != null || previous.entityId != contact.entityId();
        long oldExpiry = previous == null ? -1 : previous.expiresAt();
        if (previous != null) unschedule(authorId, targetId, previous);
        if (added || !state.marks().lastEntry().getKey().equals(targetId)) {
            state.changed();
        }
        if (added) {
            previous = new StoredMark(contact.entityId(), contact.gameTime());
            AUTHORS_BY_TARGET.computeIfAbsent(targetId, ignored -> new HashSet<>()).add(authorId);
        } else {
            previous.contactGameTime = contact.gameTime();
        }
        long duration = durationTicks(author);
        previous.duration = Math.max(previous.duration, duration);
        schedule(authorId, targetId, previous);
        previous.contactOrder = StandOverwriteMarks.nextContactOrder();
        state.marks().putLast(targetId, previous);

        List<UUID> removed = new ArrayList<>();
        // Before the first held-part scan after login the capacity reads as zero parts; finishRestores trims then.
        if (!RESTORE_TRIMS.containsKey(authorId)) {
            boolean evicted = trimSharedCapacity(author, state, removed);
            if (state.marks().containsKey(targetId)) {
                noticeFull(author, unlisted, evicted);
            }
        }
        boolean changed = added || previous.expiresAt() != oldExpiry;
        if (changed || !removed.isEmpty()) {
            profiler.incrementCounter("markDifferences");
            if (barrage && !added && removed.isEmpty()) {
                BARRAGE_UPDATES.computeIfAbsent(authorId, ignored -> new HashSet<>()).add(targetId);
            } else {
                sync.accept(author, new MarksChange(changed && state.marks().containsKey(targetId)
                        ? List.of(previous.view(targetId)) : List.of(), removed));
            }
        }
        if (announce && added && state.marks().containsKey(targetId)) {
            Vec3 position = contact.hitPosition();
            TwohPayloads.initialMark(author, target, position != null ? position : target.getBoundingBox().getCenter());
        }
        return true;
    }

    /** Called when an existing Stand author's capacity may have changed. */
    public static void trimForStand(ServerPlayer author) {
        dropOverLimit(author);
    }

    /**
     * Called after a Stand contact, {@code added} when it put a new mark on the list: a full list makes room by dropping
     * the oldest mark and says so.
     */
    public static void trimForStandContact(ServerPlayer author, boolean added) {
        noticeFull(author, added, dropOverLimit(author));
    }

    private static boolean dropOverLimit(ServerPlayer author) {
        AuthorMarks state = authorMarks(author);
        List<UUID> removed = new ArrayList<>();
        boolean evicted = trimSharedCapacity(author, state, removed);
        if (state != null) {
            publishRemoval(author.getUUID(), state, removed, author);
        }
        return evicted;
    }

    /** One notice for a full list, however many marks follow: the next once a new mark has found room, or at another limit. */
    private static void noticeFull(ServerPlayer author, boolean added, boolean evicted) {
        if (evicted) {
            int capacity = capacity(author);
            if (!Objects.equals(FULL_NOTICES.put(author.getUUID(), capacity), capacity)) {
                author.displayClientMessage(Component.translatable("message.rotp_twoh.marks_full", capacity), true);
            }
        } else if (added) {
            FULL_NOTICES.remove(author.getUUID());
        }
    }

    /** Whether the shared capacity dropped any living or Stand mark. */
    private static boolean trimSharedCapacity(ServerPlayer author, @Nullable AuthorMarks state, List<UUID> removed) {
        int capacity = capacity(author);
        if (capacity == TwohConfig.UNLIMITED) {
            return false;
        }
        if (state == null) {
            return StandOverwriteMarks.trimToCapacity(author, () -> Long.MAX_VALUE, () -> {}, () -> 0);
        }
        var marks = state.marks();
        int before = removed.size();
        Runnable forgetOldest = () -> {
            UUID oldest = marks.firstEntry().getKey();
            removeMark(author.getUUID(), state, oldest);
            removed.add(oldest);
        };
        boolean standDropped = StandOverwriteMarks.trimToCapacity(author,
                () -> marks.isEmpty() ? Long.MAX_VALUE : marks.firstEntry().getValue().contactOrder,
                forgetOldest, marks::size);
        while (marks.size() > capacity) {
            forgetOldest.run();
        }
        return standDropped || removed.size() > before;
    }

    private static void clearAuthor(ServerPlayer author, boolean notify) {
        UUID authorId = author.getUUID();
        AuthorMarks state = ACTIVE.remove(authorId);
        if (state == null) {
            return;
        }
        state.marks().forEach((targetId, mark) -> unlinkMark(authorId, targetId, mark));
        if (notify) {
            sync.accept(author, new MarksChange(List.of(), List.copyOf(state.marks().keySet())));
        }
    }

    private static void keepTracesOnRealmTravel(ServerPlayer author) {
        UUID authorId = author.getUUID();
        AuthorMarks prior = ACTIVE.get(authorId);
        if (prior == null) {
            return;
        }
        List<UUID> previousTargets = List.copyOf(prior.marks().keySet());
        for (UUID targetId : previousTargets) {
            finishTransfer(targetId, null, author);
        }
        AuthorMarks state = new AuthorMarks(author.level().dimension());
        long now = author.server.overworld().getGameTime();
        prior.marks().forEach((targetId, stored) -> {
            if (stored.trace != null && now < stored.expiresAt()) {
                state.marks().put(targetId, stored);
            } else {
                unlinkMark(authorId, targetId, stored);
            }
        });
        if (state.marks().isEmpty()) {
            ACTIVE.remove(authorId);
        } else {
            state.changed();
            ACTIVE.put(authorId, state);
        }
        List<Mark> retained = state.marks().entrySet().stream()
                .map(entry -> entry.getValue().view(entry.getKey())).toList();
        List<UUID> removed = previousTargets.stream().filter(id -> !state.marks().containsKey(id)).toList();
        sync.accept(author, new MarksChange(retained, removed));
    }

    private static void finishTransfer(UUID targetId, @Nullable LivingEntity leaving) {
        finishTransfer(targetId, leaving, null);
    }

    private static void finishTransfer(UUID targetId, @Nullable LivingEntity leaving,
            @Nullable ServerPlayer transitioningAuthor) {
        Transfer transfer = TRANSFERS.get(targetId);
        LivingEntity target = transfer == null ? null : transfer.arrival.get();
        if (target == null || !(target.level() instanceof ServerLevel to)) {
            return;
        }
        // The join event precedes registration. A matching leave also proves registration, even if lookup is gone.
        if (target != leaving && !target.isAddedToLevel()) {
            return;
        }
        TRANSFERS.remove(targetId);
        Set<UUID> authors = AUTHORS_BY_TARGET.get(targetId);
        if (authors == null) {
            return;
        }
        var server = to.getServer();
        for (UUID authorId : List.copyOf(authors)) {
            AuthorMarks state = ACTIVE.get(authorId);
            StoredMark stored = state == null ? null : state.marks().get(targetId);
            if (stored == null || !tracks(state, stored, transfer.from, transfer.departureId, transfer.type)) {
                continue;
            }
            ServerLevel authorLevel = server.getLevel(state.dimension());
            boolean transitioning = transitioningAuthor != null && authorId.equals(transitioningAuthor.getUUID());
            ServerPlayer author = transitioning ? transitioningAuthor
                    : authorLevel == null ? null : loadedAuthor(authorLevel, authorId);
            if (author == null || target.isSpectator() || !target.isAlive() && target != leaving
                    || transfer.leftAt >= stored.expiresAt()) {
                remove(authorId, state, List.of(targetId), transitioning ? null : author);
                continue;
            }
            stored.entityId = target.getId();
            if (to == authorLevel) {
                setTrace(authorId, targetId, stored, null);
            } else {
                long expires = stored.trace == null ? transfer.leftAt + TwohCorpsePower.of(author).traceTicks()
                        : stored.trace.expiresAt();
                var info = new TraceInfo(target.getName(), BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()),
                        target instanceof ServerPlayer, to.dimension().location(), expires);
                setTrace(authorId, targetId, stored, new Trace(to.dimension(), info));
            }
            state.changed();
            if (!transitioning) {
                sync.accept(author, new MarksChange(List.of(stored.view(targetId)), List.of()));
            }
        }
    }

    private static int remove(UUID authorId, AuthorMarks state, Collection<UUID> targets, @Nullable ServerPlayer author) {
        List<UUID> removed = new ArrayList<>();
        for (UUID targetId : targets) {
            if (!removeMark(authorId, state, targetId)) {
                continue;
            }
            removed.add(targetId);
        }
        publishRemoval(authorId, state, removed, author);
        return removed.size();
    }

    private static void clearTarget(ServerLevel level, LivingEntity target, boolean unloading) {
        clearTarget(level, target.getUUID(), target.getId(), EntityType.getKey(target.getType()), unloading);
    }

    private static void clearTarget(ServerLevel level, UUID targetId, int entityId, ResourceLocation type, boolean unloading) {
        Set<UUID> authors = AUTHORS_BY_TARGET.get(targetId);
        if (authors == null) {
            return;
        }
        for (UUID authorId : List.copyOf(authors)) {
            AuthorMarks state = ACTIVE.get(authorId);
            StoredMark stored = state == null ? null : state.marks().get(targetId);
            if (stored != null && tracks(state, stored, level, entityId, type) && (!unloading || stored.trace == null)) {
                removeMark(authorId, state, targetId);
                ServerLevel authorLevel = level.getServer().getLevel(state.dimension());
                publishRemoval(authorId, state, List.of(targetId),
                        authorLevel == null ? null : loadedAuthor(authorLevel, authorId));
            }
        }
    }

    private static boolean tracks(AuthorMarks state, StoredMark stored, ServerLevel level, int entityId,
            ResourceLocation type) {
        return stored.trace == null ? state.dimension().equals(level.dimension()) && stored.entityId == entityId
                : stored.trace.dimension().equals(level.dimension()) && stored.trace.info().type().equals(type);
    }

    private static boolean removeMark(UUID authorId, AuthorMarks state, UUID targetId) {
        StoredMark removed = state.marks().remove(targetId);
        if (removed == null) {
            return false;
        }
        unlinkMark(authorId, targetId, removed);
        state.changed();
        return true;
    }

    private static void unlinkMark(UUID authorId, UUID targetId, StoredMark mark) {
        unschedule(authorId, targetId, mark);
        removeIndex(authorId, targetId);
    }

    private static void setTrace(UUID authorId, UUID targetId, StoredMark mark, @Nullable Trace trace) {
        unschedule(authorId, targetId, mark);
        mark.trace = trace;
        schedule(authorId, targetId, mark);
    }

    private static void unschedule(UUID authorId, UUID targetId, StoredMark mark) {
        if (mark.expiresAt() != Long.MAX_VALUE) {
            EXPIRIES.remove(new MarkExpiry(mark.expiresAt(), authorId, targetId));
        }
    }

    private static void schedule(UUID authorId, UUID targetId, StoredMark mark) {
        if (mark.expiresAt() != Long.MAX_VALUE) {
            EXPIRIES.add(new MarkExpiry(mark.expiresAt(), authorId, targetId));
        }
    }

    private static void removeIndex(UUID authorId, UUID targetId) {
        Set<UUID> authors = AUTHORS_BY_TARGET.get(targetId);
        if (authors != null) {
            authors.remove(authorId);
            if (authors.isEmpty()) {
                AUTHORS_BY_TARGET.remove(targetId);
            }
        }
    }

    @Nullable
    private static ServerPlayer loadedAuthor(ServerLevel level, UUID authorId) {
        return level.getEntity(authorId) instanceof ServerPlayer player ? player : null;
    }

    private static void publishRemoval(UUID authorId, AuthorMarks state, List<UUID> removed,
            @Nullable ServerPlayer author) {
        publishRemoval(authorId, state, removed, author, false);
    }

    private static void publishRemoval(UUID authorId, AuthorMarks state, List<UUID> removed,
            @Nullable ServerPlayer author, boolean invalidated) {
        if (!removed.isEmpty()) {
            if (state.marks().isEmpty()) {
                ACTIVE.remove(authorId);
            }
            if (author != null) {
                sync.accept(author, new MarksChange(List.of(), removed, invalidated));
            }
        }
    }

    private static ProfilerFiller profiler(ServerLevel level) {
        return testProfiler == null ? level.getProfiler() : ProfilerFiller.tee(level.getProfiler(), testProfiler);
    }

    static void withProfiler(ProfilerFiller profiler, Runnable operation) {
        var previous = testProfiler;
        testProfiler = profiler;
        try {
            operation.run();
        } finally {
            testProfiler = previous;
        }
    }

    record StoreSizes(int holders, int marks, int indexedTargets, int indexedHolders, int pendingDamage) {}

    static StoreSizes storeSizes() {
        return new StoreSizes(ACTIVE.size(), ACTIVE.values().stream().mapToInt(state -> state.marks().size()).sum(),
                AUTHORS_BY_TARGET.size(), AUTHORS_BY_TARGET.values().stream().mapToInt(Set::size).sum(), incoming.size());
    }
}
