package rotp.addons.twoh.client.overwrite.page;

import java.util.List;
import java.util.function.LongFunction;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.WriteReceipts.Line;
import rotp.addons.twoh.client.overwrite.WriteReceipts.Receipt;

/**
 * What he wrote last, for as long as he has changed nothing of it. It is there now, so the rules would say that it is
 * so already: until he picks something else the page tells no reason against it. A double click on its button is one
 * press.
 */
final class WrittenChoice {
    /**
     * {@code last} is the number of the newest answer as he pressed: his own comes after it. {@code at} is when, in
     * client game ticks.
     */
    private record Press(TargetKind kind, int row, int op, Object choice, long last, long at) {}

    private final LongFunction<List<Receipt>> answersAfter;
    @Nullable
    private Press press;
    private boolean answered;
    @Nullable
    private Object written;

    /** {@code answersAfter} gives the server's answers after the one of that number, oldest first. */
    WrittenChoice(LongFunction<List<Receipt>> answersAfter) {
        this.answersAfter = answersAfter;
    }

    void pressed(TargetKind kind, int row, int op, Object choice, long last, long now) {
        press = new Press(kind, row, op, choice, last, now);
        answered = false;
        written = null;
    }

    /** What he wrote changed the target itself: the same button and the same choice now name what that became. */
    void moved(TargetKind kind, int row, Object choice) {
        if (press != null) {
            press = new Press(kind, row, press.op(), choice, press.last(), press.at());
        }
        written = choice;
    }

    /** Whether the button of this write {@linkplain OwRequests#takesAgain takes a press} now. */
    boolean takes(TargetKind kind, int row, int op, long now) {
        settle();
        return press == null || press.kind() != kind || press.row() != row || press.op() != op
                || OwRequests.takesAgain(press.at(), answered, now);
    }

    private void settle() {
        if (press == null || answered) {
            return;
        }
        for (Receipt receipt : answersAfter.apply(press.last())) {
            Line line = WriteReceipts.lineFor(receipt, press.kind(), press.row(), press.op());
            if (line != null) {
                answered = true;
                written = line.result().succeeded() ? press.choice() : null;
                return;
            }
        }
    }

    /** Whether {@code choice}, all that is chosen now, is what he wrote last. */
    boolean stands(Object choice) {
        settle();
        if (written != null && !written.equals(choice)) {
            written = null;
        }
        return written != null;
    }
}
