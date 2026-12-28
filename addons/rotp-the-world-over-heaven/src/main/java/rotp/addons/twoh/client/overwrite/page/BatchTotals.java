package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;

/**
 * What a batch on the Marks tab sends and costs (frontend brief 17.4): every ticked row the operation can be used on,
 * except favourites when more than one row is ticked (the server passes them by in a request of several rows); their
 * prices summed (a price the server has yet to tell counts nothing, and the sum is not known). Pure, so the totals for
 * 1, 5 and 32 rows can be checked (brief 17.11).
 */
public final class BatchTotals {
    /** One ticked row: its price for this operation, whether it can be used on it, whether it is a favourite. */
    public record Entry(int row, long price, boolean usable, boolean favourite) {}

    /** The rows that go in the request, in order, and their total price; {@code known} when it holds every row's. */
    public record Result(List<Integer> rows, long total, boolean known) {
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
        boolean known = true;
        for (Entry e : ticked) {
            if (passedBy(e, several)) {
                continue;
            }
            rows.add(e.row());
            known &= e.price() >= 0;
            if (e.price() > 0) {
                long sum = total + e.price();
                total = ((total ^ sum) & (e.price() ^ sum)) < 0 ? Long.MAX_VALUE : sum;
            }
        }
        return new Result(List.copyOf(rows), total, known);
    }
}
