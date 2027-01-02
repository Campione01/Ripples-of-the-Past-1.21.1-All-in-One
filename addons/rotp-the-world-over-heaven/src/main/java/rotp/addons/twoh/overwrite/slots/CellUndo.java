package rotp.addons.twoh.overwrite.slots;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.slots.CellLedger.Change;
import rotp.addons.twoh.overwrite.slots.CellLedger.Row;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.core.subsystems.history.items.ItemEvents;

/**
 * Takes one write on cells back. What it had taken returns to its cell, else to another free one of the same store, else to
 * the ground there; what it had made goes as far as it still lies where it was put. What somebody carries by now is his.
 */
public final class CellUndo {
    public enum Result {
        DONE,
        /** Its place is being loaded, for the next three seconds. */
        RUNNING,
        /** Its body is not there, or its author is not online. */
        AWAY,
        /** What has to go back fits nowhere. It stays recorded. */
        NO_ROOM,
        /** Nothing of it was left. */
        FINISHED
    }

    /** Takes writes off a stack that carries them. */
    public interface Edits {
        /** @return whether the stack had one of these */
        boolean takeOff(ItemStack stack, UUID author, Set<UUID> writes);
    }

    private enum Step { BACK, OVER, LOADING, AWAY, NO_ROOM }

    private static final TicketType<ChunkPos> TICKET =
            TicketType.create(CellLedger.NAME, Comparator.comparingLong(ChunkPos::toLong), 60);

    private final MinecraftServer server;
    private final CellLedger ledger;
    private final Row row;
    private final Edits edits;
    private final Consumer<Component> tell;
    /** What it has put back into cells of blocks, see {@link CellLedger.End}. */
    private final Map<CellRef, Change> laid = new HashMap<>();

    private CellUndo(MinecraftServer server, Row row, Edits edits, Consumer<Component> tell) {
        this.server = server;
        ledger = CellLedger.get(server);
        this.row = row;
        this.edits = edits;
        this.tell = tell;
    }

    /** @param tell hears where a thing went that could not go back into its store */
    public static Result step(MinecraftServer server, UUID id, Edits edits, Consumer<Component> tell) {
        var row = CellLedger.find(server, id);
        return row == null ? Result.FINISHED : new CellUndo(server, row, edits, tell).run();
    }

    private Result run() {
        var author = server.getPlayerList().getPlayer(row.author());
        if (author == null && row.way().needsAuthor()) return Result.AWAY;
        var left = new ArrayList<Change>();
        var steps = new ArrayList<Step>();
        for (var change : row.changes()) {
            var step = step(change, author);
            steps.add(step);
            if (step != Step.BACK && step != Step.OVER) left.add(change);
        }
        if (steps.contains(Step.BACK)) ledger.begun.add(row.id());
        boolean back = ledger.begun.contains(row.id());
        ledger.takenBack(server.overworld(), row, left, laid);
        if (steps.contains(Step.LOADING)) return Result.RUNNING;
        if (steps.contains(Step.AWAY)) return Result.AWAY;
        ledger.begun.remove(row.id());
        return steps.contains(Step.NO_ROOM) ? Result.NO_ROOM : back ? Result.DONE : Result.FINISHED;
    }

    private Step step(Change change, @Nullable ServerPlayer author) {
        var waits = change.cell().holder().map(this::block, this::body);
        if (waits != null) return waits;
        var cell = Cells.find(server, change.cell());
        var step = switch (row.way()) {
            case REPLACED -> replaced(change, cell);
            case EDITED -> edited(change, cell);
            case TAKEN -> taken(change, cell, author);
            case PUT -> put(change, cell, author);
        };
        if (step == Step.BACK) change.cell().holder().ifRight(id -> {
            keep(id);
            if (row.way().needsAuthor()) keep(row.author());
        });
        return step;
    }

    /** Null when the block's place is loaded, whatever stands there. */
    @Nullable
    private Step block(GlobalPos place) {
        var level = server.getLevel(place.dimension());
        return level == null ? Step.AWAY : loaded(level, new ChunkPos(place.pos()), false) ? null : Step.LOADING;
    }

    /** Null when the body is there, or gone for good and its last place is loaded. */
    @Nullable
    private Step body(UUID id) {
        if (Cells.body(server, id) != null) return null;
        var level = server.getLevel(row.place().dimension());
        if (level == null || ledger.sought.contains(row.id())) return Step.AWAY;
        if (!loaded(level, new ChunkPos(row.place().pos()), true)) return Step.LOADING;
        if (row.gone()) return null;
        ledger.sought.add(row.id());
        return Step.AWAY;
    }

    private boolean loaded(ServerLevel level, ChunkPos chunk, boolean bodies) {
        if (level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null && (!bodies || level.areEntitiesLoaded(chunk.toLong()))) {
            return true;
        }
        level.getChunkSource().addRegionTicket(TICKET, chunk, 1, chunk);
        return false;
    }

