package rotp.addons.twoh.overwrite.past;

import java.util.Optional;

import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Requirement;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.Refusal.Code;

/** Why a part of the past stays as it is. Thrown before anything is paid for; the provider makes its answer of it. */
final class PastRefusal extends Exception {
    /** What only a past has against a change, and what that is to the host. They have no words: such a change is not offered. */
    enum Why {
        /** The wound is healed. */
        HEALED(Code.WRONG_TARGET),
        /** Nothing of it is left in the present. */
        OVER(Code.WRONG_TARGET),
        /** The health it once gained is lost again. */
        LOST_AGAIN(Code.WRONG_TARGET),
        /** Something stronger lies over it. */
        OUTDONE(Code.CONFLICT),
        /** Something before it was rewritten so that it never happened. */
        NO_LONGER_HOLDS(Code.CONFLICT),
        /** Whoever did it is dead or away. */
        GONE(Code.TARGET_LOST),
        /** Nobody knows any more what it looked like. */
        FORGOTTEN(Code.WRONG_TARGET),
        ALIVE(Code.ALREADY_EXISTS),
        LOYAL(Code.WRONG_TARGET),
        /** An overwrite makes it obey somebody, and decides while it stands. */
        SWORN(Code.CONFLICT),
        /** Somebody is just trading with it. */
        BUSY(Code.CONFLICT),
        NO_FOE(Code.WRONG_TARGET),
        NO_ROOM(Code.POSITION_UNSAFE),
        /** Nobody can stand any more where it was. */
        NO_FOOTING(Code.POSITION_UNSAFE),
        /** The blast broke more than is kept; the rewind of the whole place is for that. */
        TOO_LARGE(Code.LIMIT_REACHED),
        /** Somebody has changed that place since. */
        MOVED(Code.CONFLICT),
        CORPSE_PART(Code.SPECIAL),
        THEIRS(Code.NOT_OWNED);

        private final Code code;

        Why(Code code) {
            this.code = code;
        }
    }

    private final Refusal answer;

    PastRefusal(Why why) {
        this(why.code);
    }

    PastRefusal(Code code) {
        this(new Refusal(code));
    }

    /** The rule of the overwrite that does the same asks for more of the Saint's Corpse. */
    PastRefusal(Requirement missing) {
        this(new Refusal(switch (missing.rejection()) {
            case CORPSE_PART_REQUIRED -> Code.PART_REQUIRED;
            case CORPSE_SPINE_AND_THREE_REQUIRED -> Code.TIER_REQUIRED;
            case CORPSE_ALL_NINE_REQUIRED -> Code.COMPLETE_REQUIRED;
        }, Optional.of(PastWords.needs(missing))));
    }

    private PastRefusal(Refusal answer) {
        super(answer.toString(), null, false, false);
        this.answer = answer;
    }

    Refusal answer() {
        return answer;
    }
}
