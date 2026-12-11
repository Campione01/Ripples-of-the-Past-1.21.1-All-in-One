package rotp.addons.twoh.client.canonfx.bolt.real;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The realistic bolt by its age in ticks (CANON-FX.md 12.4.1), pure, on the classic timeline: 0-1 lit; 2 out with the
 * channel still glowing a little; 3-4 the same channel again with new branches; from 5 the core is gone and the glow
 * fades over 5 ticks. On the ground: a scorch that holds and fades out by 3 s, embers in it for 12 ticks, 16
 * incandescent sparks for 10, a puff of dust for 30. The styles: yellow and red (their set colours, the share of the set
 * colour in the white-hot core, widths, glow, the medium, the light thrown around).
 */
public final class RealBoltTimeline {
    public static final float CHANNEL_TICKS = 10.0F;
    public static final float SCORCH_HOLD = 40.0F;
    public static final float SCORCH_LIFE = 60.0F;
    /** The scorch and its embers: on surfaces within 1.6 blocks and 0.3 of the strike's height. */
    public static final float MARK_BOUND = 1.6F;
    public static final float MARK_TOLERANCE = 0.3F;
    public static final float MARK_NOISE_SCALE = 1.6F;
    public static final float MARK_RAGGED = 0.5F;
    public static final float SCORCH_EDGE0 = 0.45F;
    public static final float SCORCH_EDGE1 = 1.05F;
    public static final float SCORCH_DARK = 0.55F;
    public static final float EMBER_THRESHOLD = 0.58F;
    public static final float EMBER_INNER = 0.7F;
    public static final float EMBER_I = 1.4F;
    public static final float EMBER_KELVIN = 1500.0F;
    public static final float EMBER_TICKS = 12.0F;
    public static final float SPARK_TICKS = 10.0F;
    public static final int SPARKS = 16;
    public static final int DUST_PUFFS = 5;
    public static final float DUST_FROM = 1.0F;
    public static final float DUST_TICKS = 30.0F;
    public static final float CORE_I = 14.0F;
    public static final float FLASH_RADIUS = 0.55F;
    public static final float FLASH_I = 7.0F;
    public static final float LIGHT_HEIGHT = 1.2F;
    public static final float LIGHT_R0 = 2.5F;
    public static final float LIGHT_RMAX = 14.0F;
    public static final float[] DUST_ALBEDO = {0.42F, 0.40F, 0.38F};
    /** Each puff of a strike's dust is turned this much more than the last (the baked puffs repeat every 16 seeds). */
    public static final float DUST_TURN = 0.7F;
    public static final float DUST_SOFT = 0.25F;

    /** One colour of bolt. */
    public record Style(int set, float coreMix, float coreW, float glowW, float glowI, float tintA, float light) {
        /** The white-hot core: white with {@code coreMix} of the set colour (largest channel 1). */
        public float[] core() {
            return ElectricColours.mix(new float[] {1.0F, 1.0F, 1.0F}, ElectricColours.hexUnit(set), coreMix);
        }

        public float[] glow() {
            return ElectricColours.hexUnit(set);
        }

        /** The medium's colour: the set colour (linear) x 0.55. */
        public float[] tint() {
            float[] c = ElectricColours.hexLinear(set);
            return new float[] {c[0] * 0.55F, c[1] * 0.55F, c[2] * 0.55F};
        }

        /** The light thrown on the surroundings: 35 % white, 65 % the set colour. */
        public float[] lightColour() {
            return ElectricColours.mix(new float[] {1.0F, 1.0F, 1.0F}, ElectricColours.hexUnit(set), 0.65F);
        }
    }

    public static final Style YELLOW = new Style(0xFFD54A, 0.30F, 0.045F, 0.16F, 1.3F, 0.12F, 3.0F);
    public static final Style RED = new Style(0xDC143C, 0.42F, 0.06F, 0.21F, 1.6F, 0.38F, 3.4F);

    /** core, glow and light levels at this age. */
    public record Levels(float core, float glow, float light) {}

    /** A spark's streak: from, to (relative to the ground point), its temperature and how much of its life is left. */
    public record Spark(double[] from, double[] to, float kelvin, float left) {}

    /** A puff of dust: centre (relative to the ground point), radius, opacity, its puff's seed offset and turn. */
    public record Puff(double[] centre, float radius, float alpha, int seedOffset, float rot) {}

