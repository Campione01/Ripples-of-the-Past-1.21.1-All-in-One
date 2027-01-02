package rotp.addons.twoh.overwrite.slots;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.addons.twoh.overwrite.rewind.WrittenAgain;
import rotp.addons.twoh.overwrite.rewind.WrittenAgain.Fate;
import rotp.addons.twoh.overwrite.rewind.WrittenAgain.Rewound;
import rotp.addons.twoh.overwrite.slots.CellLedger.Change;
import rotp.addons.twoh.overwrite.slots.CellLedger.Row;
import rotp.addons.twoh.overwrite.slots.CellLedger.Way;
import rotp.core.api.history.ItemForm;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;

/**
 * Makes writes on the cells of blocks once more after another power's rewind has given these blocks back what they held. Each
 * is made on what its cell holds now, and its record says so from then on. What somebody else has in there never gives way: what
 * was made goes beside it, or the write is over, whichever loses nothing. So does what an undo had put back out of somebody's
 * bag. Server thread.
 */
public final class CellRedo {
    /** A stack that was laid down by the rewind is this old at most at the end of the same tick, in ticks. */
    private static final int LAID_NOW_AGE_TICKS = 1;

    /** What the authors carried and what was still in the cells they had filled by undo, just before the rewind. */
    record Carried(Map<UUID, Map<ItemForm, Integer>> counts, Map<Change, Integer> leftInCell) {
        /** Distinguished by identity. Neither kind of region needs a count of the authors' bags. */
        static final Carried UNKNOWN = new Carried(Map.of(), Map.of());
        static final Carried SETTLED = new Carried(Map.of(), Map.of());

        static Carried now(MinecraftServer server, Collection<Row> rows, Collection<CellLedger.End> ends) {
            var carried = new Carried(new HashMap<>(), new IdentityHashMap<>());
            for (var row : rows) {
                if (row.way() == Way.PUT) carried.count(server, row.author(), row.changes());
            }
            for (var end : ends) {
                if (end.row().way() != Way.TAKEN) continue;
                carried.count(server, end.row().author(), end.laid().values());
                for (var laid : end.laid().values()) {
                    var place = laid.cell().holder().left().orElseThrow();
                    var level = server.getLevel(place.dimension());
                    if (level == null || !level.isLoaded(place.pos())) continue;
                    var cell = Cells.find(server, laid.cell());
                    var here = cell == null ? ItemStack.EMPTY : cell.stack();
                    int left = ItemStack.isSameItemSameComponents(here, laid.made())
                            ? Math.max(0, here.getCount() - laid.was().getCount()) : 0;
                    if (left < laid.made().getCount() - laid.was().getCount()) carried.leftInCell.put(laid, left);
                }
            }
            return carried;
        }

        private void count(MinecraftServer server, UUID id, Collection<Change> changes) {
            var author = server.getPlayerList().getPlayer(id);
            if (author == null || changes.isEmpty()) return;
            var things = counts.computeIfAbsent(id, first -> new HashMap<>());
            for (var change : changes) {
                things.computeIfAbsent(form(change.made()), first -> Pockets.count(author, change.made()));
            }
        }

        /** Of what nobody has counted, nothing passes for given back. */
        private int of(UUID author, ItemStack stack) {
            return counts.getOrDefault(author, Map.of()).getOrDefault(form(stack), Integer.MAX_VALUE);
        }
    }

    private record Write(UUID row, Change change) {
        private BlockPos pos() {
            return change.cell().holder().left().orElseThrow().pos();
        }
    }

    /**
     * What somebody had taken and then put back.
     *
     * @param at   when they put it back, the game time in ticks
     * @param laid the cell that got it, what was in there before and what was in there then
     * @param before the counts before a whole-world rewind, or whether the core settled the undo for a region
     */
    private record PutBack(long at, UUID author, Change laid, Carried before) {
        private BlockPos pos() {
            return laid.cell().holder().left().orElseThrow().pos();
        }
    }

    private final ServerLevel level;
    private final MinecraftServer server;
    private final Rewinder rewinder;
    private final boolean isOfWholeWorld;
    /** The authors of these writes that it surely has left alone. */
    private final Set<UUID> leftAlone;

    private CellRedo(ServerLevel level, Rewinder rewinder, boolean isOfWholeWorld, Set<UUID> leftAlone) {
        this.level = level;
        server = level.getServer();
        this.rewinder = rewinder;
        this.isOfWholeWorld = isOfWholeWorld;
        this.leftAlone = leftAlone;
    }

