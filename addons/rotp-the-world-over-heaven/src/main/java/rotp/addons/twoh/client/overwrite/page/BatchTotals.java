package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;

/**
 * What a batch on the Marks tab sends and costs (frontend brief 17.4): every ticked row the operation can be used on,
 * except favourites when more than one row is ticked (the server passes them by in a request of several rows); their
 * prices summed (a price the client cannot tell yet counts nothing); the charge for that sum, at most 8 seconds. Pure,
 * so the totals for 1, 5 and 32 rows can be checked (brief 17.11).
 */
public final class BatchTotals {
    /** The longest a batch charges: 8 seconds. */
    public static final int MAX_CHARGE_TICKS = 160;

    /** One ticked row: its price for this operation, whether it can be used on it, whether it is a favourite. */
    public record Entry(int row, long price, boolean usable, boolean favourite) {}

    /** The rows that go in the request, in order, and their total price. */
    public record Result(List<Integer> rows, long total) {
        public int count() {
            return rows.size();
        }
    }

    private BatchTotals() {}

    /** Whether a ticked row is passed by: a favourite among several, or one the operation cannot be used on. */
    public static boolean passedBy(Entry e, boolean several) {
        return several && e.favourite() || !e.usable();
    }

    public static Result of(List<Entry> ticked) {
        boolean several = ticked.size() > 1;
        List<Integer> rows = new ArrayList<>();
        long total = 0;
        for (Entry e : ticked) {
            if (passedBy(e, several)) {
                continue;
            }
            rows.add(e.row());
            if (e.price() > 0) {
                long sum = total + e.price();
                total = ((total ^ sum) & (e.price() ^ sum)) < 0 ? Long.MAX_VALUE : sum;
            }
        }
        return new Result(List.copyOf(rows), total);
    }

    /** The charge for the sum, as the shared cost class gives it, capped at 8 seconds. */
    public static int chargeTicks(int ticksForTotal) {
        return Math.max(0, Math.min(MAX_CHARGE_TICKS, ticksForTotal));
    }
}
