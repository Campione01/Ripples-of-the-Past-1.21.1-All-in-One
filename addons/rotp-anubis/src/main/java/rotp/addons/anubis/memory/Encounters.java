package rotp.addons.anubis.memory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.api.Reaction.Answer;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.ledger.AttackSignature;

/** What comes at the blade of one holder at the moment; lives in the grip. All of it in ticks of the server. */
final class Encounters {
    /** Hits of one attack that follow each other faster than this are one coming of it, as those of a barrage are. */
    private static final int ONE_COMING_WITHIN_TICKS = 7;
    private static final int A_COMING_LASTS_AT_MOST_TICKS = 100;
    private static final int LONG_AGO = Integer.MIN_VALUE / 2;

    /** Two beings of a kind may strike in the same way at the same time, and each of them comes for itself. */
    private record Key(AttackSignature signature, UUID dealer) {}

    /** One coming of an attack. What the blade does about it follows from what it knew when it began. */
    static final class Coming {
        final boolean known;
        /** It has been learnt, and here it comes again for the first time. */
        final boolean isItsFirstReturn;
        private final int beganAtTick;
        private int lastHitAtTick;
        private int hits;

        @Nullable
        private Answer turnedAside;
        private int turnedAsideUntilTick = LONG_AGO;

        private boolean hasCarriedOn;
        @Nullable
        private Answer shown;
        private int shownAtTick = LONG_AGO;

        private Coming(int beganAtTick, int lessonsHad, int lessonsNeeded) {
            this.beganAtTick = beganAtTick;
            this.known = lessonsHad >= lessonsNeeded;
            this.isItsFirstReturn = lessonsHad == lessonsNeeded;
        }

        boolean isItsFirstHit() {
            return hits == 1;
        }

        /** The blade is still where it met the last hit of this coming, or the body where that one went by; null when it is not. */
        @Nullable
        Answer stillTurnedAside(int now) {
            return now <= turnedAsideUntilTick ? turnedAside : null;
        }

        void turnAside(Answer how, int untilTick) {
            turnedAside = how;
            turnedAsideUntilTick = untilTick;
        }

        /** True for the first time it is asked. */
        boolean carriesOnNow() {
            boolean first = !hasCarriedOn;
            hasCarriedOn = true;
            return first;
        }

        boolean isShownAgain(Answer answer, int now, int everyTicks) {
            if (answer == shown && now - shownAtTick < everyTicks) {
                return false;
            }
            shown = answer;
            shownAtTick = now;
            return true;
        }
    }

    private final Map<Key, Coming> comings = new HashMap<>();
    /** The blade can go to meet something by itself again. */
    private int readyAtTick = LONG_AGO;
    private int weakenedAtTick = LONG_AGO;
    private int weakenedOnEntityId;
    private boolean hasSpoken;

    static Encounters of(Grip grip) {
        return grip.state(Encounters.class, Encounters::new);
    }

    /**
     * The coming that this hit belongs to.
     *
     * @param counts false when it only touches a body that has been hurt a moment ago: a slime does so in every tick, and that is
     * not one long blow
     * @param lessonsHad how often the attack had come before this hit
     * @param lessonsNeeded from how many on the blade knows it
     */
    Coming hit(AttackSignature signature, LivingEntity dealer, int now, boolean counts, int lessonsHad, int lessonsNeeded) {
        comings.values().removeIf(coming -> now - coming.lastHitAtTick >= ONE_COMING_WITHIN_TICKS
                || now - coming.beganAtTick >= A_COMING_LASTS_AT_MOST_TICKS);
        Coming coming = comings.computeIfAbsent(new Key(signature, dealer.getUUID()),
                key -> new Coming(now, lessonsHad, lessonsNeeded));
        if (counts || coming.hits == 0) {
            coming.lastHitAtTick = now;
        }
        coming.hits++;
        return coming;
    }

    boolean isReady(int now) {
        return now >= readyAtTick;
    }

    void restUntil(int tick) {
        readyAtTick = Math.max(readyAtTick, tick);
    }

    void weakened(LivingEntity struck, int now) {
        weakenedAtTick = now;
        weakenedOnEntityId = struck.getId();
    }

    /** Only for the body it has struck: a Stand hands its push on to its user, and that one is weakened already. */
    boolean hasJustWeakened(LivingEntity struck, int now) {
        return weakenedAtTick == now && weakenedOnEntityId == struck.getId();
    }

    /** True for the first time it is asked since they drew the sword. */
    boolean speaksNow() {
        boolean first = !hasSpoken;
        hasSpoken = true;
        return first;
    }
}
