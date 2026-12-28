package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohCells.Lock;
import rotp.addons.twoh.TwohCells.Shown;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteCellPayloads;
import rotp.addons.twoh.net.OverwriteCellPayloads.CellRow;
import rotp.addons.twoh.net.OverwriteCellPayloads.Held;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.slots.Cell;
import rotp.addons.twoh.overwrite.slots.CellRef;
import rotp.addons.twoh.overwrite.slots.Cells;

/**
 * The cells his page shows. A row stands for one cell with one content, or for a whole store as it was: what has changed since
 * has a new row, so a press never meets anything but what he saw.
 */
final class TwohCellPage {
    /** More than he can have on his screen by far; the rows beyond it are the oldest and changed long ago. */
    private static final int MOST_ROWS = 2048;

    private final Map<Integer, Lock> rows = new LinkedHashMap<>();
    private final Map<CellRef, CellRow> shown = new HashMap<>();
    /** Curios slots in the order he first saw them: their sizes change, and a place must keep its number on his screen. */
    private final List<CellRef> curios = new ArrayList<>();
    private int nextRow;
    private int whole = -1;
    private TargetRef watched = TargetRef.NONE;
    private @Nullable Held told;

    void watch(TargetRef holder) {
        if (!holder.equals(watched)) curios.clear();
        watched = holder;
        told = null;
    }

    @Nullable Bound resolve(int row) {
        var lock = rows.get(row);
        return lock == null ? null : Bound.cell(lock);
    }

    /** What there is to tell him of the cells he looks at; null when he knows it already or looks at none. */
    @Nullable Held news(ServerPlayer player, TwohOverwritePage page) {
        if (watched.equals(TargetRef.NONE)) return null;
        var now = look(player, page);
        if (now.equals(told)) return null;
        told = now;
        return now;
    }

    private Held look(ServerPlayer player, TwohOverwritePage page) {
        var stand = TwohOverwriteRuntime.standFor(player);
        var bound = page.resolve(watched);
        if (stand == null || bound == null) return nothing(page, Code.TARGET_LOST, false);
        var holder = TwohCells.holder(player, stand, bound);
        if (holder.code() != Code.OK) return nothing(page, holder.code(), false);
        var found = holder.found();
        if (found.state() != Cells.State.OPEN) {
            return nothing(page, found.state() == Cells.State.NONE ? Code.WRONG_TARGET : found.state() == Cells.State.LOST
                    ? Code.TARGET_LOST : Code.OK, found.state() == Cells.State.UNOPENED);
        }
        var same = new HashMap<CellRef, CellRow>();
        for (var cell : found.cells()) {
            var before = shown.get(cell.ref());
            if (before != null && isStill(before, bound, cell)) same.put(cell.ref(), before);
        }
        int room = OverwriteCellPayloads.PICTURES_BYTES - same.values().stream().mapToInt(CellRow::pictureBytes).sum();
        var cells = new ArrayList<CellRow>();
        for (var cell : found.cells()) {
            int place = place(found, cell.ref());
            var row = same.get(cell.ref());
            if (row == null) {
                row = row(player, bound, place, cell, room);
                room -= row.pictureBytes();
            }
            cells.add(row);
        }
        shown.clear();
        for (int index = 0; index < cells.size(); index++) shown.put(found.cells().get(index).ref(), cells.get(index));
        boolean store = bound.object() != null && cells.size() > 1
                && cells.stream().allMatch(cell -> cell.part() == CellRef.Part.STORE);
        whole = store ? wholeRow(bound, cells) : -1;
        forgetOld(cells);
        var free = holder.body() == player ? null : free(player, found.cells());
        return new Held(page.nonce(), watched, Code.OK, false, whole, free == null ? -1 : shown.get(free.ref()).row(), cells);
    }

    private Held nothing(TwohOverwritePage page, Code state, boolean unopened) {
        return new Held(page.nonce(), watched, state, unopened, -1, -1, List.of());
    }

    private int place(Cells.Found found, CellRef cell) {
        if (cell.part() != CellRef.Part.CURIO) return found.number(cell);
        if (!curios.contains(cell)) curios.add(cell);
        return curios.indexOf(cell);
    }

    /** Where what he holds would go: something to wear onto its own place, all else into the first free cell that takes it. */
    private static @Nullable Cell free(ServerPlayer player, List<Cell> cells) {
        var held = player.getMainHandItem();
        if (held.isEmpty()) return null;
        var open = cells.stream().filter(cell -> cell.stack().isEmpty()
                && cell.takes(held.copyWithCount(Math.min(held.getCount(), cell.limit(held))))).toList();
        var worn = player.getEquipmentSlotForItem(held);
        // To the game a ring is only something to hold.
        return first(open, cell -> worn.isArmor() && isPlace(cell, worn))
                .or(() -> first(open, cell -> cell.part() == CellRef.Part.CURIO))
                .or(() -> first(open, cell -> isPlace(cell, worn)))
                .orElse(open.isEmpty() ? null : open.getFirst());
    }

    private static Optional<Cell> first(List<Cell> cells, Predicate<CellRef> chosen) {
        return cells.stream().filter(cell -> chosen.test(cell.ref())).findFirst();
    }

    private static boolean isPlace(CellRef cell, EquipmentSlot slot) {
        return switch (cell.part()) {
            case WORN -> cell.slot() == slot.ordinal();
            case BAG -> slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && cell.slot() == slot.getIndex(Inventory.INVENTORY_SIZE);
            case STORE, CURIO -> false;
        };
    }

    private boolean isStill(CellRow before, Bound holder, Cell cell) {
        var lock = rows.get(before.row());
        return lock != null && lock.holder().equals(holder) && lock.cells().getFirst().is(cell);
    }

    private CellRow row(ServerPlayer player, Bound holder, int place, Cell cell, int mostPictureBytes) {
        var stack = cell.stack().copy();
        return new CellRow(add(holder, List.of(new Shown(cell.ref(), stack)), false), cell.ref().part(), place,
                TwohOverwriteView.itemSnapshot(player, stack, mostPictureBytes), TwohCells.against(player, stack));
    }

    private int wholeRow(Bound holder, List<CellRow> cells) {
        var now = cells.stream().map(cell -> rows.get(cell.row()).cells().getFirst()).toList();
        var lock = rows.get(whole);
        return lock != null && lock.holder().equals(holder) && same(lock.cells(), now) ? whole : add(holder, now, true);
    }

    private static boolean same(List<Shown> before, List<Shown> now) {
        if (before.size() != now.size()) return false;
        for (int index = 0; index < now.size(); index++) {
            var one = before.get(index);
            var other = now.get(index);
            if (!one.cell().equals(other.cell()) || !ItemStack.matches(one.stack(), other.stack())) return false;
        }
        return true;
    }

    private int add(Bound holder, List<Shown> cells, boolean all) {
        rows.put(nextRow, new Lock(nextRow, holder, cells, all));
        return nextRow++;
    }

    private void forgetOld(List<CellRow> cells) {
        if (rows.size() <= MOST_ROWS) return;
        var kept = cells.stream().map(CellRow::row).collect(java.util.stream.Collectors.toSet());
        kept.add(whole);
        var oldest = rows.keySet().iterator();
        while (rows.size() > MOST_ROWS && oldest.hasNext()) {
            if (!kept.contains(oldest.next())) oldest.remove();
        }
    }
}
