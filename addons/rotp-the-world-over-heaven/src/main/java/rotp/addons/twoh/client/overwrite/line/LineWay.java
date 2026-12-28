package rotp.addons.twoh.client.overwrite.line;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * One thing a line can become. A press writes it as its controls stand ({@link TruthLines#write}).
 *
 * @param id       names the way within its line
 * @param place    its row in the list of all that can be rewritten; null for one that stands only at the line itself, where
 *                 that is told: most ways back, and what opens a thing that others lie in. A way back with a row stands at its
 *                 line as well, unless that is {@link TruthLine#usual}
 * @param says     what it makes true as it is set now, as short as it can be named, with the words of its controls marked in
 *                 it ({@link LineWords}); the name of its row where it is the only way there. Of the past it is a sentence
 * @param undo     it takes an earlier write back
 * @param lock     why this one cannot be taken; null when it can
 * @param controls the words that can turn, the one that matters most first; the others stand on their usual value
 */
public record LineWay(String id, @Nullable LinePlace place, Component says, boolean undo, @Nullable Component lock,
        List<LineControl> controls) {
    public LineWay {
        Objects.requireNonNull(id);
        Objects.requireNonNull(says);
        controls = List.copyOf(controls);
    }

    /** An operation with a row of its own, which has its name. */
    public static LineWay of(LinePlace place, LineControl... controls) {
        return new LineWay(place.id(), place, place.name(), false, null, List.of(controls));
    }

    /** One of several ways that share a row, or one that belongs to its line alone. */
    public static LineWay with(String id, @Nullable LinePlace place, Component says, LineControl... controls) {
        return new LineWay(id, place, says, false, null, List.of(controls));
    }

    /** The way back of what its line tells. */
    public static LineWay back(String id, Component says, @Nullable Component lock) {
        return new LineWay(id, null, says, true, lock, List.of());
    }

    public LineWay locked(@Nullable Component why) {
        return new LineWay(id, place, says, undo, why, controls);
    }

    /** The control with this id, or null when the way has none (any more). */
    @Nullable
    public LineControl control(String control) {
        for (LineControl each : controls) {
            if (each.id().equals(control)) {
                return each;
            }
        }
        return null;
    }
}
