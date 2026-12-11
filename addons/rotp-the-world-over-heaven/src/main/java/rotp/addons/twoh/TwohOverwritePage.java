package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.common.collect.BiMap;
import com.google.common.collect.HashBiMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.TwohOverwriteRuntime.UserState;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.Key;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites;
import rotp.addons.twoh.worldrules.WorldRuleViews.WorldEffect;
import rotp.core.api.stand.WorldEffects;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;

final class TwohOverwritePage {
    private static final int IDLE_TICKS = 600;
    private static final int MAX_OPEN_TICKS = 6_000;
    private static final int RENEWAL_WINDOW_TICKS = 600;
    private static final int EXPIRY_SYNC_TICKS = 100;
    private static final int REFRESH_ROWS = 64;
    private final SessionNonce nonce = SessionNonce.from(UUID.randomUUID());
    private final ResourceKey<Level> dimension;
    private final long deadline;
    private final boolean renewal;
    private long expiry;
    private long sentExpiry;
    private final @Nullable UUID aimed;
    private final @Nullable OverwriteTargetLock object;
    private final long worldRevision = rotp.addons.twoh.worldrules.WorldRuleCatalog.revision();
    private final List<WorldRuleDefinition> worldDefinitions = WorldRuleViews.definitions();
    private final Map<Integer, Long> issuedZones = new LinkedHashMap<>();
    private List<WorldZone> shownZones = List.of();
    private final Map<Integer, WorldEffectOverwrites.Lock> issuedEffects = new LinkedHashMap<>();
    private List<WorldEffect> shownEffects = List.of();
    private final BiMap<Integer, UUID> marks = HashBiMap.create();
    private final BiMap<Integer, Key> stands = HashBiMap.create();
    private final Map<Key, BiMap<UUID, Integer>> standRestores = new HashMap<>();
    private int nextStand;
    private final BiMap<Integer, UUID> dead = HashBiMap.create();
    private final Map<UUID, BiMap<UUID, Integer>> livingRestores = new HashMap<>();
    private final BiMap<UUID, Integer> objectRestores = HashBiMap.create();
    private int nextMark;
    private int nextDead;
    private int nextRestore;
    private int markOffset;
    private int standOffset;
    private int deadOffset;
    private int initialPagesRemaining;
    private List<AuthoredState> shownAuthored = List.of();

    TwohOverwritePage(ServerPlayer player, @Nullable LivingEntity aimedAt, @Nullable OverwriteTargetLock object) {
        this(player, aimedAt, object, false);
    }

    private TwohOverwritePage(ServerPlayer player, @Nullable LivingEntity aimedAt, @Nullable OverwriteTargetLock object,
            boolean renewal) {
        dimension = player.level().dimension();
        long openedAt = player.level().getGameTime();
        deadline = openedAt + MAX_OPEN_TICKS;
        sentExpiry = expiry = openedAt + IDLE_TICKS;
        this.renewal = renewal;
        aimed = aimedAt == null ? null : aimedAt.getUUID();
        this.object = object;
    }

    boolean withinRenewalWindow(ServerPlayer player) {
        return deadline - player.level().getGameTime() <= RENEWAL_WINDOW_TICKS;
    }

    TwohOverwritePage renewed(ServerPlayer player, @Nullable StandEntity stand) {
        var level = player.serverLevel();
        var target = aimed == null ? null : level.getEntity(aimed);
        LivingEntity currentAim = target instanceof LivingEntity living && OverwriteMarks.canContact(player, living)
                ? living : null;
        OverwriteTargetLock currentObject = object != null
                && object.revalidate(level, stand, TargetKind.CROSSHAIR, TwohOverwriteRuntime.objectReach()).present()
                ? object : null;
        var next = new TwohOverwritePage(player, currentAim, currentObject, true);
        // Preserve selection IDs for surviving targets. Opening recalculates rows and drops stale targets.
        next.marks.putAll(marks);
        next.dead.putAll(dead);
        next.stands.putAll(stands);
        next.nextMark = nextMark;
        next.nextDead = nextDead;
        next.nextStand = nextStand;
        return next;
    }

    SessionNonce nonce() {
        return nonce;
    }

    boolean matches(ServerPlayer player, SessionNonce given) {
        return nonce.equals(given) && alive(player);
    }

