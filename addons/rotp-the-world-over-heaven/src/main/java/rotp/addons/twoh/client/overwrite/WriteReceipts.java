package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.Result;

import net.minecraft.network.chat.Component;

/**
 * The server's answer to a write (owner, 2026-12-11: a write is real at once). A write from the page or a quick-write
 * strike ends without a charge before it. What charges has a START (Over Heaven, and a world write, which he speaks
 * first), and its END is dropped when the charge it ends is already gone (a dimension change, the host's switch).
 */
public final class WriteReceipts {
    private WriteReceipts() {}

    /** One entry of an answer, with the page row it was written on. */
    public record Line(TargetKind kind, int row, Result result) {}

    /** One answer: its entries, whether it was a batch, and when it came (client game time). */
    public record Receipt(List<Line> lines, boolean batch, long at, long seq) {
        public Receipt {
            lines = List.copyOf(lines);
        }
    }

    /** The first answer on this row among those that came after a press, oldest first; null while none has come. */
    @Nullable
    public static Line answer(List<Receipt> since, TargetKind kind, int row) {
        for (Receipt receipt : since) {
            for (Line line : receipt.lines()) {
                if (line.kind() == kind && line.row() == row) {
                    return line;
                }
            }
        }
        return null;
    }

    /** Whether an END is shown: any END of a running charge, and an END that never charged at all. */
    public static boolean shown(boolean charging, int requiredTicks) {
        return charging || !endsCharge(requiredTicks);
    }

    /** Whether an END is the running charge's: a write made while it runs, or refused before it began, has no length. */
    public static boolean endsCharge(int requiredTicks) {
        return requiredTicks > 0;
    }

    /** The mark rows a batch wrote: they leave the selection; the rows it could not write stay ticked. */
    public static List<Integer> writtenMarks(List<Line> lines) {
        List<Integer> out = new ArrayList<>();
        for (Line line : lines) {
            if (line.kind() == TargetKind.MARK && line.result().succeeded()) {
                out.add(line.row());
            }
        }
        return out;
    }

    /** Why each mark row of a batch was left as it was, by its row. */
    public static Map<Integer, Component> batchReasons(List<Line> lines) {
        Map<Integer, Component> out = new HashMap<>();
        for (Line line : lines) {
            Component why = line.kind() == TargetKind.MARK ? OwFeedback.why(line.result()) : null;
            if (why != null) {
                out.put(line.row(), why);
            }
        }
        return out;
    }

    /** The batch's one line on what did not go: how many, and their names; null when every row was written. */
    @Nullable
    public static Component batchFailures(List<Line> lines) {
        List<Component> names = new ArrayList<>();
        for (Line line : lines) {
            if (!OwFeedback.quiet(line.result())) {
                names.add(line.result().target());
            }
        }
        if (names.isEmpty()) {
            return null;
        }
        net.minecraft.network.chat.MutableComponent joined = Component.empty();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                joined.append(Component.translatable("gui.rotp_twoh.page.batch.failed.sep"));
            }
            joined.append(names.get(i));
        }
        return Component.translatable("gui.rotp_twoh.page.batch.failed", names.size(), joined);
    }

    /**
     * The entry of a single write on this row with this operation, if the answer has one; a refusal before the write
     * names no operation, so it is this row's whatever was chosen. The world's one row takes many writes, so there the
     * operation always counts: a world rule's is -1.
     */
    @Nullable
    public static Line lineFor(@Nullable Receipt receipt, TargetKind kind, int row, int opIndex) {
        return line(receipt, kind, row, op -> op == opIndex || op < 0 && kind != TargetKind.WORLD);
    }

    /** That entry of the newest of these answers that has one ({@code receipts} newest first). */
    @Nullable
    public static Line lineFor(List<Receipt> receipts, TargetKind kind, int row, int opIndex) {
        for (Receipt receipt : receipts) {
            Line line = lineFor(receipt, kind, row, opIndex);
            if (line != null) {
                return line;
            }
        }
        return null;
    }

    /** The entry of a single write on this row, whatever it wrote: for a target that is gone or became another. */
    @Nullable
    public static Line lineOn(@Nullable Receipt receipt, TargetKind kind, int row) {
        return line(receipt, kind, row, op -> true);
    }

    /**
     * A write over an area has an entry for all it met, each on the row he chose it around: one that was written stands
     * for them, else the first refusal. A batch over several rows answers in the batch.
     */
    @Nullable
    private static Line line(@Nullable Receipt receipt, TargetKind kind, int row, IntPredicate op) {
        if (receipt == null || receipt.batch() && receipt.lines().stream().anyMatch(
                line -> line.kind() != kind || line.row() != row)) {
            return null;
        }
        Line refused = null;
        for (Line line : receipt.lines()) {
            if (line.kind() != kind || line.row() != row || !op.test(line.result().opIndex())) {
                continue;
            }
            if (line.result().succeeded()) {
                return line;
            }
            refused = refused != null ? refused : line;
        }
        return refused;
    }
}
