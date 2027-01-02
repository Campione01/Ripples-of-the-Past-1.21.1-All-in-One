package rotp.addons.twoh.overwrite.slots;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.ArenaHold;
import rotp.addons.twoh.overwrite.LedgerData;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind.Left;
import rotp.addons.twoh.overwrite.rewind.WrittenAgain;
import rotp.addons.twoh.overwrite.rewind.WrittenAgain.Fate;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindAppliedEvent;

/** What the overwrites of cells took out of chests, carts, bodies and bags and put into them, so that each can be taken back. */
public final class CellLedger extends LedgerData<CellLedger.Row> {
    /** Goes back with a rewound world, unlike the files of the block undo, and is put in line with it afterwards. */
    static final String NAME = "rotp_twoh_cells";
    private static final int VERSION = 1;
    private static final int KEPT_ENDS = 512;
    static final Factory<CellLedger> FACTORY = new Factory<>(CellLedger::new, CellLedger::load);

    /** What a write did with its cells, and so what its undo has to do. */
    public enum Way implements StringRepresentable {
        /** What lay there is kept in the record alone; what lies there now came out of nothing. */
        REPLACED("replaced"),
        /** From the cell to the author. */
        TAKEN("taken"),
        /** From the author into the cell. */
        PUT("put"),
        /** The same thing lies there, with something written on it. */
        EDITED("edited");

        private final String name;

        Way(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        /** Whether an undo moves something to or from its author. */
        boolean needsAuthor() {
            return this == TAKEN || this == PUT;
        }
    }

    /**
     * @param was    what lay in the cell before, empty for nothing
     * @param made   what the write left there, empty for nothing
     * @param writes for an edit: the ids of the writes that the stack itself carries; empty for one that leaves no mark
     */
    public record Change(CellRef cell, ItemStack was, ItemStack made, Set<UUID> writes) {
        private static final Codec<Change> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                CellRef.CODEC.fieldOf("cell").forGetter(Change::cell),
                ItemStack.OPTIONAL_CODEC.optionalFieldOf("was", ItemStack.EMPTY).forGetter(Change::was),
                ItemStack.OPTIONAL_CODEC.optionalFieldOf("made", ItemStack.EMPTY).forGetter(Change::made),
                UUIDUtil.CODEC.listOf().<Set<UUID>>xmap(Set::copyOf, List::copyOf).optionalFieldOf("writes", Set.of())
                        .forGetter(Change::writes)
        ).apply(instance, Change::new));

        public Change(CellRef cell, ItemStack was, ItemStack made) {
            this(cell, was, made, Set.of());
        }

        public Change {
            writes = Set.copyOf(writes);
        }