    boolean alive(ServerPlayer player) {
        return player.level().dimension().equals(dimension) && expiry > player.level().getGameTime()
                && worldRevision == rotp.addons.twoh.worldrules.WorldRuleCatalog.revision();
    }

    long expiresAt() {
        return expiry;
    }

    boolean renew(ServerPlayer player) {
        expiry = Math.max(expiry, Math.min(deadline, player.level().getGameTime() + IDLE_TICKS));
        return expiry - sentExpiry >= EXPIRY_SYNC_TICKS;
    }

    @Nullable TwohWorldRuleOrder resolveWorldRule(WorldOrder wire) {
        return worldRevision == rotp.addons.twoh.worldrules.WorldRuleCatalog.revision()
                ? TwohWorldRuleOrder.fromWire(worldDefinitions, wire) : null;
    }

    @Nullable Bound resolve(TargetRef row) {
        return switch (row.kind()) {
            case MARK -> marks.containsKey(row.row()) ? new Bound(TargetKind.MARK, marks.get(row.row()), false) : null;
            case DEAD -> dead.containsKey(row.row()) ? new Bound(TargetKind.DEAD, dead.get(row.row()), false) : null;
            case STAND -> stands.containsKey(row.row()) ? Bound.stand(stands.get(row.row())) : null;
            case CROSSHAIR, CROSSHAIR_FRONT -> row.row() == -1 ? objectBinding(row.kind()) : null;
            case WORLD -> row.row() == -1 ? new Bound(row.kind(), null, false) : resolveWorldEffect(row.row());
            case SELF, HELD_MAIN, HELD_OFF -> new Bound(row.kind(), null, false);
            default -> null;
        };
    }

    private @Nullable Bound objectBinding(TargetKind kind) {
        return object == null || kind == TargetKind.CROSSHAIR_FRONT && object.front() == null
                ? null : Bound.object(kind, object);
    }

    TargetRef ref(Bound binding) {
        if (binding.object() != null) {
            return binding.equals(objectBinding(binding.kind())) ? new TargetRef(binding.kind(), -1) : TargetRef.NONE;
        }
        if (binding.worldEffect() != null) {
            int row = existing(issuedEffects, binding.worldEffect());
            return row < 0 ? TargetRef.NONE : new TargetRef(TargetKind.WORLD, row);
        }
        if (binding.standKey() != null) {
            int row = stands.inverse().getOrDefault(binding.standKey(), -1);
            return row < 0 ? TargetRef.NONE : new TargetRef(TargetKind.STAND, row);
        }
        BiMap<Integer, UUID> rows = binding.kind() == TargetKind.MARK ? marks : dead;
        if (binding.kind() != TargetKind.MARK && binding.kind() != TargetKind.DEAD) {
            return new TargetRef(binding.kind(), -1);
        }
        int row = binding.identity() == null ? -1 : rows.inverse().getOrDefault(binding.identity(), -1);
        return row < 0 ? TargetRef.NONE : new TargetRef(binding.kind(), row);
    }

    Map<UUID, Integer> livingRestoreRows(LivingEntity target, List<UUID> records) {
        return restoreRows(livingRestores, target.getUUID(), records);
    }

    Map<UUID, Integer> standRestoreRows(Key target, List<UUID> records) {
        return restoreRows(standRestores, target, records);
    }

    @Nullable UUID livingRestoreId(LivingEntity target, int index) {
        return restoreId(livingRestores.get(target.getUUID()), index);
    }

    @Nullable UUID standRestoreId(Key target, int index) {
        return restoreId(standRestores.get(target), index);
    }

    int objectRestoreRow(UUID record) {
        return objectRestores.computeIfAbsent(record, ignored -> objectRestores.size());
    }

    @Nullable UUID objectRestoreId(UUID entity, int index) {
        return object != null && entity.equals(object.selection().entity()) ? restoreId(objectRestores, index) : null;
    }

    private <K> Map<UUID, Integer> restoreRows(Map<K, BiMap<UUID, Integer>> entries, K target, List<UUID> records) {
        var rows = entries.computeIfAbsent(target, ignored -> HashBiMap.create());
        rows.keySet().retainAll(new HashSet<>(records));
        records.forEach(record -> rows.computeIfAbsent(record, ignored -> nextRestore++));
        return rows;
    }

    private static @Nullable UUID restoreId(@Nullable BiMap<UUID, Integer> rows, int index) {
        return rows == null ? null : rows.inverse().get(index);
    }

