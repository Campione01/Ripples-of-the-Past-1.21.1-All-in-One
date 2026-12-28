package rotp.addons.twoh.client.overwrite.page;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.WriteReceipts.Line;
import rotp.addons.twoh.client.overwrite.WriteReceipts.Receipt;
import rotp.addons.twoh.client.overwrite.page.PageOps.Target;

/**
 * Which of the server's answers are told, and on what: those to his last press, until he touches the page again. When a
 * change of form made the target another one, its answer goes on with that. Draws nothing. Client thread.
 */
final class PageAnswers {
    private final PageSession session;
    /** The last answer from before he touched the page: it is not told any more. */
    private long told;
    /** The last answer that was taken in. */
    private long seen;
    /** The target the last change of form was asked on, what it became, and its answer. */
    @Nullable
    private Target was;
    @Nullable
    private Target became;
    private long changedBy;
    /** The target his own write took away. */
    @Nullable
    private Target taken;
    /** The target that was too far away when it was last looked at. */
    @Nullable
    private Target far;

    PageAnswers(PageSession session) {
        this.session = session;
        told = session.lastReceipt();
        seen = told;
    }

    /** From here on the answers so far are about something else than what is offered. */
    void touched() {
        told = session.lastReceipt();
    }

    /** He looks at a target anew. */
    void newTarget() {
        taken = null;
    }

    /**
     * Whether this target was too far away at the last call and is within reach now: then the answer that said so is not
     * told any more. Once each client tick, after {@link #arrived}.
     */
    boolean backInReach(TargetKind kind, int row) {
        Target target = new Target(kind, row);
        // the facts of what the crosshair was on are as old as the page, its distance is not
        OwModel.CrosshairRow cross = kind == TargetKind.CROSSHAIR || kind == TargetKind.CROSSHAIR_FRONT
                ? session.page().crosshair() : null;
        boolean tooFar = cross != null ? !cross.inReach() : OwRows.tooFar(kind, row);
        boolean back = !tooFar && target.equals(far);
        far = tooFar ? target : null;
        Line last = back ? beside(kind, row, null) : null;
        if (last != null && last.result().code() == ResultCode.OUT_OF_REACH) {
            touched();
        }
        return back;
    }

    /** The answers that came since the last call, oldest first; once each client tick, after {@link #changed}. */
    List<Receipt> arrived() {
        List<Receipt> out = session.receiptsAfter(seen);
        if (!out.isEmpty()) {
            seen = out.getLast().seq();
        }
        return out;
    }

    /** The answers to his last press, newest first, while they are fresh. */
    private List<Receipt> fresh() {
        return session.receiptsSince(Long.MIN_VALUE).stream().filter(receipt -> receipt.seq() > told).toList();
    }

    /** The target an answer names for this one: what it was before that write changed it. */
    private Target asWritten(Receipt receipt, TargetKind kind, int row) {
        Target target = new Target(kind, row);
        return was != null && receipt.seq() == changedBy && target.equals(became) ? was : target;
    }

    /** The answer to this operation on this target; null for none to tell. */
    @Nullable
    Line to(TargetKind kind, int row, OpDef op) {
        for (Receipt receipt : fresh()) {
            Target target = asWritten(receipt, kind, row);
            Line line = WriteReceipts.lineFor(receipt, target.kind(), target.row(), op.index());
            if (line != null) {
                return line;
            }
        }
        return null;
    }

    /** The newest answer on this target when it is not one to {@code open}, which tells its own; null for none. */
    @Nullable
    Line beside(TargetKind kind, int row, @Nullable OpDef open) {
        if (open != null && to(kind, row, open) != null) {
            return null;
        }
        for (Receipt receipt : fresh()) {
            Target target = asWritten(receipt, kind, row);
            Line line = WriteReceipts.lineOn(receipt, target.kind(), target.row());
            if (line != null) {
                return line;
            }
        }
        return null;
    }

    /** Whether this target, which is not there any more, went by what he wrote: then its going is the answer. */
    boolean tookAway(TargetKind kind, int row) {
        Line line = beside(kind, row, null);
        Target target = new Target(kind, row);
        // an undo takes away what he has made before what it was made of is there again
        if (line != null && (line.result().succeeded() || line.result().code() == ResultCode.RUNNING
                || line.result().code() == ResultCode.OCCUPIED)) {
            taken = target;
        }
        return target.equals(taken);
    }

    /**
     * In a renewed session: what {@code shown} became by a change of form he wrote; null when it is still itself, or not
     * listed any more.
     */
    @Nullable
    Target changed(OwModel.Page renewed, Target shown) {
        Receipt change = null;
        for (Receipt answer : session.receiptsAfter(Math.min(told, seen))) {
            Line first = answer.lines().isEmpty() ? null : answer.lines().getFirst();
            if (first != null && PageOps.follows(renewed, shown, new Target(first.kind(), first.row()))) {
                change = answer;
            }
        }
        if (change == null) {
            return null;
        }
        was = shown;
        became = PageOps.renewed(renewed, shown, shown);
        changedBy = change.seq();
        return became;
    }
}
