package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.Result;

import net.minecraft.network.chat.Component;

/**
 * The server's answer to a write (owner, 2026-12-11: a write is real at once). A write from the page or a quick-write
 * strike ends without a charge before it; only a charged write (Over Heaven) has a START, and its END is dropped when
 * the charge it ends is already gone (a dimension change, the host's switch).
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

    /** Whether an END is shown: any END of a running charge, and an END that never charged at all. */
    public static boolean shown(boolean charging, int requiredTicks) {
        return charging || requiredTicks <= 0;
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

    /** The batch's one line on what did not go: how many, and their names; null when every row was written. */
    @Nullable
    public static Component batchFailures(List<Line> lines) {
        List<Component> names = new ArrayList<>();
        for (Line line : lines) {
            if (!line.result().succeeded() && line.result().code() != OwCodes.ResultCode.CANCELLED) {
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
     * names no operation, so it is this row's whatever was chosen.
     */
    @Nullable
    public static Line lineFor(@Nullable Receipt receipt, TargetKind kind, int row, int opIndex) {
        if (receipt == null || receipt.batch()) {
            return null;
        }
        for (Line line : receipt.lines()) {
            int op = line.result().opIndex();
            if (line.kind() == kind && line.row() == row && (op < 0 || op == opIndex)) {
                return line;
            }
        }
        return null;
    }
}
