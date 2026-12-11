package rotp.addons.twoh.client.canonfx.fog.screen;

/**
 * How much of the screen dark fog shows (ADDENDUM-54 section 3), stepped once a client tick: the fog closes in over
 * 10 ticks (0.5 s) while the player is in the dark fog and opens over 10 after; level I to II blends over 10 ticks while
 * inside (straight to the level on a fresh entry); after leaving, while the erosion lasts, the wisps fade with what is
 * left of it, from what was left at the moment of leaving. Read with the partial tick between the last two ticks.
 */
public final class DarkFogWeights {
    public static final int TICKS = 10;

    private int fog;
    private int level;
    private float leftAt;
    private float eroded;
    private boolean wasIn;
    private float prevFog;
    private float prevLevel;
    private float prevWisp;

    /** One tick: in the fog now, its level (0 = I, 1 = II; read only while inside), the erosion's remaining ticks. */
    public void tick(boolean inFog, int levelIndex, float erodedTicks) {
        prevFog = fog();
        prevLevel = level();
        prevWisp = wisp();
        fog = inFog ? Math.min(TICKS, fog + 1) : Math.max(0, fog - 1);
        if (inFog) {
            int target = levelIndex > 0 ? TICKS : 0;
            if (fog == 1) {
                level = target;
            } else {
                level += Math.max(-1, Math.min(1, target - level));
            }
        }
        if (wasIn && !inFog) {
            leftAt = erodedTicks;
        }
        if (!inFog && erodedTicks > leftAt) {
            leftAt = erodedTicks;
        }
        eroded = erodedTicks;
        wasIn = inFog;
    }

    public float fog() {
        return smooth(fog / (float) TICKS);
    }

    public float level() {
        return smooth(level / (float) TICKS);
    }

    public float wisp() {
        if (leftAt <= 0.0F || eroded <= 0.0F) {
            return 0.0F;
        }
        return (1.0F - fog()) * Math.min(1.0F, eroded / leftAt);
    }

    public float fog(float partial) {
        return prevFog + (fog() - prevFog) * partial;
    }

    public float level(float partial) {
        return prevLevel + (level() - prevLevel) * partial;
    }

    public float wisp(float partial) {
        return prevWisp + (wisp() - prevWisp) * partial;
    }

    /** Nothing shows now or between the last two ticks. */
    public boolean idle() {
        return fog == 0 && prevFog == 0.0F && wisp() == 0.0F && prevWisp == 0.0F;
    }

    public void reset() {
        fog = level = 0;
        leftAt = eroded = 0.0F;
        wasIn = false;
        prevFog = prevLevel = prevWisp = 0.0F;
    }

    static float smooth(float k) {
        float x = k < 0.0F ? 0.0F : Math.min(k, 1.0F);
        return x * x * (3.0F - 2.0F * x);
    }
}
