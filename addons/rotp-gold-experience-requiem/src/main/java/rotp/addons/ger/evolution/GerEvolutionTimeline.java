package rotp.addons.ger.evolution;

/**
 * The evolution's beats, in ticks from the right-click that starts it. The server runs its sequence on them and
 * every client draws the presentation from them, so they are the one place these numbers live.
 */
public final class GerEvolutionTimeline {
    public static final int TOTAL = 300;
    public static final int REPEAT_TOTAL = 40;
    public static final int MOVE_TO_FRONT = 2;
    public static final int WINDUP = 12;
    public static final int STAB = 24;
    public static final int IMPACT = 28;
    public static final int ABSORB = 36;
    public static final int VOICE_2 = 46;
    public static final int CRACKS = 52;
    public static final int SHATTER = 120;
    public static final int FLASH = 126;
    public static final int EFFECTS = 138;
    /** The user goes up with Requiem, until TOTAL lets go of them; not in a repeat. */
    public static final int RISE = 215;
    public static final int RISE_TOP = 240;
    /** After TOTAL: Requiem stays as they were in the air, then goes over to her usual place. */
    public static final int REQUIEM_STAYS_TICKS = 6;
    public static final int REQUIEM_GOES_OVER_TICKS = 24;
    public static final int END_SOUND = 280;
    /** Blocks in front of the user, past the core's 3-block first-person obstruction cone. */
    public static final double STAND_FRONT_DISTANCE = 3.2D;

    public enum Stage { NONE, TAKE, WINDUP, STAB, GLOW, CRACKS, SHATTER, FLASH, EFFECTS }

    public enum Outcome {
        NONE(0), COMPLETED(1), RETURNED(2), SPENT(3), REWOUND(4);

        private final int id;

        Outcome(int id) {
            this.id = id;
        }

        public int id() {
            return id;
        }

        public static Outcome byId(int id) {
            for (Outcome outcome : values()) {
                if (outcome.id == id) {
                    return outcome;
                }
            }
            return NONE;
        }
    }

    /** Sample the original animation so clients can use the same stab, cracks and burst. */
    public static int repeatFrame(int tick) {
        if (tick <= 12) {
            return tick;
        }
        if (tick <= 20) {
            return WINDUP + (tick - 12) * 2;
        }
        return switch (tick) {
            case 21 -> ABSORB;
            case 22 -> VOICE_2;
            case 23, 24, 25, 26, 27, 28, 29 -> CRACKS + (tick - 23) * 10;
            case 30 -> SHATTER;
            case 31 -> FLASH;
            case 39 -> END_SOUND;
            case REPEAT_TOTAL -> TOTAL;
            default -> EFFECTS + tick - 32;
        };
    }

    public static Stage stageAt(int elapsed) {
        if (elapsed < 0 || elapsed >= TOTAL) {
            return Stage.NONE;
        }
        if (elapsed < WINDUP) {
            return Stage.TAKE;
        }
        if (elapsed < STAB) {
            return Stage.WINDUP;
        }
        if (elapsed < IMPACT) {
            return Stage.STAB;
        }
        if (elapsed < CRACKS) {
            return Stage.GLOW;
        }
        if (elapsed < SHATTER) {
            return Stage.CRACKS;
        }
        if (elapsed < FLASH) {
            return Stage.SHATTER;
        }
        if (elapsed < EFFECTS) {
            return Stage.FLASH;
        }
        return Stage.EFFECTS;
    }

    public static boolean committed(int elapsed) {
        return elapsed >= IMPACT;
    }

    private GerEvolutionTimeline() {}
}
