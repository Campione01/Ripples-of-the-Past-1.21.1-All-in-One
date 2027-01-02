package rotp.addons.ger.client;

import net.minecraft.util.Mth;

/**
 * How the yellow band over the horizon gets there as an ordinary Return to Zero begins (asked for by the owner, 2026-12-29):
 * as a front of light it runs out from its user's feet on all sides, fast at first and then slower and slower, and is the golden
 * fog's band when it arrives. How it looks is rtz_golden.fsh's. Plain numbers, with nothing of the client in them.
 */
public final class GerRtzGoldenBand {
    public static final float RUN_TICKS = 16.0F;
    public static final float FIRST_BLOCKS = 0.6F;
    /** There it is no light on the ground any more, but the haze at the horizon. */
    public static final float LAST_BLOCKS = 110.0F;
    private static final double SLOWS_DOWN = 1.6;
    private static final float RISE_TICKS = 2.0F;
    private static final float GOES_FROM = 0.72F;

    private GerRtzGoldenBand() {}

    /** How far from its user it stands, in blocks. */
    public static float radiusBlocks(float ageTicks) {
        double way = 1.0 - Math.pow(1.0 - run(ageTicks), SLOWS_DOWN);
        return (float) (FIRST_BLOCKS * Math.pow(LAST_BLOCKS / FIRST_BLOCKS, way));
    }

    /** How strong its light is, 0 to 1: gone when it has arrived. */
    public static float light(float ageTicks) {
        return smooth(ageTicks / RISE_TICKS) * (1.0F - smooth((run(ageTicks) - GOES_FROM) / (1.0F - GOES_FROM)));
    }

    /** How much of the golden fog stands already, 0 to 1. */
    public static float arrived(float ageTicks) {
        return smooth((run(ageTicks) - 0.35F) / 0.65F);
    }

    private static float run(float ageTicks) {
        return Mth.clamp(ageTicks / RUN_TICKS, 0.0F, 1.0F);
    }

    private static float smooth(float share) {
        float t = Mth.clamp(share, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
