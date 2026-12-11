package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import rotp.addons.twoh.client.overwrite.OwCodes.DeadCategory;
import rotp.addons.twoh.client.overwrite.OwModel.DeadRow;

/** The dead area's order (brief 5.1b): followers and players first, then the most recent death first. */
public final class DeadOrder {
    private DeadOrder() {}

    static final Comparator<DeadRow> ORDER = Comparator
            .comparingInt((DeadRow r) -> r.category() == DeadCategory.OTHER ? 1 : 0)
            .thenComparingLong(DeadRow::secondsAgo)
            .thenComparingInt(DeadRow::row);

    public static List<DeadRow> sorted(List<DeadRow> rows) {
        List<DeadRow> copy = new ArrayList<>(rows);
        copy.sort(ORDER);
        return copy;
    }
}
