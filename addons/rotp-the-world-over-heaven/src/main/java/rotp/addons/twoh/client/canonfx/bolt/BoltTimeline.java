package rotp.addons.twoh.client.canonfx.bolt;

/**
 * A bolt's look by its age in ticks (CANON-FX.md 3.1), pure: 0-1 full; 2 dark; 3-4 the channel again with new branches;
 * from 5 the core is gone and the glow fades over 5 ticks. The ground ring widens from 0.5 to 2 blocks over 6 ticks as it
 * fades, the ground light fades over 10, the sparks live 10.
 */
public final class BoltTimeline {
    public static final int LIFE = 18;
    public static final int SPARKS = 8;

    /** coreOn, the glow's share of its alpha, which branches (0 or the restrike's 1). */
    public record State(boolean coreOn, float glow, int restrike) {}

    private BoltTimeline() {}

    public static State state(float age) {
        if (age < 2.0F) {
            return new State(true, 1.0F, 0);
        }
        if (age < 3.0F) {
            return new State(false, 0.0F, 0);
        }
        if (age < 5.0F) {
            return new State(true, 1.0F, 1);
        }
        return new State(false, Math.max(0.0F, 1.0F - (age - 5.0F) / 5.0F), 1);
    }

    public static float ringRadius(float age) {
        return 0.5F + 1.5F * Math.min(Math.max(age, 0.0F) / 6.0F, 1.0F);
    }

    public static float ringAlpha(float age) {
        return Math.max(0.0F, 1.0F - age / 6.0F);
    }

    public static float groundAlpha(float age) {
        return Math.max(0.0F, 1.0F - age / 10.0F);
    }

    public static boolean visible(float age) {
        return age >= 0.0F && age < LIFE;
    }
}
