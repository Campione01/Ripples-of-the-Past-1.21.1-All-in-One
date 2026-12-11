package rotp.addons.twoh.client.canonfx.wind.real;

import rotp.addons.twoh.client.canonfx.wind.WindShapes;

/**
 * The realistic wind pressure's numbers (CANON-FX.md 12.4.3), pure: the shock front at a moment of the classic 4-tick
 * wave (WindShapes.windFront: fast, then slow), its ring (0.25 to 0.75 block, the 1.5-block hit box), the ring profile's
 * width, the lens strength (1 - k)^1.2, and every argument of the shared ring (RealFxBatch.wave) that makes it
 * realm/tools/realfx_items.py draw_wind: the vapour (0.16 x strength), the cone behind the front (0.15 + 0.6 s / R wide,
 * rising over [front - 0.4 R, front - 0.05 R], halved over the last 0.05 block, 3 px x strength at 800 high, noise at
 * world x 2.2 drifting -0.9 a tick along z).
 */
public final class RealWindPressureMath {
    public static final float VAPOUR = 0.16F;
    public static final float CONE_PX = 3.0F;
    public static final float CONE_SPREAD0 = 0.15F;
    public static final float CONE_SPREAD = 0.6F;
    public static final float NOISE_SCALE = 2.2F;
    public static final float NOISE_DRIFT = -0.9F;

    private RealWindPressureMath() {}

    /** The front at t ticks after the punch (k = t / 4), or null once it is over. */
    public record Front(float k, float front, float rhoF, float wid, float strength) {}

    public static Front front(float reach, float t) {
        float k = t / WindShapes.WIND_TICKS;
        if (k < 0.0F || k > 1.0F) {
            return null;
        }
        return new Front(k, WindShapes.windFront(reach, t), 0.25F + 0.5F * k, 0.12F + 0.1F * k, (float) Math.pow(1.0F - k, 1.2));
    }

    /** The shared ring's arguments after the position and direction, in RealFxBatch.wave's order. */
    public record Wave(float len, float radius, float width, float strength, float vapour, float vapourOffset, float spread0,
                       float spreadPerBlock, float coneStrength, float rise0, float rise1, float fall0, float fall, float ox,
                       float oy, float oz, float noiseScale) {}

    /** The ring of a wave of this reach at t ticks after the punch, or null once it is over. */
    public static Wave wave(float reach, float t, long seed) {
        Front f = front(reach, t);
        if (f == null) {
            return null;
        }
        return new Wave(f.front(), f.rhoF(), f.wid(), f.strength(), VAPOUR, noiseSeed(seed), CONE_SPREAD0, CONE_SPREAD / reach,
                CONE_PX * f.strength(), f.front() - 0.4F * reach, f.front() - 0.05F * reach, f.front() - 0.05F, 0.5F, 0.0F, 0.0F,
                NOISE_DRIFT * t, NOISE_SCALE);
    }

    /** The vapour's noise offset for a wave's seed, kept small for the shader's float. */
    public static float noiseSeed(long seed) {
        return (float) Math.floorMod(seed, 64L);
    }
}