    /** Another power has turned the world back. While it is told of; the writes are made at the safe point. */
    public static void rewound(Rewound rewound) {
        if (rewound.takesAll()) return;
        var level = rewound.level();
        long moment = rewound.momentGameTime();
        var rewinder = rewound.rewinder();
        boolean isOfWholeWorld = rewound.isOfWholeWorld();
        var ledger = CellLedger.get(level.getServer());
        var before = ledger.before(rewound);
        var returned = new ArrayList<PutBack>();
        var leftAlone = new HashSet<UUID>();
        for (var end : ledger.ends()) {
            // Whoever has it again themself would have it twice.
            if (end.row().way() != Way.TAKEN || end.row().created() > moment || end.at() < moment
                    || rewound.fate().apply(end.row().author()) == Fate.TAKEN_BACK) continue;
            if (isOfWholeWorld) leftAlone.add(end.row().author());
            for (var laid : end.laid().values()) {
                var stack = new PutBack(end.at(), end.row().author(), laid, before);
                if (isIn(level, laid.cell()) && rewound.wentBack(stack.pos())) returned.add(stack);
            }
        }
        var writes = new ArrayList<Write>();
        for (var row : CellLedger.all(level.getServer())) {
            if (row.created() < moment || OverwriteRewind.mayZero(rewinder, row.author())) continue;
            if (rewound.fate().apply(row.author()) == Fate.LEFT_ALONE) leftAlone.add(row.author());
            for (var change : row.changes()) {
                if (change.cell().isInBlock() && isIn(level, change.cell())) {
                    var write = new Write(row.id(), change);
                    if (rewound.wentBack(write.pos())) writes.add(write);
                }
            }
        }
        // Their chunks are loaded for it: until then what was written there is nowhere. What was put back comes first, for one of
        // these writes can have been made on it.
        WrittenAgain.atSafePoint(level, returned, PutBack::pos, true,
                (there, loaded) -> new CellRedo(there, rewinder, isOfWholeWorld, leftAlone).putBack(loaded));
        WrittenAgain.atSafePoint(level, writes, Write::pos, true,
                (there, loaded) -> new CellRedo(there, rewinder, isOfWholeWorld, leftAlone).write(loaded));
    }

    private static boolean isIn(ServerLevel level, CellRef cell) {
        return cell.holder().left().filter(block -> block.dimension() == level.dimension()).isPresent();
    }

    /** An undo puts a stack into the chest just as a write does. A rewind can refund either one. */
    private void putBack(List<PutBack> stacks) {
        for (var one : stacks) {
            // A square zero already put back the balance of the undo, possibly in another slot.
            if (!isOfWholeWorld && one.before() != Carried.UNKNOWN) continue;
            var laid = one.laid();
            var stack = laid.made().copyWithCount(laid.made().getCount() - laid.was().getCount());
            ServerPlayer author = null;
            Refund refund = null;
            if (isOfWholeWorld) {
                author = server.getPlayerList().getPlayer(one.author());
                refund = refund(stack, one.pos(), author, one.before().of(one.author(), stack));
                var left = one.before().leftInCell().get(laid);
                if (left != null) {
                    // A refund can cover the very same items still in the cell.
                    stack.setCount(Math.min(stack.getCount(), Math.max(left, refund.count())));
                    if (stack.isEmpty()) continue;
                }
            }
            boolean lies = false;
            try {
                if (isWrittenOver(one.pos(), one.at())) continue;
                var cell = Cells.find(server, laid.cell());
                lies = cell != null && (!isOfWholeWorld && ItemStack.matches(cell.stack(), laid.made())
                        || CellUndo.lay(server, cell, stack) != null);
            } catch (RuntimeException failure) {
                LogUtils.getLogger().error("[TWOH-OVERWRITE] {} could not be put back into its cell at {} in {} after a rewind",
                        stack, one.pos().toShortString(), level.dimension().location(), failure);
            }
            if (refund != null) settlePut(stack, one.pos(), author, lies, refund);
            else if (!lies) layDown(stack, one.pos());
        }
    }

    /** In the order in which they were made: one can have been made on what another one had left. */
    private void write(List<Write> writes) {
        var rows = new LinkedHashMap<UUID, List<Write>>();
        for (var write : writes) rows.computeIfAbsent(write.row(), first -> new ArrayList<>()).add(write);
        rows.forEach(this::write);
    }

