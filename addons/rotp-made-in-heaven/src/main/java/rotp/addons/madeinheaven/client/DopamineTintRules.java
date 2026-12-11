package rotp.addons.madeinheaven.client;

/**
 * The colour of the dopamine tint (DESIGN E.1, DECISIONS round 3): a warm multiply on a reborn player's whole model
 * that breathes slowly between peach and pink. A multiply only warms and darkens; alpha is kept. Pure, for the
 * contract.
 */
public final class DopamineTintRules {
    public static final float PEACH_RED = 1.00F;
    public static final float PEACH_GREEN = 0.86F;
    public static final float PEACH_BLUE = 0.72F;
    public static final float PINK_RED = 1.00F;
    public static final float PINK_GREEN = 0.80F;
    public static final float PINK_BLUE = 0.84F;
    /** One breath, peach to pink and back: 8 s. */
    public static final float BREATH_TICKS = 160.0F;

    private DopamineTintRules() {}

    /** How far towards pink the breath is, 0 (peach) to 1 (pink). */
    public static float pinkShare(float ageTicks) {
        double phase = ageTicks % BREATH_TICKS / BREATH_TICKS;
        return (float) (0.5D - 0.5D * Math.cos(2.0D * Math.PI * phase));
    }

    /** The multiply's red, green and blue at this age. */
    public static float[] factors(float ageTicks) {
        float pink = pinkShare(ageTicks);
        return new float[] {
                PEACH_RED + (PINK_RED - PEACH_RED) * pink,
                PEACH_GREEN + (PINK_GREEN - PEACH_GREEN) * pink,
                PEACH_BLUE + (PINK_BLUE - PEACH_BLUE) * pink};
    }

    public static int transform(int argb, float ageTicks) {
        float[] factors = factors(ageTicks);
        int red = scale(argb >> 16 & 0xFF, factors[0]);
        int green = scale(argb >> 8 & 0xFF, factors[1]);
        int blue = scale(argb & 0xFF, factors[2]);
        return argb & 0xFF000000 | red << 16 | green << 8 | blue;
    }

    private static int scale(int channel, float factor) {
        return Math.min(channel, Math.max(0, Math.round(channel * factor)));
    }
}
