package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Creatures that turned into others during the last six seconds. One body has ended and another has begun, but it is one
 * creature: it goes back as what it was or stays as what it is, and is never there twice or gone. Server thread.
 */
final class MandomTurns {
    /** @param tick the one the turn belongs to, see {@link MandomLevelHistory#stamp} */
    private record Turn(long tick, UUID from, UUID into) {}

    /** Oldest first. */
    private final List<Turn> turns = new ArrayList<>();
    /** New bodies that have come to an end since. */
    private final Set<UUID> ended = new HashSet<>();

    void turned(UUID from, UUID into, long tick) {
        turns.add(new Turn(tick, from, into));
        ended.remove(into);
    }

    void ended(UUID body) {
        if (turns.stream().anyMatch(turn -> turn.into().equals(body))) {
            ended.add(body);
        }
    }

    /** Whether this body has turned, and what became of it is still somewhere. */
    boolean goesOnAsAnother(UUID body) {
        UUID now = last(body);
        return !now.equals(body) && !ended.contains(now);
    }

    /** What became of this body in the end; itself if it has not turned. */
    UUID last(UUID body) {
        UUID now = body;
        for (Turn turn : turns) {
            if (turn.from().equals(now)) {
                now = turn.into();
            }
        }
        return now;
    }

    /** The body that this one was at the end of a tick; itself if it has not turned since. */
    UUID at(UUID body, long tick) {
        UUID then = body;
        for (Turn turn : turns.reversed()) {
            if (turn.tick() > tick && turn.into().equals(then)) {
                then = turn.from();
            }
        }
        return then;
    }

    /** @param oldest the first tick that a rewind can still ask for */
    void prune(long oldest) {
        if (turns.removeIf(turn -> turn.tick() < oldest)) {
            ended.removeIf(body -> turns.stream().noneMatch(turn -> turn.into().equals(body)));
        }
    }

    void clear() {
        turns.clear();
        ended.clear();
    }
}
