package rotp.addons.twoh.client.overwrite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import rotp.addons.twoh.client.overwrite.WriteReceipts.Line;
import rotp.addons.twoh.client.overwrite.WriteReceipts.Receipt;

/**
 * The answers to this client's writes of the last while. Every request has an answer of its own, so a batch longer than
 * one request ({@link OwRequests#MAX_BATCH_ROWS}) gets several within one tick: who tells them reads all that came.
 */
final class ReceiptBook {
    private final int keepTicks;
    private final Deque<Receipt> receipts = new ArrayDeque<>();
    private long last;

    ReceiptBook(int keepTicks) {
        this.keepTicks = keepTicks;
    }

    void add(List<Line> lines, boolean batch, long now) {
        receipts.removeIf(receipt -> !fresh(receipt, now));
        receipts.add(new Receipt(lines, batch, now, ++last));
    }

    /** The number of the newest answer, 0 before the first; it only ever grows. */
    long last() {
        return last;
    }

    /** What came after the answer of that number, oldest first. */
    List<Receipt> after(long seq) {
        return receipts.stream().filter(receipt -> receipt.seq() > seq).toList();
    }

    /** The answers still fresh to what was asked for at {@code asked} (game time), newest first. */
    List<Receipt> since(long asked, long now) {
        List<Receipt> out = new ArrayList<>();
        for (var it = receipts.descendingIterator(); it.hasNext(); ) {
            Receipt receipt = it.next();
            if (receipt.at() >= asked && fresh(receipt, now)) {
                out.add(receipt);
            }
        }
        return out;
    }

    private boolean fresh(Receipt receipt, long now) {
        return receipt.at() <= now && now - receipt.at() <= keepTicks;
    }

    void clear() {
        receipts.clear();
    }
}
