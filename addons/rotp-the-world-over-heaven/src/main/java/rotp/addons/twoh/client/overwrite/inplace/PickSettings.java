package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Where the settings of the picking window stand below its pictures: in as few rows as there is a way to, closer together
 * where that spares one. Pure, in GUI pixels.
 */
final class PickSettings {
    /** From the left end of its row, the first of which is 0. */
    record Place(int x, int row, int width) {}

    private final List<Place> places;
    private final int rows;

    private PickSettings(List<Place> places, int rows) {
        this.places = places;
        this.rows = rows;
    }

    /** @param words of each setting, in their order, how wide its words can get */
    static PickSettings of(List<Integer> words, int room) {
        return Stream.of(spread(words, room, false), spread(words, room, true))
                .min(Comparator.comparingInt(PickSettings::rows)).orElseThrow();
    }

    private static PickSettings spread(List<Integer> words, int room, boolean close) {
        int padding = close ? PickLook.CHOICE_PADDING_CLOSE : PickLook.CHOICE_PADDING;
        int gap = close ? PickLook.CHOICE_GAP_CLOSE : PickLook.CHOICE_GAP;
        int least = close ? PickLook.CHOICE_LEAST_WIDTH_CLOSE : PickLook.CHOICE_LEAST_WIDTH;
        List<Place> places = new ArrayList<>();
        int x = 0;
        int rows = 0;
        for (int each : words) {
            int width = Math.max(least, each + padding);
            if (rows == 0 || x + width > room) {
                x = 0;
                rows++;
            }
            places.add(new Place(x, rows - 1, width));
            x += width + gap;
        }
        return new PickSettings(places, rows);
    }

    int rows() {
        return rows;
    }

    /** Whether the same settings gain nothing in the room that {@code other} was made for. */
    boolean isAsGoodAs(PickSettings other) {
        return rows <= other.rows;
    }

    Place at(int setting) {
        return places.get(setting);
    }
}