    OverwritePagePayload open(ServerPlayer player, UserState state) {
        return open(player, state, false);
    }

    OverwritePagePayload openPaged(ServerPlayer player, UserState state) {
        return open(player, state, true);
    }

    private OverwritePagePayload open(ServerPlayer player, UserState state, boolean paged) {
        Rows rows = rows(player, state, paged, paged, true);
        initialPagesRemaining = paged ? rows.initialPagesRemaining() : 0;
        TargetRef initial = aimed == null ? TargetRef.NONE : ref(new Bound(TargetKind.MARK, aimed, false));
        var crosshair = object == null ? null : TwohOverwriteView.crosshair(player, state, this, object, renewal);
        if (initial.equals(TargetRef.NONE) && crosshair != null) {
            initial = new TargetRef(TargetKind.CROSSHAIR, -1);
        }
        var armed = TwohOverwriteOrder.armed(player);
        shownAuthored = TwohOverwriteView.authored(player);
        return new OverwritePagePayload(nonce, expiry, dimension.location(), initial, rows.marks(), rows.dead(),
                crosshair, TwohRealm.isInOwnRealm(player), rows.self(), TwohOverwriteView.item(player, false),
                TwohOverwriteView.item(player, true), world(player), shownAuthored, TwohOverwriteView.processes(player),
                TwohOverwriteOrder.presets(player), armed == null ? null : armed.wire(-1), TwohSoulEnergy.get(player),
                rows.stands(), renewal);
    }

    OverwritePageUpdatePayload update(ServerPlayer player, UserState state) {
        return update(player, state, hasInitialPageBacklog());
    }

    OverwritePageUpdatePayload refresh(ServerPlayer player, UserState state) {
        return update(player, state, true);
    }

    boolean hasInitialPageBacklog() {
        return initialPagesRemaining > 0;
    }

    private OverwritePageUpdatePayload update(ServerPlayer player, UserState state, boolean periodic) {
        var previousMarks = List.copyOf(marks.keySet());
        var previousDead = List.copyOf(dead.keySet());
        var previousStands = List.copyOf(stands.keySet());
        boolean loading = periodic && initialPagesRemaining > 0;
        Rows rows = rows(player, state, periodic, loading, false);
        if (loading) initialPagesRemaining--;
        var removedMarks = previousMarks.stream().filter(index -> !marks.containsKey(index)).toList();
        var removedDead = previousDead.stream().filter(index -> !dead.containsKey(index)).toList();
        var removedStands = previousStands.stream().filter(index -> !stands.containsKey(index)).toList();
        var armed = TwohOverwriteOrder.armed(player);
        var crosshair = object == null ? null : TwohOverwriteView.crosshairStatus(player, state, object);
        var authored = TwohOverwriteView.authored(player);
        boolean replaceAuthored = !periodic || !authored.equals(shownAuthored);
        shownAuthored = authored;
        sentExpiry = expiry;
        return new OverwritePageUpdatePayload(nonce, rows.marks(), removedMarks, rows.dead(), removedDead,
                crosshair, TwohRealm.isInOwnRealm(player), rows.self(), TwohOverwriteView.item(player, false),
                TwohOverwriteView.item(player, true), world(player), replaceAuthored ? authored : List.of(),
                TwohOverwriteView.processes(player),
                TwohOverwriteOrder.presets(player), armed == null ? null : armed.wire(-1), TwohSoulEnergy.get(player),
                rows.stands(), removedStands, expiry, replaceAuthored);
    }

    record WorldRestore(int row, long zone, @Nullable OverwriteTargetLock target) {}

    @Nullable WorldRestore resolveWorldRestore(int row) {
        if (row < 0 || row >= shownZones.size()) return null;
        long shown = shownZones.get(row).id();
        // An older click on this row must never undo a different inscription after a page refresh.
        Long first = issuedZones.get(row);
        return first == null || first != shown ? null : new WorldRestore(row, shown, object);
    }

    private @Nullable Bound resolveWorldEffect(int row) {
        if (row < 0 || row >= shownEffects.size()) return null;
        var first = issuedEffects.get(row);
        // A changed list must not silently redirect a request to a different occurrence.
        return first != null && first.key().equals(shownEffects.get(row).key()) ? Bound.worldEffect(first) : null;
    }