    private Step replaced(Change change, @Nullable Cell cell) {
        var was = change.was();
        if (cell == null) return was.isEmpty() ? Step.OVER : ground(was);
        var now = cell.stack();
        // The world of before the write is back: the server died, and nothing was taken yet.
        if (ledger.unsure(row.id()) && ItemStack.matches(now, was)) return Step.OVER;
        boolean made = !change.made().isEmpty() && ItemStack.isSameItemSameComponents(now, change.made());
        var rest = made ? now.copyWithCount(Math.max(0, now.getCount() - change.made().getCount())) : now.copy();
        if (was.isEmpty()) return made && cell.write(rest) ? Step.BACK : Step.OVER;
        var before = now.copy();
        if (rest.isEmpty() && cell.write(was)) {
            noteLaid(change, new Change(cell.ref(), before, was));
            return Step.BACK;
        }
        var other = beside(server, cell, was);
        if (other != null) noteLaid(change, other);
        else if (ground(was) == Step.NO_ROOM) return Step.NO_ROOM;
        if (made) cell.write(rest);
        return Step.BACK;
    }

    private void noteLaid(Change change, Change now) {
        if (now.cell().isInBlock()) laid.put(change.cell(), now);
    }

    private Step edited(Change change, @Nullable Cell cell) {
        if (cell == null || cell.stack().isEmpty()) return Step.OVER;
        var next = cell.stack().copy();
        if (change.writes().isEmpty()) {
            if (!ItemStack.matches(next, change.made())) return Step.OVER;
            next = change.was();
        } else if (!edits.takeOff(next, row.author(), change.writes())) {
            return Step.OVER;
        }
        return cell.write(next) ? Step.BACK : Step.NO_ROOM;
    }

    private Step taken(Change change, @Nullable Cell cell, ServerPlayer author) {
        int count = Math.min(Pockets.count(author, change.was()), change.was().getCount());
        if (cell == null || count == 0) return Step.OVER;
        var back = change.was().copyWithCount(count);
        cell.ref().holder().ifLeft(place -> {
            var level = cell.level();
            ItemEvents.replayingBlockUse(author, level, place.pos(), level.getBlockState(place.pos()));
        });
        var now = lay(server, cell, back);
        if (now == null) return Step.NO_ROOM;
        noteLaid(change, now);
        Pockets.take(author, back);
        return Step.BACK;
    }

    /**
     * Puts a stack into a cell that is empty or holds the same thing, else into another free one of the same store or bag.
     *
     * @return the cell that has it, what was in there before and what is in there now; null without room for it
     */
    @Nullable
    static Change lay(MinecraftServer server, Cell cell, ItemStack stack) {
        var before = cell.stack().copy();
        boolean joins = ItemStack.isSameItemSameComponents(before, stack);
        var next = joins ? before.copyWithCount(before.getCount() + stack.getCount()) : stack;
        return (before.isEmpty() || joins) && cell.takes(next) && cell.write(next) ? new Change(cell.ref(), before, next)
                : beside(server, cell, stack);
    }

    /** @return as {@link #lay} */
    @Nullable
    private static Change beside(MinecraftServer server, Cell cell, ItemStack stack) {
        var other = elsewhere(server, cell, stack);
        return other != null && other.write(stack) ? new Change(other.ref(), ItemStack.EMPTY, stack) : null;
    }

    private Step put(Change change, @Nullable Cell cell, ServerPlayer author) {
        if (cell == null || !ItemStack.isSameItemSameComponents(cell.stack(), change.made())) return Step.OVER;
        var now = cell.stack();
        var back = change.made().copyWithCount(Math.min(now.getCount(), change.made().getCount()));
        if (!Pockets.fits(author.getInventory(), List.of(back))
                || !cell.write(now.copyWithCount(now.getCount() - back.getCount()))) return Step.NO_ROOM;
        Pockets.give(author.getInventory(), back);
        return Step.BACK;
    }

    /**
     * Another free cell of the same store or bag. A body does not put on what it had not worn there; what a player wore in a
     * Curios slot goes into his bag.
     */
    @Nullable
    static Cell elsewhere(MinecraftServer server, Cell cell, ItemStack stack) {
        var ref = cell.ref();
        if (ref.part() == CellRef.Part.WORN) return null;
        var part = ref.part() == CellRef.Part.CURIO ? CellRef.Part.BAG : ref.part();
        var store = ref.holder().map(place -> Cells.in(cell.level(), place.pos()), id -> {
            var body = Cells.body(server, id);
            return body == null ? null : Cells.of(body);
        });
        return store == null ? null : store.cells().stream().filter(other -> other.ref().part() == part
                && other.stack().isEmpty() && other.takes(stack)).findFirst().orElse(null);
    }

    private Step ground(ItemStack stack) {
        var cell = row.changes().getFirst().cell();
        var body = cell.holder().right().map(id -> Cells.body(server, id)).orElse(null);
        var place = body == null ? row.place() : GlobalPos.of(body.level().dimension(), body.blockPosition());
        var level = server.getLevel(place.dimension());
        var lying = level == null ? null : Cell.drop(level, Vec3.atCenterOf(place.pos()), stack);
        if (lying == null) return Step.NO_ROOM;
        // A rewind that puts the stack back into a chest has to take this one away. From anywhere else it is the only one.
        if (!cell.isInBlock()) TwohRewindJournal.recordEntity(level, lying.getUUID(),
                TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
        tell.accept(Component.translatable("gui.rotp_twoh.external.moved", WriteRun.writable(WriteRun.name(stack)),
                place.pos().getX(), place.pos().getY(), place.pos().getZ()));
        return Step.BACK;
    }

    /** No rewind takes an undo back on a body, nor on the one who gave or got something by it. */
    private void keep(UUID body) {
        var found = Cells.body(server, body);
        if (found != null) TwohRewindJournal.recordEntity((ServerLevel) found.level(), body,
                TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
    }
}
