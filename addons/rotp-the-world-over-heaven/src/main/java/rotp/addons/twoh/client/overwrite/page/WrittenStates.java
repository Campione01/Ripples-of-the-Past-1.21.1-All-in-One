package rotp.addons.twoh.client.overwrite.page;

import java.util.List;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.StateRecord;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.page.PageOps.Target;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** What is written on a target, record by record, and taking one of them back. Draws nothing. Client thread. */
final class WrittenStates {
    /**
     * A record as it stands now.
     *
     * @param op    what wrote it; null when this server has no such operation any more
     * @param label its words, with the seconds it has left when it ends by itself
     * @param open  whether it can be taken back at all; its price is the record's, 0 for free
     * @param takes whether a press does so now: not while one is on its way, nor just after another record went
     */
    record Entry(StateRecord record, @Nullable OpDef op, Component label, boolean open, boolean takes) {}

    /** A record that ends by itself: its name, the seconds it has left. */
    private static final String LEFT = "gui.rotp_twoh.page.state.left";

    private final PageSession session;
    private final PageAnswers answers;
    private final RowGuard guard = new RowGuard();

    WrittenStates(PageSession session, PageAnswers answers) {
        this.session = session;
        this.answers = answers;
    }

    /** The records on this target, in the server's order; once for each look at them. */
    List<Entry> on(TargetKind kind, int row) {
        List<StateRecord> records = records(session.page(), kind, row);
        long now = session.gameTime();
        guard.show(new Target(kind, row), records.stream().map(record -> (long) record.recordIndex()).toList(), now);
        OpDef restore = restore();
        WriteReceipts.Line refused = restore == null ? null : answers.to(kind, row, restore);
        if (refused != null && !refused.result().succeeded()) {
            records.forEach(record -> guard.refused(record.recordIndex()));
        }
        return records.stream().map(record -> {
            boolean open = restore != null && record.restorePrice() >= 0;
            return new Entry(record, session.operations().stream().filter(op -> op.index() == record.opIndex()).findFirst()
                    .orElse(null), label(record, now), open, open && guard.takes(record.recordIndex(), now));
        }).toList();
    }

    private static List<StateRecord> records(OwModel.Page page, TargetKind kind, int row) {
        return switch (kind) {
            case SELF -> page.self().states();
            case MARK -> page.mark(row).map(mark -> mark.truth().states()).orElse(List.of());
            case STAND -> page.stand(row).map(OwModel.StandRow::states).orElse(List.of());
            case CROSSHAIR -> page.crosshair() == null ? List.of() : page.crosshair().truth().states();
            default -> List.of();
        };
    }

    static Component label(StateRecord record, long now) {
        int left = StateTimes.secondsLeft(record.expiresAt(), now);
        return left < 0 ? record.label() : ending(record.label(), left);
    }

    private static Component ending(Component name, Object secondsLeft) {
        return Component.translatableWithFallback(LEFT, "%1$s · %2$s s left", name, secondsLeft);
    }

    /**
     * An entry's label for a row that may be too narrow for it: the time it has left stays whole and its name gives way,
     * as in {@link PlaceRow#line}. One without a time comes back as it is. Pure.
     *
     * @param width   the room for it, in the unit of {@code measure}
     * @param measure how wide a text is
     */
    static Component fitted(Component label, int width, ToIntFunction<Component> measure) {
        if (!(label.getContents() instanceof TranslatableContents words) || !words.getKey().equals(LEFT)
                || !(words.getArgs()[0] instanceof Component name)) {
            return label;
        }
        int whole = measure.applyAsInt(label);
        if (whole <= width) {
            return label;
        }
        FitAudit.cut(label, whole, width);
        Object left = words.getArgs()[1];
        int room = width - measure.applyAsInt(ending(Component.empty(), left));
        return ending(Component.literal(PlaceRow.cut(name.getString(), room, measure)), left);
    }

    /** The operation that takes a record back; null when this server has none. */
    @Nullable
    OpDef restore() {
        return session.operations().stream().filter(PageOps::isRestore).findFirst().orElse(null);
    }

    /** Takes a record back at the price it shows, and says whether it was sent; what came of it arrives as an answer. */
    boolean takeBack(TargetKind kind, int row, Entry entry) {
        OpDef restore = restore();
        int index = entry.record().recordIndex();
        if (restore == null || !entry.open() || !guard.takes(index, session.gameTime())) {
            return false;
        }
        guard.press(index, session.gameTime());
        OwRequests.inscribe(session.page().nonce(), kind, row, restore.index(), 0, index, entry.record().restorePrice());
        return true;
    }
}
