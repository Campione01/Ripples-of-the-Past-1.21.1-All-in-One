package rotp.addons.twoh.client.overwrite;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.slots.CellRef;

/**
 * What the server has told this client of the cells he looks into: of a chest or a cart, of a body, of his own bag. Only the
 * payload adapter fills it. Client thread only.
 */
public final class OwCells {
    /**
     * One cell with what lies in it. A cell whose content changed comes with another row.
     *
     * @param row     that of its {@link TargetKind#CELL} target
     * @param place   from 0 through both halves of a large chest; the ordinal of the {@code EquipmentSlot} for a worn or held
     *                thing; the number in the player's inventory for a bag; a number of its own for a Curios slot
     * @param item    null for an empty one
     * @param against OK, or why nothing can be written on what lies there
     */
    public record Row(int row, CellRef.Part part, int place, @Nullable OwItems.Held item, StateCode against) {}

    /**
     * What lies in one target of the page.
     *
     * @param state    OK, or why he cannot look into it; there are no cells then
     * @param unopened nobody has opened it yet, so nothing is decided about what lies in it
     * @param whole    the row of the {@link TargetKind#CELL} target for all of them at once; -1 where there is none
     * @param free     the row of the free cell that what he holds would go into; -1 where there is none
     */
    public record Inside(SessionNonce session, TargetKind kind, int row, StateCode state, boolean unopened, int whole,
            int free, List<Row> cells) {
        private @Nullable Row cell(int row) {
            return cells.stream().filter(cell -> cell.row() == row).findFirst().orElse(null);
        }

        private @Nullable Row at(CellRef.Part part, int place) {
            return cells.stream().filter(cell -> cell.part() == part && cell.place() == place).findFirst().orElse(null);
        }
    }

    private static @Nullable BiConsumer<TargetKind, Integer> watcher;
    private static @Nullable Inside inside;
    private static TargetKind watched = TargetKind.NONE;
    private static int watchedRow = -1;
    /** The rows of cells whose content changed while he looked, each with the row that came after it. */
    private static final Map<Integer, Integer> NEXT = new HashMap<>();

    private OwCells() {}

    /** {@code watcher} asks the server for the cells of a target of the open page, and for none with {@link TargetKind#NONE}. */
    public static void install(BiConsumer<TargetKind, Integer> watcher) {
        OwCells.watcher = watcher;
    }

    /** He looks into this target, or into none any more. The answer comes later and again after each change in it. */
    public static void watch(TargetKind kind, int row) {
        if (watcher == null || OwState.page() == null || kind == watched && row == watchedRow) return;
        watched = kind;
        watchedRow = row;
        inside = null;
        NEXT.clear();
        watcher.accept(kind, row);
    }

    public static void accept(Inside told) {
        var page = OwState.page();
        if (page == null || !page.nonce().equals(told.session()) || told.kind() != watched || told.row() != watchedRow) return;
        if (inside != null) {
            for (var before : inside.cells()) {
                var now = told.at(before.part(), before.place());
                if (now != null && now.row() != before.row()) NEXT.put(before.row(), now.row());
            }
            if (inside.whole() >= 0 && told.whole() >= 0 && inside.whole() != told.whole()) NEXT.put(inside.whole(), told.whole());
        }
        inside = told;
    }

    /** What lies in this target; null while the server has not said it. */
    public static @Nullable Inside of(TargetKind kind, int row) {
        return inside != null && inside.kind() == kind && inside.row() == row ? inside : null;
    }

    /** The cell of this row as long as it is as he saw it; null for all of a store at once. */
    public static @Nullable Row cell(int row) {
        return inside == null ? null : inside.cell(row);
    }

    /** Whether this row still stands for what he saw. */
    public static boolean present(int row) {
        return row >= 0 && inside != null && (inside.whole() == row || cell(row) != null);
    }

    /** The row that the same cell has now, whatever lies in it; the same row while nothing has changed or nobody knows. */
    public static int now(int row) {
        int now = row;
        while (NEXT.containsKey(now)) now = NEXT.get(now);
        return now;
    }

    /** A new page looks into nothing yet. */
    public static void reset() {
        inside = null;
        NEXT.clear();
        watched = TargetKind.NONE;
        watchedRow = -1;
    }
}
