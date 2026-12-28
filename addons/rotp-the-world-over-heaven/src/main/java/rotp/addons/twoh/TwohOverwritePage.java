package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.google.common.collect.BiMap;
import com.google.common.collect.HashBiMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.TwohOverwriteRuntime.UserState;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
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
import rotp.addons.twoh.overwrite.conversion.VesselLocations;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;

final class TwohOverwritePage {
    private static final int IDLE_TICKS = 600;
    private static final int MAX_OPEN_TICKS = 6_000;
    private static final int RENEWAL_WINDOW_TICKS = 600;
    private static final int EXPIRY_SYNC_TICKS = 100;
    private static final int REFRESH_ROWS = 64;
    private static final int PLACES_TICKS = 100;
    private final SessionNonce nonce = SessionNonce.from(UUID.randomUUID());
    private final ResourceKey<Level> dimension;
    private final long deadline;
    /** The page this one goes on from; null for one he opened. */
    private final @Nullable SessionNonce before;
    /** The row there whose target he changed by form. */
    private @Nullable TargetRef changed;
    private long expiry;
    private long sentExpiry;
    private final @Nullable UUID aimed;
    private final @Nullable OverwriteTargetLock object;
    private final int touch;
    /**
     * Whom he touched for these words, by every id he has had since: his bodies and the record that keeps him. Of all lists the
     * page has only the rows of these, until the rest is asked for; null when it has everything, as the book.
     */
    private @Nullable Set<UUID> about;
    /** The mark row of {@code aimed}, kept when the mark is gone; -1 until it has had one. */
    private int aimedRow = -1;
    /** The world time at which his mark on {@code aimed} last ended. */
    private long markEndedAt = Long.MIN_VALUE;
    private final long revision = OverwriteDefinitions.revision();
    private final @Nullable Became became;
    private static final int MAX_QUOTES = 256;
    /** The prices this page was told, by their ids: he may press for an earlier one, and each pays for one write. */
    private final Map<UUID, ExternalQuote> quotes = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, ExternalQuote> eldest) {
            return size() > MAX_QUOTES;
        }
    };

    /** {@code plan} is null once the price has paid for a write. */
    private record ExternalQuote(TargetRef target, Operation operation, @Nullable ExternalOverwrite.Plan plan) {}

    @Nullable TwohRaceRuntime.Told raceTold;

    /** What a change of form made of its target: someone he has marked, a thing or a block, or what keeps a body. */
    record Became(@Nullable UUID body, @Nullable OverwriteTargetLock thing, @Nullable UUID vessel) {
        static Became body(LivingEntity body) {
            return new Became(body.getUUID(), null, null);
        }

        static @Nullable Became thing(@Nullable OverwriteTargetLock thing) {
            return thing == null ? null : new Became(null, thing, null);
        }

        static Became vessel(UUID record) {
            return new Became(null, null, record);
        }
    }

    UUID quote(TargetRef target, Operation operation, ExternalOverwrite.Plan plan) {
        var id = UUID.randomUUID();
        quotes.put(id, new ExternalQuote(target, operation.withQuoteId(null), plan));
        return id;
    }

    /** The write this price was told for, once; null for a price that was told for something else or not by this page. */
    @Nullable ExternalOverwrite.Plan redeem(TargetRef target, Operation operation) {
        var quote = quoted(target, operation);
        if (quote == null) return null;
        quotes.put(operation.quoteId(), new ExternalQuote(target, quote.operation(), null));
        return quote.plan();
    }

    /** Whether this price has paid for its write already: the same press once more. */
    boolean paid(TargetRef target, Operation operation) {
        var quote = quoted(target, operation);
        return quote != null && quote.plan() == null;
    }

    private @Nullable ExternalQuote quoted(TargetRef target, Operation operation) {
        var quote = operation.quoteId() == null ? null : quotes.get(operation.quoteId());
        return quote != null && quote.target().equals(target) && quote.operation().equals(operation.withQuoteId(null))
                ? quote : null;
    }

    private final long worldRevision = rotp.addons.twoh.worldrules.WorldRuleCatalog.revision();
    private final List<WorldRuleDefinition> worldDefinitions = WorldRuleViews.definitions();
    // World rows are issued per zone and per effect, never reused while the page lives, like mark rows: a list that
    // shrinks or reorders keeps every row on its own zone, and an older click never lands on another.
    private final BiMap<Integer, Long> zoneRows = HashBiMap.create();
    private int nextZoneRow;
    private List<WorldZone> shownZones = List.of();
    private final BiMap<Integer, WorldEffectOverwrites.Lock> effectRows = HashBiMap.create();
    private int nextEffectRow;
    private List<WorldEffect> shownEffects = List.of();
    private final BiMap<Integer, UUID> marks = HashBiMap.create();
    private final BiMap<Integer, Key> stands = HashBiMap.create();
    /** The game time at which each listed mark runs out by itself: one that is gone before was taken away. */
    private final Map<UUID, Long> markEnds = new HashMap<>();
    private final Map<Key, Long> standEnds = new HashMap<>();
    private final Map<Key, BiMap<UUID, Integer>> standRestores = new HashMap<>();
    private int nextStand;
    private final BiMap<Integer, UUID> dead = HashBiMap.create();
    private final Map<UUID, BiMap<UUID, Integer>> livingRestores = new HashMap<>();
    private final BiMap<UUID, Integer> objectRestores = HashBiMap.create();
    private int nextMark;
    // Fallen and FORM commands still use the same opaque wire address space, never the same issued ID.
    private int nextDead;
    private final BiMap<Integer, UUID> restorable = HashBiMap.create();
    private final BiMap<Integer, UUID> registered = HashBiMap.create();
    private int nextRegistered;
    private int liveOffset;
    private int vesselOffset;
    private int nextRestore;
    private int markOffset;
    private int standOffset;
    private int deadOffset;
    private int initialPagesRemaining;
    private List<AuthoredState> shownAuthored = List.of();
    private long placesShownAt;
    /** One for all the pages that go on from the first. */
    private TwohCellPage cells = new TwohCellPage();

    /**
     * @param touch the number of the press whose target it shows in words beside it, and until {@link #rest} nothing else;
     *              {@link TouchPress#NO_FACTS} for the book. Pages that go on from this one keep it
     */
    TwohOverwritePage(ServerPlayer player, @Nullable LivingEntity aimedAt, @Nullable OverwriteTargetLock object, int touch) {
        this(player, aimedAt == null ? null : aimedAt.getUUID(), object, touch, null, null,
                touch == TouchPress.NO_FACTS ? null : new HashSet<>());
    }

    private TwohOverwritePage(ServerPlayer player, @Nullable UUID aimedAt, @Nullable OverwriteTargetLock object, int touch,
            @Nullable SessionNonce before, @Nullable Became became, @Nullable Set<UUID> about) {
        dimension = player.level().dimension();
        long openedAt = player.level().getGameTime();
        deadline = openedAt + MAX_OPEN_TICKS;
        sentExpiry = expiry = openedAt + IDLE_TICKS;
        this.before = before;
        this.became = became;
        aimed = aimedAt;
        this.object = object;
        this.touch = touch;
        this.about = about;
        if (about != null) {
            if (aimedAt != null) about.add(aimedAt);
            if (became != null && became.vessel() != null) about.add(became.vessel());
        }
    }

    int touch() {
        return touch;
    }

    /** The row of the one he touched for this page; null when that is somebody else, or this is the book. */
    @Nullable TargetRef touchedBeing(@Nullable UUID being) {
        if (touch == TouchPress.NO_FACTS || aimed == null || !aimed.equals(being)) return null;
        return aimedRow < 0 ? TargetRef.NONE : new TargetRef(TargetKind.MARK, aimedRow);
    }

    /** The row of what he touched for this page, if a press of the key or of the strip has written on just that; else null. */
    @Nullable TargetRef touched(@Nullable Bound written) {
        if (touch == TouchPress.NO_FACTS || written == null || written.kind() != TargetKind.CROSSHAIR) return null;
        if (written.object() == null) return touchedBeing(written.identity());
        return object != null && object.isSame(written.object()) ? new TargetRef(TargetKind.CROSSHAIR, -1) : null;
    }

    /** Whether he touched this one for this page, and still had the mark on it as this tick began or the page {@link #holds} it. */
    boolean wasOn(ServerPlayer player, LivingEntity body) {
        return touchedBeing(body.getUUID()) != null && (markEndedAt == player.level().getGameTime()
                || OverwriteMarks.hasMark(player, body) || holds(player, body.getUUID()));
    }

    void markEnded(ServerPlayer player, UUID target) {
        if (target.equals(aimed)) markEndedAt = player.level().getGameTime();
    }

    boolean withinRenewalWindow(ServerPlayer player) {
        return deadline - player.level().getGameTime() <= RENEWAL_WINDOW_TICKS;
    }

    TwohOverwritePage renewed(ServerPlayer player, @Nullable StandEntity stand) {
        return renewed(player, stand, null);
    }

    /**
     * The page after a change of form: it goes on with what {@code written} became, a new body in the row of the old one. One
     * that has no mark is held like one whose mark has run out.
     */
    TwohOverwritePage following(ServerPlayer player, @Nullable StandEntity stand, TargetRef written, Became became) {
        var next = renewed(player, stand, became);
        if (became.body() != null && written.kind() == TargetKind.MARK) {
            next.marks.forcePut(written.row(), became.body());
            if (player.serverLevel().getEntity(became.body()) instanceof LivingEntity body && !OverwriteMarks.hasMark(player, body)) {
                next.markEnds.put(became.body(), player.server.overworld().getGameTime());
            }
        }
        next.changed = written;
        return next;
    }

    /** The row of a being in another form: of its body, of its record, or of what he aims at, if that is its thing; else null. */
    @Nullable TargetRef rowOf(RecordView form) {
        var site = form.site();
        var body = site.kind() == VesselLocations.Kind.ENTITY ? site.entity() : null;
        if (marks.containsValue(body)) return new TargetRef(TargetKind.MARK, marks.inverse().get(body));
        if (restorable.containsValue(form.id())) return new TargetRef(TargetKind.DEAD, restorable.inverse().get(form.id()));
        if (object == null) return null;
        var aimedAt = object.selection();
        boolean same = aimedAt.position() == null ? aimedAt.entity() != null && aimedAt.entity().equals(body)
                : object.dimension().equals(site.dimension()) && form.cells().contains(aimedAt.position());
        return same ? new TargetRef(TargetKind.CROSSHAIR, -1) : null;
    }

    /**
     * The row of what a write had put into the world, now that it is gone: of a thing he has marked or aims at, or of the block
     * he aims at; else null.
     *
     * @param things the things it had made
     * @param place  where its block was, if it had made one
     */
    @Nullable TargetRef rowOf(ServerLevel level, @Nullable StandEntity stand, Set<UUID> things, BlockPos place) {
        for (var thing : things) {
            if (marks.containsValue(thing) && level.getEntity(thing) == null) {
                return new TargetRef(TargetKind.MARK, marks.inverse().get(thing));
            }
        }
        if (object == null) return null;
        var aimedAt = object.selection();
        boolean made = aimedAt.position() == null ? things.contains(aimedAt.entity()) : aimedAt.position().equals(place);
        return made && !object.revalidate(level, stand, TargetKind.CROSSHAIR, Double.POSITIVE_INFINITY).present()
                ? new TargetRef(TargetKind.CROSSHAIR, -1) : null;
    }

    /** The other block that stands by now where he aims at one; null when there is none. */
    @Nullable OverwriteTargetLock turnedBlock(ServerLevel level, @Nullable StandEntity stand) {
        return object == null ? null : object.turned(level, stand);
    }

    /** Whether that page was renewed into this one: a press may still have been on its way from it. */
    boolean renews(SessionNonce given) {
        return given.equals(before);
    }

    /** What a row of the page before is called on this one: a target he changed by form can have another row. */
    TargetRef now(TargetRef earlier) {
        var row = earlier.equals(changed) ? opensOn() : TargetRef.NONE;
        return row.equals(TargetRef.NONE) ? earlier : row;
    }

    private TwohOverwritePage renewed(ServerPlayer player, @Nullable StandEntity stand, @Nullable Became became) {
        var level = player.serverLevel();
        var target = aimed == null ? null : level.getEntity(aimed);
        UUID currentAim = became != null && became.body() != null ? became.body()
                : target instanceof LivingEntity living && OverwriteMarks.canContact(player, living) ? aimed : null;
        OverwriteTargetLock currentObject = became != null && became.thing() != null ? became.thing() : object != null
                && object.revalidate(level, stand, TargetKind.CROSSHAIR, TwohOverwritePlans.objectReach()).present()
                ? object : null;
        var next = new TwohOverwritePage(player, currentAim, currentObject, touch, nonce, became,
                about == null ? null : new HashSet<>(about));
        // Preserve selection IDs for surviving targets. Opening recalculates rows and drops stale targets.
        next.marks.putAll(marks);
        next.dead.putAll(dead);
        next.restorable.putAll(restorable);
        next.registered.putAll(registered);
        next.nextRegistered = nextRegistered;
        next.stands.putAll(stands);
        next.markEnds.putAll(markEnds);
        next.standEnds.putAll(standEnds);
        next.quotes.putAll(quotes);
        next.cells = cells;
        next.nextMark = nextMark;
        next.nextDead = nextDead;
        next.nextStand = nextStand;
        return next;
    }

    SessionNonce nonce() {
        return nonce;
    }

    TwohCellPage cells() {
        return cells;
    }

    boolean matches(ServerPlayer player, SessionNonce given) {
        return nonce.equals(given) && alive(player);
    }

    boolean alive(ServerPlayer player) {
        return player.level().dimension().equals(dimension) && expiry > player.level().getGameTime()
                && revision == OverwriteDefinitions.revision()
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
            case DEAD -> {
                var id = dead.getOrDefault(row.row(), restorable.get(row.row()));
                yield id == null ? null : new Bound(TargetKind.DEAD, id, false);
            }
            case STAND -> stands.containsKey(row.row()) ? Bound.stand(stands.get(row.row())) : null;
            case CROSSHAIR, CROSSHAIR_FRONT -> row.row() == -1 ? objectBinding(row.kind()) : null;
            case WORLD -> row.row() == -1 ? new Bound(row.kind(), null, false) : resolveWorldEffect(row.row());
            case SELF, HELD_MAIN, HELD_OFF -> new Bound(row.kind(), null, false);
            case CELL -> cells.resolve(row.row());
            default -> null;
        };
    }

    /** Whether this page still stands at somebody whose mark has run out by itself under it. He may be dead or away by now. */
    boolean holds(ServerPlayer player, UUID being) {
        return marks.containsValue(being) && ranOut(player, markEnds.get(being));
    }

    private static boolean ranOut(ServerPlayer player, @Nullable Long end) {
        return end != null && player.server.overworld().getGameTime() >= end;
    }

    /** One whom it {@linkplain #holds holds}, while he is alive and here; else null. */
    @Nullable LivingEntity held(ServerPlayer player, UUID being) {
        return holds(player, being) && player.serverLevel().getEntity(being) instanceof LivingEntity body
                && OverwriteMarks.canContact(player, body) ? body : null;
    }

    /** The same of a Stand, while its user is alive and here and still has it; else null. */
    @Nullable StandOverwrites.Target held(ServerPlayer player, Key stand) {
        return stands.containsValue(stand) && ranOut(player, standEnds.get(stand))
                && player.serverLevel().getEntity(stand.userId()) instanceof LivingEntity user
                && OverwriteMarks.canContact(player, user) ? StandOverwrites.target(user, stand.standId()) : null;
    }

    private @Nullable Bound objectBinding(TargetKind kind) {
        return object == null || kind == TargetKind.CROSSHAIR_FRONT && object.front() == null
                ? null : Bound.object(kind, object);
    }

    TargetRef ref(Bound binding) {
        if (binding.cell() != null) return new TargetRef(TargetKind.CELL, binding.cell().row());
        if (binding.object() != null) {
            return binding.equals(objectBinding(binding.kind())) ? new TargetRef(binding.kind(), -1) : TargetRef.NONE;
        }
        if (binding.worldEffect() != null) {
            Integer row = effectRows.inverse().get(binding.worldEffect());
            return row == null ? TargetRef.NONE : new TargetRef(TargetKind.WORLD, row);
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
        if (row < 0 && binding.kind() == TargetKind.DEAD && binding.identity() != null) {
            row = restorable.inverse().getOrDefault(binding.identity(), -1);
        }
        return row < 0 ? TargetRef.NONE : new TargetRef(binding.kind(), row);
    }

    Map<UUID, Integer> livingRestoreRows(LivingEntity target, List<UUID> records) {
        return restoreRows(livingRestores, target.getUUID(), records);
    }

    /** The number of this one record of the being; unlike {@link #livingRestoreRows} it takes none from the others. */
    int livingRestoreRow(LivingEntity target, UUID record) {
        return livingRestores.computeIfAbsent(target.getUUID(), ignored -> HashBiMap.create())
                .computeIfAbsent(record, ignored -> nextRestore++);
    }

    /** The row of somebody dead whom the past of its target names; words beside that target get it with their next update. */
    TargetRef deadRef(ReviveRecords.DeadRecord record) {
        if (about != null) about.add(record.identity());
        return new TargetRef(TargetKind.DEAD, deadRow(record.id()));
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

    @Nullable UUID blockRestoreId(BlockPos pos, int index) {
        return object != null && pos.equals(object.selection().position()) ? restoreId(objectRestores, index) : null;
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

    /** Whether it has everything there is, or for words beside a target so far only what is about that one. */
    boolean isWhole() {
        return about == null;
    }

    private List<AuthoredState> authored(ServerPlayer player) {
        return isWhole() ? TwohOverwriteView.authored(player) : List.of();
    }

    private OverwritePagePayload open(ServerPlayer player, UserState state, boolean paged) {
        Rows rows = rows(player, state, paged, paged, true);
        initialPagesRemaining = paged ? rows.initialPagesRemaining() : 0;
        boolean renewal = before != null;
        var crosshair = object == null ? null : TwohOverwriteView.crosshair(player, state, this, object, renewal);
        var initial = opensOn();
        var armed = TwohOverwriteOrder.armed(player);
        shownAuthored = authored(player);
        placesShownAt = player.level().getGameTime();
        return new OverwritePagePayload(nonce, expiry, dimension.location(), initial, rows.marks(), rows.dead(),
                crosshair, TwohRealm.isInOwnRealm(player), rows.self(), TwohOverwriteView.item(player, false),
                TwohOverwriteView.item(player, true), world(player), shownAuthored,
                isWhole() ? TwohOverwriteView.processes(player) : List.of(),
                TwohOverwriteOrder.presets(player), armed == null ? null : armed.wire(-1), TwohSoulEnergy.get(player),
                rows.stands(), renewal, rows.registered(), rows.restorable(), armed == null ? 0 : armed.holdSeconds(), touch);
    }

    /** The row the page opens on: what he aims at, or what the target became; a renewed page stays on the one it shows. */
    private TargetRef opensOn() {
        if (became != null && became.vessel() != null) return ref(new Bound(TargetKind.DEAD, became.vessel(), false));
        if (became != null && became.body() != null) return ref(new Bound(TargetKind.MARK, became.body(), false));
        if (became == null && before != null) return TargetRef.NONE;
        var mark = became != null || aimed == null ? TargetRef.NONE : ref(new Bound(TargetKind.MARK, aimed, false));
        return mark.equals(TargetRef.NONE) && object != null ? new TargetRef(TargetKind.CROSSHAIR, -1) : mark;
    }

    OverwritePageUpdatePayload update(ServerPlayer player, UserState state) {
        return update(player, state, hasInitialPageBacklog(), false);
    }

    OverwritePageUpdatePayload refresh(ServerPlayer player, UserState state) {
        return update(player, state, true, false);
    }

    /**
     * Everything that a page for words beside a target has left out, long lists over the next updates as when the book opens.
     * Null when nothing is missing.
     */
    @Nullable OverwritePageUpdatePayload rest(ServerPlayer player, UserState state) {
        if (isWhole()) return null;
        about = null;
        return update(player, state, true, true);
    }

    boolean hasInitialPageBacklog() {
        return initialPagesRemaining > 0;
    }

    private OverwritePageUpdatePayload update(ServerPlayer player, UserState state, boolean periodic, boolean firstWhole) {
        var previousMarks = List.copyOf(marks.keySet());
        var previousDead = List.copyOf(dead.keySet());
        var previousRegistered = List.copyOf(registered.keySet());
        var previousVessels = List.copyOf(restorable.keySet());
        var previousStands = List.copyOf(stands.keySet());
        boolean loading = firstWhole || periodic && initialPagesRemaining > 0;
        Rows rows = rows(player, state, periodic, loading, false);
        if (firstWhole) initialPagesRemaining = rows.initialPagesRemaining();
        else if (loading) initialPagesRemaining--;
        var removedMarks = previousMarks.stream().filter(index -> !marks.containsKey(index)).toList();
        var removedDead = previousDead.stream().filter(index -> !dead.containsKey(index)).toList();
        var removedStands = previousStands.stream().filter(index -> !stands.containsKey(index)).toList();
        var armed = TwohOverwriteOrder.armed(player);
        var crosshair = object == null ? null : TwohOverwriteView.crosshairStatus(player, this, object);
        var authored = authored(player);
        boolean replaceAuthored = !periodic || authoredChanged(player, authored);
        if (replaceAuthored) {
            shownAuthored = authored;
            placesShownAt = player.level().getGameTime();
        }
        sentExpiry = expiry;
        return new OverwritePageUpdatePayload(nonce, rows.marks(), removedMarks, rows.dead(), removedDead,
                crosshair, TwohRealm.isInOwnRealm(player), rows.self(), TwohOverwriteView.item(player, false),
                TwohOverwriteView.item(player, true), world(player), replaceAuthored ? authored : List.of(),
                isWhole() ? TwohOverwriteView.processes(player) : List.of(),
                TwohOverwriteOrder.presets(player), armed == null ? null : armed.wire(-1), TwohSoulEnergy.get(player),
                rows.stands(), removedStands, expiry, replaceAuthored,
                rows.registered(), previousRegistered.stream().filter(index -> !registered.containsKey(index)).toList(),
                rows.restorable(), previousVessels.stream().filter(index -> !restorable.containsKey(index)).toList(),
                armed == null ? 0 : armed.holdSeconds());
    }

    /** Targets walk about: a change of their places alone sends his whole list again only now and then. */
    private boolean authoredChanged(ServerPlayer player, List<AuthoredState> authored) {
        return !authored.equals(shownAuthored) && (player.level().getGameTime() - placesShownAt >= PLACES_TICKS
                || !withoutPlaces(authored).equals(withoutPlaces(shownAuthored)));
    }

    private static List<AuthoredState> withoutPlaces(List<AuthoredState> rows) {
        return rows.stream().map(AuthoredState::withoutPlace).toList();
    }

    record WorldRestore(int row, long zone) {}

    @Nullable WorldRestore resolveWorldRestore(int row) {
        Long zone = zoneRows.get(row);
        if (zone == null || shownZones.stream().noneMatch(shown -> shown.id() == zone)) return null;
        return new WorldRestore(row, zone);
    }

    private @Nullable Bound resolveWorldEffect(int row) {
        var lock = effectRows.get(row);
        if (lock == null || shownEffects.stream().noneMatch(shown -> shown.key().equals(lock.key()))) return null;
        return Bound.worldEffect(lock);
    }

    private WorldView world(ServerPlayer player) {
        var view = isWhole() ? WorldRuleViews.worldPage(player) : WorldRuleViews.worldPageWithoutLists(player);
        shownZones = view.zones();
        List<Integer> zoneRowsShown = new ArrayList<>(shownZones.size());
        for (var zone : shownZones) {
            Integer row = zoneRows.inverse().get(zone.id());
            if (row == null) zoneRows.put(row = nextZoneRow++, zone.id());
            zoneRowsShown.add(row);
        }
        Map<WorldEffects.Key, WorldEffects.Entry> entries = new HashMap<>();
        WorldEffectOverwrites.list(player).forEach(entry -> entries.put(entry.key(), entry));
        shownEffects = view.effects().stream().filter(effect -> entries.containsKey(effect.key())).toList();
        List<Integer> effectRowsShown = new ArrayList<>(shownEffects.size());
        for (var effect : shownEffects) {
            var lock = new WorldEffectOverwrites.Lock(dimension, effect.key());
            Integer row = effectRows.inverse().get(lock);
            if (row == null) effectRows.put(row = nextEffectRow++, lock);
            effectRowsShown.add(row);
        }
        var names = shownEffects.stream().map(effect -> entries.get(effect.key()).name()).toList();
        return new WorldView(view.zones(), view.rules(), view.dimensionCount(), view.restores(), shownEffects,
                view.ownRules(), view.pricing(), names, view.revision(), OverwriteDefinitions.revision(),
                zoneRowsShown, effectRowsShown);
    }

    /** What belongs on the page of a list of his: all of it, or the rows of the one he touched. */
    private <T> List<T> listed(List<T> all, Function<T, UUID> whose) {
        return isWhole() ? all : all.stream().filter(row -> about.contains(whose.apply(row))).toList();
    }

    /** Beside the words he may choose the quick write that brings somebody back, and reads there whom: that one comes with them. */
    private List<ReviveRecords.DeadRecord> deaths(ServerPlayer player) {
        var all = ReviveRecords.get(player.server).deadFor(player.getUUID());
        if (isWhole()) return all;
        var next = TwohOverwriteSession.revivedBySlot(player);
        return all.stream().filter(record -> about.contains(record.identity()) || record.id().equals(next)).toList();
    }

    private Rows rows(ServerPlayer player, UserState state, boolean periodic, boolean loading, boolean opening) {
        var current = listed(OverwriteMarks.marks(player), OverwriteMarks.Mark::targetId);
        var deaths = deaths(player);
        var markedIds = new HashSet<UUID>();
        current.forEach(mark -> {
            markedIds.add(mark.targetId());
            markEnds.put(mark.targetId(), mark.expiresAt());
        });
        var erased = listed(DisplacedPlayers.rows(player), DisplacedPlayers.Row::targetId);
        // Bind to the erasure receipt, never to a spectator body or an older mark selection.
        erased.forEach(record -> markedIds.add(record.id()));
        var held = marks.values().stream().filter(being -> !markedIds.contains(being)).map(being -> held(player, being))
                .filter(Objects::nonNull).toList();
        held.forEach(body -> markedIds.add(body.getUUID()));
        Map<UUID, RecordView> livingConversions = new HashMap<>();
        List<RecordView> vessels = new ArrayList<>();
        for (var conversion : ConversionService.recordsFor(player)) {
            if (TwohOverwriteView.conversionMatchesVessel(player, conversion)) {
                if (isWhole() || about.contains(conversion.id())) vessels.add(conversion);
            }
            else {
                UUID target = conversion.player() ? conversion.subject() : conversion.site().entity();
                if (target != null) livingConversions.put(target, conversion);
            }
        }
        marks.values().retainAll(markedIds);
        markEnds.keySet().retainAll(markedIds);
        markedIds.add(player.getUUID());
        livingRestores.keySet().retainAll(markedIds);

        List<MarkRow> shownMarks = new ArrayList<>();
        var markWindow = new RefreshWindow(markOffset, held.size() + current.size() + erased.size(), periodic);
        markOffset = markWindow.next();
        int markIndex = 0;
        for (var body : held) {
            int row = marks.inverse().get(body.getUUID());
            if (body.getUUID().equals(aimed)) aimedRow = row;
            if (!markWindow.includes(markIndex++)) continue;
            shownMarks.add(TwohOverwriteView.held(player, state, row, body, this, livingConversions.get(body.getUUID())));
        }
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
            if (mark.targetId().equals(aimed)) aimedRow = row;
            shownMarks.add(trace != null ? TwohOverwriteView.trace(player, state, row, mark.targetId(), trace)
                    : TwohOverwriteView.mark(player, state, row, target, this, livingConversions.get(target.getUUID())));
        }
        for (var record : erased) {
            if (!markWindow.includes(markIndex++) && (loading || marks.containsValue(record.id()))) continue;
            int row = marks.inverse().computeIfAbsent(record.id(), unused -> nextMark++);
            shownMarks.add(TwohOverwriteView.erased(player, row, record));
        }

        List<RegisteredRow> registrations = new ArrayList<>();
        var registeredIds = new HashSet<UUID>();
        var live = listed(ReviveRecords.get(player.server).liveFor(player.getUUID()), ReviveSnapshot::identity);
        var liveWindow = new RefreshWindow(liveOffset, live.size(), periodic);
        liveOffset = liveWindow.next();
        int liveIndex = 0;
        for (var snapshot : live) {
            var id = snapshot.identity();
            registeredIds.add(id);
            if (!liveWindow.includes(liveIndex++) && (loading || registered.containsValue(id))) continue;
            var status = DisplacedPlayers.isErased(player.server, id) ? RegistrationState.ERASED : RegistrationState.ALIVE;
            registrations.add(new RegisteredRow(registrationRow(id), snapshot.name(), snapshot.type(), status, false));
        }
        List<DeadRow> shownDead = new ArrayList<>();
        var shownDeadIds = new HashSet<UUID>();
        var deadWindow = new RefreshWindow(deadOffset, deaths.size(), periodic);
        deadOffset = deadWindow.next();
        int deadIndex = 0;
        for (var record : deaths) {
            boolean inWindow = deadWindow.includes(deadIndex++);
            boolean issued = dead.containsValue(record.id());
            if (!inWindow && (loading || issued)) {
                if (issued) {
                    shownDeadIds.add(record.id());
                    registeredIds.add(record.identity());
                }
                continue;
            }
            int row = deadRow(record.id());
            var view = TwohOverwriteView.dead(player, state, row, record);
            if (view != null && ReviveRecords.get(player.server).findDead(player.getUUID(), record.id()) != null) {
                registeredIds.add(record.identity());
                registrations.add(new RegisteredRow(registrationRow(record.identity()), view.name(), view.type(),
                        RegistrationState.FALLEN, view.status() == Code.OK, row));
                shownDead.add(view);
                shownDeadIds.add(record.id());
            }
        }
        dead.values().retainAll(shownDeadIds);
        registered.values().retainAll(registeredIds);
        var vesselWindow = new RefreshWindow(vesselOffset, vessels.size(), periodic);
        vesselOffset = vesselWindow.next();
        int vesselIndex = 0;
        var vesselIds = new HashSet<UUID>();
        List<RestorableRow> forms = new ArrayList<>();
        for (var record : vessels) {
            vesselIds.add(record.id());
            if (!vesselWindow.includes(vesselIndex++) && (loading || restorable.containsValue(record.id()))
                    && !(opening && became != null && record.id().equals(became.vessel()))) continue;
            int row = restorable.inverse().computeIfAbsent(record.id(), unused -> nextDead++);
            forms.add(TwohOverwriteView.vessel(player, row, record));
        }
        restorable.values().retainAll(vesselIds);
        var standMarks = listed(StandOverwriteMarks.marks(player), mark -> mark.key().userId());
        standMarks.forEach(mark -> standEnds.put(mark.key(), mark.expiresAt()));
        var heldStands = heldStands(player, standMarks);
        // Every Stand of others he has written on stays reachable, with or without its mark. His own has its row anyway.
        var standRecords = listed(StandOverwrites.authored(player), record -> record.key().userId()).stream()
                .filter(record -> !record.key().userId().equals(player.getUUID()))
                .collect(Collectors.groupingBy(StandOverwrites.Row::key, LinkedHashMap::new, Collectors.toList()));
        var standWindow = new RefreshWindow(standOffset, heldStands.size() + standMarks.size() + standRecords.size(), periodic);
        standOffset = standWindow.next();
        int left = Math.max(markWindow.remainingPages(), Math.max(deadWindow.remainingPages(), standWindow.remainingPages()));
        return new Rows(shownMarks, shownDead, TwohOverwriteView.self(player, state, this,
                livingConversions.get(player.getUUID())),
                standRows(player, state, heldStands, standMarks, standRecords, standWindow, loading),
                registrations, forms, Math.max(left, Math.max(liveWindow.remainingPages(), vesselWindow.remainingPages())));
    }

    private int registrationRow(UUID identity) {
        return registered.inverse().computeIfAbsent(identity, unused -> nextRegistered++);
    }

    private List<StandOverwrites.Target> heldStands(ServerPlayer player, List<StandOverwriteMarks.Mark> marked) {
        var markedKeys = marked.stream().map(StandOverwriteMarks.Mark::key).collect(Collectors.toSet());
        return stands.values().stream().filter(stand -> !markedKeys.contains(stand)).map(stand -> held(player, stand))
                .filter(Objects::nonNull).toList();
    }

    private List<StandRow> standRows(ServerPlayer player, UserState state, List<StandOverwrites.Target> held,
            List<StandOverwriteMarks.Mark> marks, Map<Key, List<StandOverwrites.Row>> authored,
            RefreshWindow window, boolean loading) {
        var live = new HashSet<Key>();
        var rows = new ArrayList<StandRow>();
        int index = 0;
        for (var target : held) {
            live.add(target.key());
            if (!window.includes(index++)) continue;
            rows.add(TwohOverwriteView.stand(player, state, standRow(target.key()), target, this, -1).stillHeld());
        }
        for (var mark : marks.reversed()) {
            boolean inWindow = window.includes(index++);
            var target = StandOverwriteMarks.resolve(player, mark.key());
            if (target == null) continue;
            live.add(mark.key());
            if (!inWindow && (loading || stands.containsValue(mark.key()))) continue;
            rows.add(TwohOverwriteView.stand(player, state, standRow(mark.key()), target, this, mark.expiresAt()));
        }
        for (var entry : authored.entrySet()) {
            boolean inWindow = window.includes(index++);
            var key = entry.getKey();
            if (!live.add(key) || !inWindow && (loading || stands.containsValue(key))) continue;
            var user = StandOverwrites.loadedUser(player.server, entry.getValue().getFirst());
            var target = user == null ? null : StandOverwrites.target(user, key.standId());
            rows.add(target == null ? TwohOverwriteView.absentStand(player, standRow(key), entry.getValue(), this)
                    : TwohOverwriteView.stand(player, state, standRow(key), target, this, -1));
        }
        // The holder uses the self interface without applying a mark to their own Stand.
        var self = isWhole() ? StandOverwrites.target(player, TheWorldOverHeavenAddon.STAND_ID) : null;
        if (self != null && live.add(self.key())) {
            rows.add(TwohOverwriteView.stand(player, state, standRow(self.key()), self, this, -1));
        }
        stands.values().retainAll(live);
        standEnds.keySet().retainAll(live);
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

    private record Rows(List<MarkRow> marks, List<DeadRow> dead, SelfRow self, List<StandRow> stands,
            List<RegisteredRow> registered, List<RestorableRow> restorable, int initialPagesRemaining) {}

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