    private void write(UUID id, List<Write> writes) {
        var row = CellLedger.find(server, id);
        if (row == null) return;
        var changes = new ArrayList<Change>();
        boolean same = true;
        for (var change : row.changes()) {
            var write = writes.stream().filter(one -> one.change().same(change)).findFirst().orElse(null);
            var now = write == null ? change : again(row, write);
            if (now != null) changes.add(now);
            same &= now == change;
        }
        if (!same) CellLedger.get(server).laidAgain(row, changes);
    }

    /** What the record says of this cell from now on; null when that is over. */
    @Nullable
    private Change again(Row row, Write write) {
        var change = write.change();
        try {
            if (row.way() != Way.PUT && isWrittenOver(write.pos(), row.created())) return change;
            // The block is back from before the write and does not know of it.
            CellHolders.note(server, row.id(), change.cell());
            var cell = Cells.find(server, change.cell());
            if (cell != null && ItemStack.matches(cell.stack(), change.made())) return change;
            var author = server.getPlayerList().getPlayer(row.author());
            return switch (row.way()) {
                case REPLACED -> made(change, cell, write.pos());
                case PUT -> put(change, cell, write.pos(), author);
                case EDITED -> edited(change, cell);
                case TAKEN -> taken(change, cell, author);
            };
        } catch (RuntimeException failure) {
            LogUtils.getLogger().error("[TWOH-OVERWRITE] A write at {} in {} could not be made again after a rewind: {}",
                    write.pos().toShortString(), level.dimension().location(), change, failure);
            return change;
        }
    }

    /** Whether a place was written as a whole since and stands again too: then that one says what lies there now. */
    private boolean isWrittenOver(BlockPos pos, long since) {
        return isOfWholeWorld && TimeImmunities.exemptFromRewind(level, pos, since, rewinder);
    }

    /**
     * Whether this is what the write was made on. After a rewind of the whole world it may be more or less of it, or a tool that
     * was not used yet. One of a region names cells that it has not reached: there it can be somebody's who came later.
     */
    private boolean isSame(ItemStack now, ItemStack was) {
        return !isOfWholeWorld ? ItemStack.matches(now, was) : !now.isEmpty() && !was.isEmpty() && form(now).standsFor(form(was));
    }

    private static ItemForm form(ItemStack stack) {
        return new ItemForm(stack.getItem(), stack.getComponentsPatch());
    }

    /** What was made there lies there again. */
    @Nullable
    private Change made(Change change, @Nullable Cell cell, BlockPos pos) {
        var made = change.made();
        var now = cell == null ? ItemStack.EMPTY : cell.stack().copy();
        boolean isBack = isSame(now, change.was());
        if (cell != null && (now.isEmpty() || isBack) && CellLedger.keeps(server, now) && cell.takes(made) && cell.write(made)) {
            return now.isEmpty() ? change : new Change(change.cell(), now, made);
        }
        // An erased thing that is back and stays there is owed to nobody.
        if (made.isEmpty()) return isBack ? null : change;
        var other = cell == null ? null : CellUndo.elsewhere(server, cell, made);
        if (other != null && other.write(made)) return new Change(other.ref(), change.was(), made);
        layDown(made, pos);
        return change;
    }

    private void layDown(ItemStack stack, BlockPos pos) {
        if (Cell.drop(level, Vec3.atCenterOf(pos), stack) == null) {
            LogUtils.getLogger().error("[TWOH-OVERWRITE] {} has no place at {} in {} after a rewind and could not be laid down",
                    stack, pos.toShortString(), level.dimension().location());
        }
    }

    /**
     * What was put in lies there again. The rewind may have given it back: then that is what goes in, and only the rest is made
     * out of the record. Without room for it the write is over, and it stays with whoever has it.
     */
    @Nullable
    private Change put(Change change, @Nullable Cell cell, BlockPos pos, @Nullable ServerPlayer author) {
        var stack = change.made();
        var free = cell == null || cell.stack().isEmpty() && cell.takes(stack) ? cell : CellUndo.elsewhere(server, cell, stack);
        boolean lies = free != null && free.write(stack);
        long before = !isOfWholeWorld || author == null ? Integer.MAX_VALUE
                : leftAlone.contains(author.getUUID()) ? CellLedger.get(server).carried.of(author.getUUID(), stack) : 0;
        settlePut(stack, pos, author, lies, refund(stack, pos, author, before));
        if (!lies) return null;
        return free == cell ? change : new Change(free.ref(), change.was(), stack);
    }

    private record Refund(int carried, List<ItemEntity> lying) {
        private int count() {
            return carried + lying.stream().mapToInt(item -> item.getItem().getCount()).sum();
        }
    }