        boolean same(Change other) {
            return cell.equals(other.cell) && writes.equals(other.writes) && ItemStack.matches(was, other.was)
                    && ItemStack.matches(made, other.made);
        }
    }

    /**
     * One press.
     *
     * @param place  where the holder is, or was last seen
     * @param holder its name
     * @param gone   the holder was destroyed or died
     * @param end    the game time in ticks at which it is taken back by itself; 0 while only an undo does that
     * @param realm  the arena of the Dark Dimension that it is taken back with; empty for one that lasts
     */
    public record Row(UUID id, UUID author, ResourceLocation operation, Way way, GlobalPos place, Component holder, boolean gone,
            long created, long end, Optional<UUID> realm, List<Change> changes) {
        private static final Codec<Row> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Row::id),
                UUIDUtil.CODEC.fieldOf("author").forGetter(Row::author),
                ResourceLocation.CODEC.fieldOf("operation").forGetter(Row::operation),
                StringRepresentable.fromEnum(Way::values).fieldOf("way").forGetter(Row::way),
                GlobalPos.CODEC.fieldOf("place").forGetter(Row::place),
                ComponentSerialization.CODEC.fieldOf("holder").forGetter(Row::holder),
                Codec.BOOL.optionalFieldOf("gone", false).forGetter(Row::gone),
                Codec.LONG.fieldOf("created").forGetter(Row::created),
                Codec.LONG.optionalFieldOf("end", 0L).forGetter(Row::end),
                UUIDUtil.CODEC.optionalFieldOf("realm").forGetter(Row::realm),
                Change.CODEC.listOf().fieldOf("changes").forGetter(Row::changes)
        ).apply(instance, Row::new));

        public Row {
            changes = List.copyOf(changes);
        }

        Row with(List<Change> left) {
            return new Row(id, author, operation, way, place, holder, gone, created, end, realm, left);
        }

        private Row at(GlobalPos seen, boolean destroyed) {
            return new Row(id, author, operation, way, seen, holder, destroyed, created, end, realm, changes);
        }

        /** Its cells are gone for good. What it had taken out of them, unless that ended too, comes back at {@code home}. */
        private Row lost(GlobalPos home) {
            return new Row(id, author, operation, way, home, holder, false, created, end, realm, way != Way.REPLACED ? List.of()
                    : changes.stream().filter(change -> !change.was().isEmpty() && ArenaHold.madeIn(change.was()) == null)
                            .map(change -> new Change(CellRef.gone(home), change.was(), change.made())).toList());
        }

        private Row untilUndone() {
            return new Row(id, author, operation, way, place, holder, gone, created, 0, Optional.empty(), changes);
        }

        /**
         * Without the things whose mod is gone: these are read as nothing that became nothing. An undo has nothing left to do
         * there, and a list of all writes would break off at one that it cannot name.
         */
        private Row readable() {
            return with(changes.stream().filter(change -> !change.was().isEmpty() || !change.made().isEmpty()).toList());
        }

        private boolean endsByItself() {
            return end != 0 || realm.isPresent();
        }

        private boolean isOver(MinecraftServer server) {
            return end != 0 && server.overworld().getGameTime() >= end
                    || realm.isPresent() && !TwohRealm.isSessionLive(server, realm.get());
        }

        /** The body or thing by its id; null for a block. All cells of one press have one holder, or are the halves of one chest. */
        @Nullable
        public UUID being() {
            return changes.getFirst().cell().holder().right().orElse(null);
        }
    }

    /**
     * An undo that is done.
     *
     * @param row  the write with the changes that are over
     * @param at   when, the game time in ticks
     * @param laid what it put back into cells of blocks, by the cell of the change: the cell that got it, what was in there
     *             before and what was in there then. Without an entry it lies elsewhere, or there was nothing to put back
     */
    record End(Row row, long at, Map<CellRef, Change> laid) {}

    private final Map<UUID, Row> rows = new LinkedHashMap<>();
    private final Map<UUID, Set<UUID>> beings = new HashMap<>();
    /** Those that end by themselves. */
    private final Set<UUID> timed = new HashSet<>();
    /** What was taken back lately. A rewind to a time before that needs it once more. */
    private final Deque<End> ends = new ArrayDeque<>();
    /** Undos that have brought back a part of their row and wait for the rest. */
    final Set<UUID> begun = new HashSet<>();
    /** Undos whose body is not where it was last seen. */
    final Set<UUID> sought = new HashSet<>();
    /** From right before the last rewind of the whole world. */
    CellRedo.Carried carried = CellRedo.Carried.UNKNOWN;
    @Nullable
    private BeforeZero beforeZero;

    private record BeforeZero(int tick, UUID user, long point) {}

    /** A square has no whole-world events. Remember which region the core will settle itself. */
    private static void beforeZero(ZeroingStartEvent event) {
        var server = event.getLevel().getServer();
        get(server).beforeZero = new BeforeZero(server.getTickCount(), event.getUser().getUUID(), event.getRewindPoint());
    }

    CellRedo.Carried before(WrittenAgain.Rewound rewind) {
        if (rewind.isOfWholeWorld()) return carried;
        var zero = beforeZero;
        if (zero == null || zero.tick() != rewind.level().getServer().getTickCount()
                || zero.point() != rewind.momentGameTime() || !zero.user().equals(rewind.rewinder().user())) {
            return CellRedo.Carried.UNKNOWN;
        }
        beforeZero = null;
        return CellRedo.Carried.SETTLED;
    }

    public static void register(IEventBus bus) {
        bus.addListener(EntityLeaveLevelEvent.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) get(level.getServer()).left(level, event.getEntity());
        });
        bus.addListener(ServerStoppingEvent.class, event -> get(event.getServer()).locate(event.getServer()));
        bus.addListener(EventPriority.LOWEST, CellLedger::beforeZero);
        bus.addListener(RewindAppliedEvent.class, CellLedger::rewound);
    }

    static CellLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static List<Row> all(MinecraftServer server) {
        return List.copyOf(get(server).rows.values());
    }

    @Nullable
    public static Row find(MinecraftServer server, UUID id) {
        return get(server).rows.get(id);
    }

    /** What this author has written on one of these cells, the oldest first. */
    public static List<Row> written(ServerPlayer author, Predicate<CellRef> cells) {
        return get(author.server).rows.values().stream().filter(row -> row.author().equals(author.getUUID())
                && row.changes().stream().map(Change::cell).anyMatch(cells)).toList();
    }

    /** The writes whose time or arena is over. */
    public static List<Row> runOut(MinecraftServer server) {
        var ledger = get(server);
        return ledger.timed.stream().map(ledger.rows::get).filter(row -> row.isOver(server)).toList();
    }

    /**
     * An arena is over. Of what was to last in the cells of chests and things that stay behind in there, a write goes home if it had
     * taken something out of them; every other one is forgotten. Server side.
     *
     * @param ground whether a place in the level of {@code arena} lies in it
     * @param homes  the home of whoever wrote it
     */
    public static void groundGone(ServerLevel arena, Predicate<BlockPos> ground, Function<UUID, GlobalPos> homes) {
        var ledger = get(arena.getServer());
        for (var row : all(arena.getServer())) {
            if (row.realm().isPresent() || row.place().dimension() != arena.dimension() || !ground.test(row.place().pos())
                    || !staysBehind(arena, row)) continue;
            ledger.remove(row);
            var left = row.lost(homes.apply(row.author()));
            if (left.changes().isEmpty()) {
                ledger.forget(row.id());
            } else {
                ledger.put(left);
                ledger.givenBack(row.id(), row);
            }
        }
    }

    private static boolean staysBehind(ServerLevel arena, Row row) {
        if (row.being() == null) return true;
        var body = Cells.body(arena.getServer(), row.being());
        // One that is not loaded can be home by now.
        return body == null ? row.gone() : body.level() == arena && !RealmService.isEvacuated(body);
    }

    /** From now on only an undo ends it. */
    public static void endsNoMore(MinecraftServer server, UUID id) {
        var ledger = get(server);
        var row = ledger.rows.get(id);
        if (row != null) ledger.put(row.untilUndone());
    }

    /** Whether a stack can be saved. One of another mod's that cannot would take the whole file with it. */
    public static boolean keeps(MinecraftServer server, ItemStack stack) {
        return ItemStack.OPTIONAL_CODEC.encodeStart(server.registryAccess().createSerializationContext(NbtOps.INSTANCE), stack)
                .isSuccess();
    }

    /**
     * Keeps a write that has just been made. {@code changes} holds one entry at least.
     *
     * @param end   the game time in ticks at which it is taken back by itself; 0 for one that only an undo ends
     * @param realm the arena of the Dark Dimension that it is taken back with; empty for one that lasts
     */
    public static void add(ServerPlayer author, ResourceLocation operation, Way way, GlobalPos place, Component holder,
            long end, Optional<UUID> realm, List<Change> changes) {
        var ledger = get(author.server);
        var row = new Row(UUID.randomUUID(), author.getUUID(), operation, way, place, WriteRun.writable(holder), false,
                author.serverLevel().getGameTime(), end, realm, changes);
        ledger.put(row);
        ledger.changed(row.id());
        ledger.writeSoon();
    }

    private void put(Row row) {
        rows.put(row.id(), row);
        if (row.endsByItself()) timed.add(row.id());
        else timed.remove(row.id());
        var being = row.being();
        if (being != null) beings.computeIfAbsent(being, ignored -> new HashSet<>()).add(row.id());
        setDirty();
    }

    private void remove(Row row) {
        rows.remove(row.id());
        timed.remove(row.id());
        begun.remove(row.id());
        sought.remove(row.id());
        var being = row.being();
        var others = being == null ? null : beings.get(being);
        if (others != null && others.remove(row.id()) && others.isEmpty()) beings.remove(being);
    }

    /**
     * What an undo leaves of a row; without a change it is over.
     *
     * @param laid see {@link End}
     */
    void takenBack(ServerLevel level, Row before, List<Change> left, Map<CellRef, Change> laid) {
        if (left.size() == before.changes().size()) return;
        lessen(before, left);
        ends.addLast(new End(before.with(before.changes().stream()
                .filter(change -> left.stream().noneMatch(change::same)).toList()), level.getGameTime(), laid));
        if (ends.size() > KEPT_ENDS) ends.removeFirst();
    }

    /** What was taken back lately, the oldest first. */
    List<End> ends() {
        return List.copyOf(ends);
    }

    private void lessen(Row before, List<Change> left) {
        if (left.size() == before.changes().size()) return;
        if (left.isEmpty()) {
            remove(before);
        } else {
            put(before.with(left));
        }
        givenBack(before.id(), before);
        writeSoon();
    }

    /** What a row says once its writes are made again on what lies there after a rewind; without a change it is over. */
    void laidAgain(Row before, List<Change> now) {
        if (now.isEmpty()) {
            remove(before);
        } else {
            put(before.with(now));
        }
        givenBack(before.id(), before);
        writeSoon();
    }

    /** Whether the server died before the world was saved with this row. Its cells may never have heard of it. */
    boolean unsure(UUID id) {
        return isUnsure(id);
    }

    private void left(ServerLevel level, Entity entity) {
        var known = beings.get(entity.getUUID());
        if (known == null) return;
        var reason = entity.getRemovalReason();
        // A rewind takes out every body it changes and adds it again.
        boolean destroyed = reason != null && reason.shouldDestroy() && !(entity instanceof ServerPlayer)
                && !WorldHistory.isApplying(level.getServer());
        seen(known, level, entity, destroyed);
    }

    private void seen(Set<UUID> known, ServerLevel level, Entity entity, boolean destroyed) {
        var place = GlobalPos.of(level.dimension(), entity.blockPosition());
        for (var id : known) rows.computeIfPresent(id, (ignored, row) -> row.at(place, destroyed));
        sought.removeAll(known);
        setDirty();
    }

    /** A stopping server unloads bodies after its data is saved. */
    private void locate(MinecraftServer server) {
        beings.forEach((being, known) -> {
            var body = Cells.body(server, being);
            if (body != null) seen(known, (ServerLevel) body.level(), body, false);
        });
    }

    /**
     * A rewind of a region gives chests back what they held. A write whose undo it has undone that way stands again, but not where
     * that undo had put a stack back out of its author's bag and they were left alone: then the stack is laid there once more, see
     * {@link CellRedo}. A write that it has undone is over if this Stand took the place back itself, or a Return to Zero that may
     * take the write back. After all others it is made once more. Bodies keep their overwrites and are left alone.
     */
    private static void rewound(RewindAppliedEvent event) {
        var level = event.getLevel();
        var ledger = get(level.getServer());
        long point = event.getRewindPoint();
        var rewinder = event.asRewinder();
        boolean isOwn = event.getSource().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID);
        Predicate<Change> reached = change -> change.cell().holder().left().filter(block -> block.dimension() == level.dimension()
                && event.getRegion().contains(Vec3.atCenterOf(block.pos()))
                && !TimeImmunities.exemptFromRewind(level, block.pos(), point, rewinder)).isPresent();
        for (var row : List.copyOf(ledger.rows.values())) {
            if (row.created() <= point || !isOwn && !OverwriteRewind.mayZero(rewinder, row.author())) continue;
            ledger.lessen(row, row.changes().stream()
                    .filter(change -> !reached.test(change) || !holds(level, change.cell(), change.was())).toList());
        }
        for (var end : ledger.ends()) {
            // An undo in the tick of that moment can have come after it.
            if (end.row().created() > point || end.at() < point
                    || !isOwn && end.row().way() == Way.TAKEN && WrittenAgain.fate(event, end.row().author()) != Fate.TAKEN_BACK) continue;
            var again = end.row().changes().stream().filter(change -> reached.test(change) && isUndone(level, end, change)).toList();
            if (again.isEmpty()) continue;
            ledger.ends.remove(end);
            var now = ledger.rows.get(end.row().id());
            var changes = new ArrayList<>(now == null ? List.<Change>of() : now.changes());
            changes.addAll(again);
            ledger.put(end.row().with(changes));
            ledger.changed(end.row().id());
            ledger.writeSoon();
        }
    }

    /** Whether a rewind has undone the undo of this change. What an undo gave back out of the record alone must never be gone. */
    private static boolean isUndone(ServerLevel level, End end, Change change) {
        if (end.row().way() != Way.REPLACED || change.was().isEmpty()) return holds(level, change.cell(), change.made());
        var laid = end.laid().get(change.cell());
        return laid == null || !holds(level, laid.cell(), laid.made());
    }

    private static boolean holds(ServerLevel level, CellRef ref, ItemStack stack) {
        var cell = Cells.find(level.getServer(), ref);
        return cell != null && ItemStack.matches(cell.stack(), stack);
    }

    /**
     * A cell is as the rewind of the whole world left it, unless its block or body was left alone. What was written into a block
     * since stays on record all the same: it is made once more, see {@link CellRedo}. A write that was undone since is on record
     * again, but not where the undo had put a stack back out of its author's bag and they were left alone, as in a region.
     */
    public static Consumer<Left> beforeRewind(MinecraftServer server) {
        var before = get(server);
        var carried = CellRedo.Carried.now(server, before.rows.values(), before.ends);
        return left -> {
            var now = get(server);
            now.carried = carried;
            if (now == before) return;
            Predicate<Change> stays = change -> change.cell().holder().map(block -> {
                var level = server.getLevel(block.dimension());
                return level == null || left.block(level, block.pos());
            }, left::being);
            Predicate<Change> staysOnRecord = left.request().respectsTimeImmunities()
                    ? stays.or(change -> change.cell().holder().left().isPresent()) : stays;
            var putBack = new HashMap<UUID, Set<CellRef>>();
            for (var end : before.ends) {
                if (end.row().way() != Way.TAKEN || !left.request().respectsTimeImmunities()
                        || !left.request().untouched().contains(end.row().author())) continue;
                var cells = putBack.computeIfAbsent(end.row().id(), first -> new HashSet<>());
                end.row().changes().forEach(change -> cells.add(change.cell()));
            }
            var merged = new LinkedHashMap<UUID, Row>();
            for (var row : now.rows.values()) {
                var cells = putBack.getOrDefault(row.id(), Set.of());
                keep(merged, row, change -> !stays.test(change) && !cells.contains(change.cell()));
            }
            for (var row : before.rows.values()) keep(merged, row, now.rows.containsKey(row.id()) ? stays : staysOnRecord);
            now.rows.clear();
            now.timed.clear();
            now.beings.clear();
            merged.values().forEach(now::put);
            // An undo whose write stands again has not happened. The world can go back again, and needs the others then.
            for (var end : before.ends) {
                var again = merged.get(end.row().id());
                var over = end.row().changes().stream().filter(change -> again == null
                        || again.changes().stream().noneMatch(one -> one.cell().equals(change.cell()))).toList();
                if (!over.isEmpty()) now.ends.addLast(new End(end.row().with(over), end.at(), end.laid()));
            }
            now.takeOver(before);
            for (var returned : before.rows.values()) {
                if (!now.rows.containsKey(returned.id())) now.givenBack(returned.id(), returned);
            }
        };
    }

    private static void keep(Map<UUID, Row> merged, Row row, Predicate<Change> kept) {
        var changes = new ArrayList<>(row.changes().stream().filter(kept).toList());
        if (changes.isEmpty()) return;
        var other = merged.get(row.id());
        if (other != null) changes.addAll(0, other.changes());
        merged.put(row.id(), row.with(changes));
    }

    private static CellLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        var ledger = new CellLedger();
        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        for (Tag entry : tag.getList("rows", Tag.TAG_COMPOUND)) {
            Row.CODEC.parse(ops, entry)
                    .resultOrPartial(reason -> LogUtils.getLogger().warn("Dropping an unreadable write on cells: {}", reason))
                    .map(Row::readable).filter(row -> !row.changes().isEmpty()).ifPresent(ledger::put);
        }
        ledger.loadUnsure(tag);
        ledger.setDirty(false);
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var all = new LinkedHashMap<>(rows);
        // The oldest comes last.
        for (var row : heldBack()) all.put(row.id(), row);
        tag.putInt("version", VERSION);
        tag.put("rows", Row.CODEC.listOf().encodeStart(RegistryOps.create(NbtOps.INSTANCE, registries),
                List.copyOf(all.values())).getOrThrow());
        saveUnsure(tag);
        return tag;
    }
}