    static @Nullable BlockPos worldTarget(ServerPlayer player, @Nullable OverwriteTargetLock lock) {
        if (lock == null || lock.selection().kind() != CrosshairKind.BLOCK) return null;
        var target = lock.revalidate(player.serverLevel(), TwohOverwriteRuntime.standFor(player),
                TargetKind.CROSSHAIR, TwohOverwriteRuntime.objectReach());
        return target.code() == Code.OK ? target.position() : null;
    }

    private WorldView world(ServerPlayer player) {
        var view = WorldRuleViews.worldPage(player, worldTarget(player, object));
        shownZones = view.zones();
        for (int row = 0; row < shownZones.size(); row++) {
            issuedZones.putIfAbsent(row, shownZones.get(row).id());
        }
        Map<WorldEffects.Key, WorldEffects.Entry> entries = new HashMap<>();
        WorldEffectOverwrites.list(player).forEach(entry -> entries.put(entry.key(), entry));
        shownEffects = view.effects().stream().filter(effect -> entries.containsKey(effect.key())).toList();
        for (int row = 0; row < shownEffects.size(); row++) {
            issuedEffects.putIfAbsent(row, new WorldEffectOverwrites.Lock(dimension, shownEffects.get(row).key()));
        }
        var names = shownEffects.stream().map(effect -> entries.get(effect.key()).name()).toList();
        return new WorldView(view.zones(), view.rules(), view.dimensionCount(), view.restores(), shownEffects,
                view.ownRules(), view.pricing(), names, view.revision());
    }

    private Rows rows(ServerPlayer player, UserState state, boolean periodic, boolean loading, boolean opening) {
        var current = OverwriteMarks.marks(player);
        var deaths = ReviveRecords.get(player.server).deadFor(player.getUUID());
        var markedIds = new HashSet<UUID>();
        current.forEach(mark -> markedIds.add(mark.targetId()));
        var erased = DisplacedPlayers.rows(player);
        Map<UUID, RecordView> livingConversions = new HashMap<>();
        List<RecordView> vessels = new ArrayList<>();
        for (var conversion : ConversionService.recordsFor(player)) {
            if (TwohOverwriteView.conversionMatchesVessel(player, conversion)) {
                vessels.add(conversion);
            }
            else {
                UUID target = conversion.player() ? conversion.subject() : conversion.site().entity();
                if (target != null) livingConversions.put(target, conversion);
            }
        }
        marks.values().retainAll(markedIds);
        markedIds.add(player.getUUID());
        livingRestores.keySet().retainAll(markedIds);

        List<MarkRow> shownMarks = new ArrayList<>();
        var markWindow = new RefreshWindow(markOffset, current.size(), periodic);
        markOffset = markWindow.next();
        int markIndex = 0;
        for (var mark : current.reversed()) {
            int row = marks.inverse().getOrDefault(mark.targetId(), -1);
            boolean inWindow = markWindow.includes(markIndex++);
            if (!inWindow && (loading || row >= 0) && !((opening || row < 0) && mark.targetId().equals(aimed))) continue;
            LivingEntity target = OverwriteMarks.resolve(player, mark);
            var trace = target == null ? OverwriteMarks.traceInfo(player, mark.targetId()) : null;
            if (target == null && trace == null) continue;
            if (row < 0) {
                row = nextMark++;
                marks.put(row, mark.targetId());
            }
            shownMarks.add(trace != null ? TwohOverwriteView.trace(player, state, row, mark.targetId(), trace)
                    : TwohOverwriteView.mark(player, state, row, target, this, livingConversions.get(target.getUUID())));
        }
        List<DeadRow> shownDead = new ArrayList<>();
        var shownDeadIds = new HashSet<UUID>();
        var deadWindow = new RefreshWindow(deadOffset, deaths.size() + erased.size() + vessels.size(), periodic);
        deadOffset = deadWindow.next();
        int deadIndex = 0;
        for (var record : deaths) {
            boolean inWindow = deadWindow.includes(deadIndex++);
            boolean issued = dead.containsValue(record.id());
            if (!inWindow && (loading || issued)) {
                if (issued) shownDeadIds.add(record.id());
                continue;
            }
            int row = deadRow(record.id());
            var view = TwohOverwriteView.dead(player, state, row, record);
            if (view != null) {
                shownDead.add(view);
                shownDeadIds.add(record.id());
            }
        }
        for (var record : erased) {
            boolean issued = dead.containsValue(record.id());
            if (deadWindow.includes(deadIndex++) || !loading && !issued) {
                shownDead.add(TwohOverwriteView.erased(player, state, deadRow(record.id()), record));
                shownDeadIds.add(record.id());
            } else if (issued) shownDeadIds.add(record.id());
        }
        for (var record : vessels) {
            boolean issued = dead.containsValue(record.id());
            if (deadWindow.includes(deadIndex++) || !loading && !issued) {
                shownDead.add(TwohOverwriteView.erasedConversion(player, state, deadRow(record.id()), record));
                shownDeadIds.add(record.id());
            } else if (issued) shownDeadIds.add(record.id());
        }
        dead.values().retainAll(shownDeadIds);
        var standMarks = StandOverwriteMarks.marks(player);
        var standRecords = StandOverwrites.authored(player).stream()
                .filter(record -> record.operation() == StandOverwrites.Operation.STAND_ERASE).toList();
        var standWindow = new RefreshWindow(standOffset, standMarks.size() + standRecords.size(), periodic);
        standOffset = standWindow.next();
        int left = Math.max(markWindow.remainingPages(), Math.max(deadWindow.remainingPages(), standWindow.remainingPages()));
        return new Rows(shownMarks, shownDead, TwohOverwriteView.self(player, state, this,
                livingConversions.get(player.getUUID())), standRows(player, state, standMarks, standRecords, standWindow, loading),
                left);
    }

