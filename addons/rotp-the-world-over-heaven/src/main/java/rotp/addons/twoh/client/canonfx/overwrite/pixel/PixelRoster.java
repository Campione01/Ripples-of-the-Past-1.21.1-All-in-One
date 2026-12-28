package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/** Who has which of a kind's places on the sheet: each keeps its own for as long as it is seen. Render thread only. */
final class PixelRoster {
    private record Seat(int index, PixelSlot slot) {}

    private final IntFunction<PixelSlot> places;
    private final int most;
    private final Map<Long, Seat> seats = new HashMap<>();
    private final Deque<Integer> free = new ArrayDeque<>();

    PixelRoster(int most, IntFunction<PixelSlot> places) {
        this.most = most;
        this.places = places;
        clear();
    }

    /** All are made anew: one that is still being painted might never come back. */
    void clear() {
        seats.clear();
        free.clear();
        for (int i = 0; i < most; i++) {
            free.add(i);
        }
    }

    /** Whoever is not among these gives its place up. */
    void keep(Set<Long> keys) {
        seats.entrySet().removeIf(seat -> {
            boolean gone = !keys.contains(seat.getKey());
            if (gone) {
                seat.getValue().slot().drop();
                free.add(seat.getValue().index());
            }
            return gone;
        });
    }

    /** After {@link #keep} with no more keys than there are places, of which this is one. */
    PixelSlot of(long key) {
        return seats.computeIfAbsent(key, k -> {
            int index = free.remove();
            return new Seat(index, places.apply(index));
        }).slot();
    }
}