    private Refund refund(ItemStack stack, BlockPos pos, @Nullable ServerPlayer author, long before) {
        int returned = author == null ? 0 : Math.clamp(Pockets.count(author, stack) - before, 0, stack.getCount());
        return new Refund(returned, laidDown(stack, pos, author));
    }

    private void settlePut(ItemStack stack, BlockPos pos, @Nullable ServerPlayer author, boolean lies, Refund refund) {
        if (!lies) {
            int left = stack.getCount() - refund.count();
            if (left > 0) layDown(stack.copyWithCount(left), pos);
            return;
        }
        if (refund.carried() > 0) Pockets.take(author, stack.copyWithCount(refund.carried()));
        int left = stack.getCount() - refund.carried();
        for (var item : refund.lying()) {
            int all = item.getItem().getCount();
            int some = Math.min(left, all);
            if (some == all) item.discard();
            else item.setItem(stack.copyWithCount(all - some));
            left -= some;
        }
    }

    /** What the rewind has laid down of it at its place, which can be the other half of a chest, or at its author's feet. */
    private List<ItemEntity> laidDown(ItemStack stack, BlockPos pos, @Nullable ServerPlayer author) {
        var there = laidDown(level, new AABB(pos), stack);
        return author == null ? there.toList()
                : Stream.concat(there, laidDown(author.serverLevel(), author.getBoundingBox(), stack)).distinct().toList();
    }

    private static Stream<ItemEntity> laidDown(ServerLevel level, AABB at, ItemStack stack) {
        return level.getEntitiesOfClass(ItemEntity.class, at.inflate(1), item -> item.getAge() >= 0
                && item.getAge() <= LAID_NOW_AGE_TICKS && ItemStack.isSameItemSameComponents(item.getItem(), stack)).stream();
    }

    /** Only what the write had changed is changed: a tool has the wear that it has now. */
    @Nullable
    private Change edited(Change change, @Nullable Cell cell) {
        var now = cell == null ? ItemStack.EMPTY : cell.stack().copy();
        if (now.isEmpty() || !isSame(now, change.was()) || !CellLedger.keeps(server, now)) return null;
        var next = now.copy();
        var changed = new ArrayList<DataComponentType<?>>(change.was().getComponents().keySet());
        changed.addAll(change.made().getComponents().keySet());
        for (var type : changed) {
            if (!Objects.equals(change.was().get(type), change.made().get(type))) copy(type, change.made(), next);
        }
        return CellLedger.keeps(server, next) && cell.write(next) ? new Change(change.cell(), now, next, change.writes()) : null;
    }

    private static <T> void copy(DataComponentType<T> type, ItemStack from, ItemStack to) {
        to.set(type, from.get(type));
    }

    /**
     * Whoever took it and was left alone has it still, or has it back from those who went back: they get what is missing of it.
     * One of a region names chests that it has not reached. There it can be somebody else's who came later, so none of it ever
     * disappears: it stays if they have any of what they took, else it moves as a whole.
     */
    @Nullable
    private Change taken(Change change, @Nullable Cell cell, @Nullable ServerPlayer author) {
        if (cell == null || author == null || !author.isAlive()) return null;
        var now = cell.stack().copy();
        if (!isSame(now, change.was()) || !CellLedger.keeps(server, now)) return null;
        int has = leftAlone.contains(author.getUUID()) ? Math.min(count(author, now), now.getCount()) : 0;
        if (has > 0 && !isOfWholeWorld) return change;
        int missing = now.getCount() - has;
        var bag = author.getInventory();
        if (missing > 0 && !Pockets.fits(bag, List.of(now.copyWithCount(missing))) || !cell.write(ItemStack.EMPTY)) return null;
        if (missing > 0) Pockets.give(bag, now.copyWithCount(missing));
        return new Change(change.cell(), now, ItemStack.EMPTY);
    }

    /** How many of it they have on them, whatever wear a tool has by now. */
    private static int count(ServerPlayer player, ItemStack like) {
        var unused = unused(like);
        return Cells.of(player).cells().stream().map(Cell::stack)
                .filter(stack -> stack.is(like.getItem()) && ItemStack.isSameItemSameComponents(unused(stack), unused))
                .mapToInt(ItemStack::getCount).sum();
    }

    private static ItemStack unused(ItemStack stack) {
        var copy = stack.copy();
        if (copy.isDamageableItem()) copy.setDamageValue(0);
        return copy;
    }
}
