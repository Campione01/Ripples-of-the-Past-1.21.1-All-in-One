package rotp.addons.littlefeet.scale;

import java.math.BigDecimal;

public final class LittleFeetScaleMath {
    public static final float MIN_SCALE = 0.15F;
    public static final float TARGET_SHRINK_STEP = 0.05F;
    public static final int TARGET_SHRINK_INTERVAL = 160;
    public static final float SELF_SLOW_STEP = 0.02F;
    private static final BigDecimal CUT_STEP = new BigDecimal(Float.toString(TARGET_SHRINK_STEP));
    private static final BigDecimal SELF_STEP = new BigDecimal(Float.toString(SELF_SLOW_STEP));

    private LittleFeetScaleMath() {}

    public static float clampScale(float scale) {
        return Math.max(MIN_SCALE, Math.min(1.0F, scale));
    }

    public static float nextTargetShrink(float currentScale) {
        // Match the core's decimal recovery steps so a cut never costs an extra step to undo.
        return clampScale(new BigDecimal(Float.toString(currentScale)).subtract(CUT_STEP).floatValue());
    }

    public static float nextSelfScale(
            float currentScale, boolean shrinking) {
        BigDecimal current = new BigDecimal(Float.toString(currentScale));
        return clampScale((shrinking ? current.subtract(SELF_STEP) : current.add(SELF_STEP)).floatValue());
    }

    /** @deprecated Legacy formula for callers of the old API. The core now owns knockback. */
    @Deprecated
    public static double knockbackMultiplier(double scale) {
        return Math.max(
                0.0D,
                (clampScale((float) scale) - MIN_SCALE)
                        / (1.0D - MIN_SCALE));
    }

    public static double scaledExtent(
            double unscaledExtent, float scale) {
        return unscaledExtent * clampScale(scale);
    }
}