    private RealBoltTimeline() {}

    public static Levels levels(float age) {
        if (age < 1.0F) {
            return new Levels(1.0F, 1.0F, 1.0F);
        }
        if (age < 2.0F) {
            return new Levels(0.85F, 0.9F, 0.8F);
        }
        if (age < 3.0F) {
            return new Levels(0.0F, 0.28F, 0.12F);
        }
        if (age < 4.0F) {
            return new Levels(1.0F, 1.0F, 1.0F);
        }
        if (age < 5.0F) {
            return new Levels(0.8F, 0.85F, 0.7F);
        }
        float g = Math.max(0.0F, 1.0F - (age - 5.0F) / 5.0F) * 0.45F;
        return new Levels(0.0F, g, g * 0.4F);
    }

    /** 0 before the restrike, 1 from it: which branches grow. */
    public static int restrike(float age) {
        return age < 3.0F ? 0 : 1;
    }

    /** The scorch's strength: grows over 1.5 ticks from 0.5, holds to 40, gone at 60 (3 s). */
    public static float scorch(float age) {
        if (age < 0.5F || age >= SCORCH_LIFE) {
            return 0.0F;
        }
        float grow = Math.min(1.0F, (age - 0.5F) / 1.5F);
        float fade = 1.0F - Math.max(0.0F, (age - SCORCH_HOLD) / (SCORCH_LIFE - SCORCH_HOLD));
        return grow * fade;
    }

    /** The scorch pass runs while there is a scorch or embers. */
    public static boolean groundPass(float age) {
        return scorch(age) > 0.0F || (age >= 0.5F && age < EMBER_TICKS);
    }

    /** The scorch noise's offset from the seed: only its low 10 bits count (x 0.37, the stills' rule for small seeds). */
    public static float seedPhase(long seed) {
        return (float) ((seed & 1023L) * 0.37);
    }

    /** The sparks above the ground at this age (three draws per spark; the dust's angles come after all 48). */
    public static List<Spark> sparks(long seed, float age) {
        CanonRandom rng = new CanonRandom(seed + 99);
        List<Spark> out = new ArrayList<>(SPARKS);
        boolean flying = age > 0.0F && age < SPARK_TICKS;
        for (int i = 0; i < SPARKS; i++) {
            double a = 2 * Math.PI * (i + rng.f() * 0.6) / SPARKS;
            double sp = 0.12 + 0.14 * rng.f();
            double vy = 0.22 + 0.2 * rng.f();
            if (!flying) {
                continue;
            }
            double t1 = age;
            double t0 = Math.max(0.0, age - 1.2);
            if (0.05 + vy * t1 - 0.04 * t1 * t1 <= 0.0) {
                continue;
            }
            out.add(new Spark(sparkAt(a, sp, vy, t0), sparkAt(a, sp, vy, t1), 2800.0F - 150.0F * age, 1.0F - age / SPARK_TICKS));
        }
        return out;
    }

    /** The dust puffs at this age (none before 1 or after 31). */
    public static List<Puff> dust(long seed, float age) {
        List<Puff> out = new ArrayList<>(DUST_PUFFS);
        if (age < DUST_FROM || age >= DUST_FROM + DUST_TICKS) {
            return out;
        }
        CanonRandom rng = new CanonRandom(seed + 99);
        for (int i = 0; i < SPARKS * 3; i++) {
            rng.f();
        }
        float k = Math.min(1.0F, (age - DUST_FROM) / DUST_TICKS);
        for (int i = 0; i < DUST_PUFFS; i++) {
            double a = 2 * Math.PI * (i + rng.f()) / DUST_PUFFS;
            double r = 0.3 + 0.6 * k;
            out.add(new Puff(new double[] {Math.cos(a) * r, 0.25 + 1.4 * k + 0.2 * i / DUST_PUFFS, Math.sin(a) * r},
                    0.35F + 0.6F * k, 0.42F * (1.0F - k), i, DUST_TURN * i));
        }
        return out;
    }

    private static double[] sparkAt(double a, double sp, double vy, double t) {
        return new double[] {Math.cos(a) * sp * t, 0.05 + vy * t - 0.04 * t * t, Math.sin(a) * sp * t};
    }
}
