package rotp.addons.twoh.client.overwrite.page;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import rotp.addons.twoh.client.overwrite.OwRequests;

/**
 * For the buttons that take their own row off a list (Restore, End). The row below moves up under the pointer, and the
 * second click of a double click would take that one as well: after a row went they take no press for a moment, and a
 * row that was pressed takes none until its answer is there. Times are client game ticks.
 */
final class RowGuard {
    private Object list = Set.of();
    private Set<Long> rows = Set.of();
    private final Map<Long, Long> pressed = new HashMap<>();
    private long settled = Long.MIN_VALUE;

    /** What the list shows now: {@code of} says whose rows these are, and another one's start anew. */
    void show(Object of, Collection<Long> ids, long now) {
        if (!of.equals(list)) {
            list = of;
            pressed.clear();
            settled = now;
        }
        else if (!ids.containsAll(rows)) {
            settled = now + OwRequests.DOUBLE_CLICK_TICKS;
        }
        rows = Set.copyOf(ids);
        pressed.entrySet().removeIf(press -> !rows.contains(press.getKey())
                || now - press.getValue() >= OwRequests.ANSWER_TICKS);
    }

    /** Whether this row's button takes a press now. */
    boolean takes(long id, long now) {
        return now >= settled && !pressed.containsKey(id);
    }

    void press(long id, long now) {
        pressed.put(id, now);
    }

    /** The server left it as it was: he may press again. */
    void refused(long id) {
        pressed.remove(id);
    }
}
