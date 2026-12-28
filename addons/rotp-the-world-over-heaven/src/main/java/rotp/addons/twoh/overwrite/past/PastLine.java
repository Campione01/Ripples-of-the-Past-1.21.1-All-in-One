package rotp.addons.twoh.overwrite.past;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * One thing in a past, as somebody reads it.
 *
 * @param whose in whose past it stands, and whom a rewrite of it is written on: a blow that the reader took is told of the one
 *        who struck as well, but stands in the reader's own past
 * @param agoTicks how long it is over; {@link #UNKNOWN} for what the game shows without a time
 * @param now what the past says
 * @param was what it said before somebody wrote it anew
 * @param own the reader's own record on it, which they can take back
 */
public record PastLine(UUID whose, PastSubject subject, State state, long agoTicks, PastFact now, Optional<PastFact> was,
        Optional<UUID> own, List<PastChoice> choices) {
    public static final long UNKNOWN = -1;

    public enum State {
        HOLDS, REWRITTEN,
        /** Something before it never happened, so this did not either. It can only be read. */
        NO_LONGER_HOLDS
    }

    public PastLine {
        choices = List.copyOf(choices);
    }

    /** The same line with those of its choices that can be. */
    PastLine only(BiPredicate<PastLine, PastChoice> canBe) {
        return new PastLine(whose, subject, state, agoTicks, now, was, own, choices.stream().filter(choice -> canBe.test(this, choice)).toList());
    }
}