    private List<StandRow> standRows(ServerPlayer player, UserState state,
            List<StandOverwriteMarks.Mark> marks, List<StandOverwrites.Row> authored,
            RefreshWindow window, boolean loading) {
        var live = new HashSet<Key>();
        var rows = new ArrayList<StandRow>();
        int index = 0;
        for (var mark : marks.reversed()) {
            boolean inWindow = window.includes(index++);
            var target = StandOverwriteMarks.resolve(player, mark.key());
            if (target == null) continue;
            live.add(mark.key());
            if (!inWindow && (loading || stands.containsValue(mark.key()))) continue;
            rows.add(TwohOverwriteView.stand(player, state, standRow(mark.key()), target, this));
        }
        for (var record : authored) {
            boolean inWindow = window.includes(index++);
            if (live.add(record.key())) {
                if (!inWindow && (loading || stands.containsValue(record.key()))) continue;
                rows.add(TwohOverwriteView.erasedStand(player, state, standRow(record.key()), record, this));
            }
        }
        // The holder uses the self interface without applying a mark to their own Stand.
        var self = StandOverwrites.target(player, TheWorldOverHeavenAddon.STAND_ID);
        if (self != null && live.add(self.key())) {
            rows.add(TwohOverwriteView.stand(player, state, standRow(self.key()), self, this));
        }
        stands.values().retainAll(live);
        standRestores.keySet().retainAll(live);
        return rows;
    }

    private int standRow(Key key) {
        int index = stands.inverse().getOrDefault(key, -1);
        if (index < 0) {
            index = nextStand++;
            stands.put(index, key);
        }
        return index;
    }

    private int deadRow(UUID identity) {
        int index = dead.inverse().getOrDefault(identity, -1);
        if (index < 0) {
            index = nextDead++;
            dead.put(index, identity);
        }
        return index;
    }

    private static <K> int existing(Map<Integer, K> rows, K identity) {
        for (var entry : rows.entrySet()) {
            if (entry.getValue().equals(identity)) {
                return entry.getKey();
            }
        }
        return -1;
    }

    private record Rows(List<MarkRow> marks, List<DeadRow> dead, SelfRow self, List<StandRow> stands,
            int initialPagesRemaining) {}

    /** Bulk openings include all rows. Periodic updates rotate the expensive view construction. */
    private record RefreshWindow(int offset, int size, boolean periodic) {
        boolean includes(int index) {
            return !periodic || index >= offset % size && index - offset % size < REFRESH_ROWS;
        }

        int next() {
            if (!periodic || size <= REFRESH_ROWS) return 0;
            int start = offset % size;
            return size - start <= REFRESH_ROWS ? 0 : start + REFRESH_ROWS;
        }

        int remainingPages() {
            return size == 0 ? 0 : (size - 1) / REFRESH_ROWS;
        }
    }
}
