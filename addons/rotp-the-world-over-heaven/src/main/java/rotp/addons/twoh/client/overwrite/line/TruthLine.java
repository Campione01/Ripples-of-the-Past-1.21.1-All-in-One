package rotp.addons.twoh.client.overwrite.line;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * One fact of the target and what it can become. Immutable: the source makes a new one when something about it changes.
 *
 * @param id     names the fact as long as the target is open ("life", "existence")
 * @param says   what is true now, a name with its number or a single word, and no sentence; empty where there is nothing to tell
 * @param usual  nobody is told of it who only looks at the target: it is so by nature, it is over, or it lies inside. It is
 *               here for what it can become, and never set for {@link #EXISTENCE}
 * @param before what was true before he rewrote it, as long as that is known; null when he did not, when nobody knows it any
 *               more, and for what was not there at all
 * @param ways   what it can become, the ways back ({@link LineWay#undo}) first; empty for a fact that is only told
 * @param chosen the way its draft stands on, {@code ""} while none is chosen
 * @param run    whether a press on it waits or is being written
 * @param answer what came of the last press, as long as it is worth showing; null otherwise
 */
public record TruthLine(String id, Component says, boolean usual, @Nullable Component before, List<LineWay> ways, String chosen,
        LineRun run, @Nullable LineAnswer answer) {

    /** The first line of every target: what it is. */
    public static final String EXISTENCE = "existence";

    public TruthLine {
        Objects.requireNonNull(id);
        Objects.requireNonNull(says);
        Objects.requireNonNull(chosen);
        Objects.requireNonNull(run);
        ways = List.copyOf(ways);
    }

    /** A fact and what it can become, and nothing else about it. */
    public static TruthLine of(String id, Component says, List<LineWay> ways) {
        return new TruthLine(id, says, false, null, ways, "", LineRun.IDLE, null);
    }

    public TruthLine withUsual(boolean byNature) {
        return new TruthLine(id, says, byNature, before, ways, chosen, run, answer);
    }

    public TruthLine withBefore(@Nullable Component words) {
        return new TruthLine(id, says, usual, words, ways, chosen, run, answer);
    }

    public TruthLine withChosen(String way) {
        return new TruthLine(id, says, usual, before, ways, way, run, answer);
    }

    public TruthLine withRun(LineRun now, @Nullable LineAnswer last) {
        return new TruthLine(id, says, usual, before, ways, chosen, now, last);
    }

    /** The way with this id, or null when the line has none (any more). */
    @Nullable
    public LineWay way(String way) {
        for (LineWay each : ways) {
            if (each.id().equals(way)) {
                return each;
            }
        }
        return null;
    }

    /** Whether there is something to tell of it to someone who only looks at the target. */
    public boolean isTold() {
        return !usual && !says.getString().isEmpty();
    }

    /** Whether something he wrote holds on this fact now. */
    public boolean rewritten() {
        return before != null || ways.stream().anyMatch(LineWay::undo);
    }
}
