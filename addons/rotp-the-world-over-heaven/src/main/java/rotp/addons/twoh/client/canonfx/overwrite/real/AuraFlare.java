package rotp.addons.twoh.client.canonfx.overwrite.real;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura.Tongue;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealRefAura;

/**
 * The flame on one body in one frame, the Stand's aura: {@link RefAura}'s own tongues of that body, standing as the
 * {@link FlameStance}s want them, and flaring up in a write. A write breaks out at the breast, stands over the aura by the
 * sixth tick, fuller and about a third higher, and tears off upwards. Where the aura is up already its tongues are these, and
 * fall back into what they were.
 *
 * <p>All places are the aura's: x right and y up on a plane that faces the camera, in blocks from the body's centre
 * ({@link RefAura#CENTRE} of its height); in one's own view halves of the picture's height from its middle. Packed for
 * ow_flame.fsh as {@link RealRefAura#pack} packs the aura's, but for the last number: 1 for what is the flare's, 0 for the
 * aura's own.
 *
 * <p>Pure: {@link #of} and {@link #inOwnView} read nothing but what they are given and may run on any thread, as long as
 * nobody changes the list of stances meanwhile. What they return is not changed any more.
 */
@OnlyIn(Dist.CLIENT)
public final class AuraFlare {
    /** How long a write lets it flare up. */
    public static final float TICKS = RealHealing.TICKS;
    /** ow_flame.fsh's MAX_TONGUES. */
    static final int MOST = 56;
    /**
     * Numbers a tongue has in {@link #packed}: x and y of its {@link RefAura#SPINE} points from root to tip, its width at the
     * root in {@link RefAura#PX}, how far it has grown out and how much light it has (both 0 to 1), a number of its own, the
     * radius round its middle point that holds all of it, and whose it is.
     */
    public static final int STRIDE = RealRefAura.VEC4_PER_TONGUE * 4;
    /** A tongue's own number, by its slot; those a write adds are counted from the second on, beyond the aura's last. */
    private static final double NUMBER_OF_A_SLOT = 0.71;
    private static final int FIRST_OF_A_WRITE = 50;
    private static final int MORE_AT_THE_BREAST = 10;
    private static final int OWN_VIEW_EACH_SIDE = 8;
    /** The longest of them, in halves of the picture's height; what one sees of it ends at a third of the picture. */
    private static final double OWN_VIEW_HIGH = 0.88;
    /** Ticks until a write's tongues stand, and from when on they tear off. */
    private static final double STANDS = 6.0;
    private static final double TEARS_OFF = 8.5;
    /** The breast, in heights of the body from its centre: there a write breaks out. */
    public static final double BREAST = 0.07;
    /** A write's light where nobody stands: a body wears the flame dimmed (ow_flame.fsh), there it would be a white blaze. */
    private static final double WITHOUT_A_BODY = 0.55;
    /** The aura's tongues are as wide on every body: on a smaller one than this, in blocks, the whole flame is made smaller. */
    private static final double WHOLE_FROM = 1.0;

    private final float[] packed = new float[MOST * STRIDE];
    private int count;

    /** The aura's seed and the clock its tongues and its mist run by, in ticks. */
    final long seed;
    final double clock;
    /** The aura's strength, 0 while it is not up; how much mist and light there is besides, 0 to 1. */
    final float base;
    float breath;
    /** The light at the breast: its height, its radius, its strength. */
    float breastY;
    float breastR = 1.0F;
    float breast;
    /** {@link FlameStance#pale}. */
    float pale;
    /** The body, in blocks, the mist's radii round it and how far behind its middle the flame's plane stands. */
    final float height;
    final float width;
    final float mistX;
    final float mistY;
    final float behind;

    /** The body the flame is worked out for, and what the flame is made smaller by to fit the real one. */
    private final double h;
    private final double w;
    private final double size;
    private final double scale;
    /** {@link WrittenBody#share} of the write. */
    private double share = 1.0;

    private AuraFlare(double height, double width, long seed, double clock, boolean armament, float base) {
        this.height = (float) height;
        this.width = (float) width;
        this.seed = seed;
        this.clock = clock;
        this.base = base;
        // an aura that is up keeps its own size: it is drawn by itself before and after
        size = base > 0.0F ? 1.0 : Math.min(height / WHOLE_FROM, 1.0);
        h = height / size;
        w = width / size;
        scale = h / 1.8;
        double out = armament ? RefAura.ARMAMENT_OUT : 0.0;
        mistX = (float) (size * (0.5 * w + RefAura.MIST_OUT_X + out));
        mistY = (float) (size * (0.5 * h + RefAura.MIST_OUT_Y + out));
        behind = (float) (size * RefAura.BEHIND);
    }

    /**
     * @param write what flares up, or null; {@code stances}: how the flame stands besides, or none
     * @param whole with the tongues a write adds to the aura's own
     * @param seed  the aura's of this body, its entity's id; negative where there is no body
     * @param now   the aura's clock, in ticks
     * @param base  the aura's strength as it is without all this, 0 while it is not up
     */
    public static AuraFlare of(@Nullable WrittenBody write, boolean whole, List<FlameStance> stances, double height, double width,
                               long seed, double now, boolean armament, float base) {
        AuraFlare flare = new AuraFlare(height, width, seed, clock(stances, now), armament, base);
        flare.pale = pale(stances);
        flare.share = write == null ? 1.0 : write.share();
        flare.ownTongues(stances, write, armament);
        if (write != null) {
            flare.breakOut(write, whole ? MORE_AT_THE_BREAST : 0, armament);
        }
        return flare;
    }

    private static float pale(List<FlameStance> stances) {
        float pale = 0.0F;
        for (FlameStance stance : stances) {
            pale = Math.max(pale, stance.pale());
        }
        return pale;
    }

    private static double clock(List<FlameStance> stances, double now) {
        for (FlameStance stance : stances) {
            if (!Double.isNaN(stance.clock())) {
                return stance.clock();
            }
        }
        return now;
    }

    /** {@link #count} tongues, the aura's own first, of {@link #STRIDE} numbers each; what lies behind them is empty. Not a copy. */
    public float[] packed() {
        return packed;
    }

    public int count() {
        return count;
    }

    /** Which slot of {@link RefAura#tongues} the n-th tongue is; -1 for one that a write adds. */
    public int slot(int n) {
        int k = (int) Math.round(packed[n * STRIDE + 17] / NUMBER_OF_A_SLOT);
        return k < FIRST_OF_A_WRITE ? k : -1;
    }

    /** What its tongues run by, in ticks: the aura's clock, or the body's own. */
    public double clock() {
        return clock;
    }

    /** What a small body's flame is made smaller by, 1 for all others. */
    public double size() {
        return size;
    }

    /** How high above the body's centre the light at the breast is, in blocks. */
    public float breastY() {
        return breastY;
    }

    /** Its radius, in blocks. */
    public float breastR() {
        return breastR;
    }

    /** Its strength, 0 without a write. */
    public float breast() {
        return breast;
    }

    /** How far behind the body's middle the flame's plane stands, in blocks. */
    public float behind() {
        return behind;
    }

    /** {@link FlameStance#pale}, of several the most. */
    public float pale() {
        return pale;
    }

    /**
     * The aura's own tongues of this body: as the aura or the stances let them stand, and out of the breast as far as the
     * write is stronger than those. So a write takes over what goes, and gives back to what stays, in one movement.
     */
    private void ownTongues(List<FlameStance> stances, @Nullable WrittenBody write, boolean armament) {
        double held = base;
        double longer = 1.0;
        double fuller = 1.0;
        for (FlameStance stance : stances) {
            held = Math.max(held, stance.strength());
            longer *= stance.longer();
            fuller *= stance.fuller();
            breath = Math.max(breath, stance.breath());
        }
        double age = write == null ? 0.0 : write.age();
        double shown = write == null ? 0.0 : shown(age);
        double stands = write == null ? 0.0 : stands(write);
        // the aura that is up never leaves its place
        double stays = base > 0.0F || held >= shown ? 1.0 : held / shown;
        for (Tongue tongue : RefAura.tongues(seed, clock, h, w, armament)) {
            double reaches = 1.0 + stands * (0.10 + 0.25 * Math.max(tongue.dy(), 0.0));
            double[] spine = moved(tongue.spine(), tongue, reaches * longer, 0.0, 0.0);
            if (stays < 1.0) {
                double[] out = outOfTheBreast(tongue, (0.35 + 0.65 * smooth(age / STANDS)) * reaches, age, tornOff(age));
                for (int i = 0; i < spine.length; i++) {
                    spine[i] = out[i] + stays * (spine[i] - out[i]);
                }
            }
            // what is there without the aura lies over the body in any case
            add(spine, tongue.w0() * (1.0 + 0.20 * stands) * (1.0 + stays * (fuller - 1.0)), tongue.g(),
                    tongue.life() * (base > 0.0F ? held : Math.max(held, shown)), tongue.k(), base <= 0.0F);
        }
    }

    // ---- a write

    /**
     * 0 to 1: how much light its tongues have. While they are still together at the breast each has less, or they would burn
     * it white.
     */
    private double shown(double age) {
        return much() * smooth(age / 1.8) * (0.40 + 0.60 * smooth(age / 5.0)) * (1.0 - tornOff(age));
    }

    private double much() {
        return share * (seed < 0L ? WITHOUT_A_BODY : 1.0);
    }

    /** 0 to 1 and back: how far a write's tongues stand over the aura's. */
    public static double stands(WrittenBody write) {
        return write.share() * smooth(write.age() / STANDS) * (1.0 - tornOff(write.age()));
    }

    /** Whether a write's tongues have begun to leave the body upwards. */
    public static boolean tearsOff(WrittenBody write) {
        return write.age() > TEARS_OFF;
    }

    private static double tornOff(double age) {
        return smooth((age - TEARS_OFF) / (RealHealing.TICKS - 1.0 - TEARS_OFF));
    }

    /** What a write adds: so many tongues more, mist, and the light at the breast. */
    private void breakOut(WrittenBody body, int more, boolean armament) {
        double age = body.age();
        double grow = smooth(age / STANDS);
        double leave = tornOff(age);
        double stands = stands(body);
        double shown = shown(age);
        int left = more;
        for (Tongue tongue : RefAura.tongues(seed + body.seed() * 31L + 7919L, clock, h, w, armament)) {
            if (left > 0 && tongue.dy() > 0.45) {
                left--;
                add(outOfTheBreast(tongue, (0.35 + 0.65 * grow) * (1.0 + 0.45 * stands), age, leave), tongue.w0(), tongue.g(),
                        0.65 * tongue.life() * shown, FIRST_OF_A_WRITE + tongue.k(), true);
            }
        }
        breath = Math.max(breath, (float) shown);
        breastY = (float) (size * BREAST * h);
        breastR = (float) (size * (0.26 + 0.20 * grow) * scale);
        breast = (float) (0.55 * much() * smooth(age / 1.2) * (1.0 - smooth((age - 3.0) / 10.0)));
    }

    /** It leaves the breast for where it roots, and tears off from there, each at its own pace. */
    private double[] outOfTheBreast(Tongue tongue, double longer, double age, double leave) {
        double still = 1.0 - smooth(age / 4.5);
        double pace = 0.55 + 0.9 * ((tongue.k() * RefAura.GOLDEN + 0.31) % 1.0);
        double up = 1.15 * scale * pace * Math.pow(leave, 1.4);
        return moved(tongue.spine(), tongue, longer, -tongue.rootX() * still, (BREAST * h - tongue.rootY()) * still + up);
    }

    private static double[] moved(double[] spine, Tongue tongue, double longer, double x, double y) {
        for (int i = 0; i < spine.length; i += 2) {
            spine[i] = tongue.rootX() + (spine[i] - tongue.rootX()) * longer + x;
            spine[i + 1] = tongue.rootY() + (spine[i + 1] - tongue.rootY()) * longer + y;
        }
        return spine;
    }

    // ---- in one's own view

    /**
     * In both lower corners, a write's up to a third of the picture.
     *
     * @param aspect the picture's width over its height
     */
    public static AuraFlare inOwnView(@Nullable WrittenBody write, List<FlameStance> stances, long seed, double now, double aspect) {
        AuraFlare flare = new AuraFlare(1.8, 0.6, seed, clock(stances, now), false, 0.0F);
        flare.pale = pale(stances);
        if (write != null) {
            double age = write.age();
            double leave = tornOff(age);
            flare.corners(write.seed(), aspect, 0.30 + 0.70 * smooth(age / STANDS) + 0.30 * leave, 1.0,
                    write.share() * smooth(age / 1.8) * (1.0 - leave), OWN_VIEW_EACH_SIDE);
        }
        double strength = 0.0;
        double longer = 1.0;
        double fuller = 1.0;
        for (FlameStance stance : stances) {
            strength = Math.max(strength, stance.strength());
            longer *= stance.longer();
            fuller *= stance.fuller();
        }
        if (strength > 0.0) {
            flare.corners(seed, aspect, 0.55 * longer, fuller, strength, OWN_VIEW_EACH_SIDE);
        }
        return flare;
    }

    /** {@code reaches}: 1 for tongues that end at a third of the picture. */
    private void corners(long own, double aspect, double reaches, double fuller, double life, int eachSide) {
        for (int i = 0; i < 2 * eachSide; i++) {
            CanonRandom random = new CanonRandom(own * 6151L + i * 104729L + 43L);
            double side = i % 2 == 0 ? 1.0 : -1.0;
            double pace = random.f();
            // the roots stay beyond the picture's edge: seen, they would be round ends that float; the highest are in the corner
            double out = random.f();
            double rootX = side * aspect * (0.68 + 0.36 * out);
            double rootY = -1.05 - 0.10 * random.f();
            double theta = side * 0.12 + 0.35 * (random.f() - 0.5);
            double flicker = 0.88 + 0.12 * Math.sin(0.9 * clock + 6.28 * random.f());
            double length = OWN_VIEW_HIGH * (0.62 + 0.38 * pace) * (0.60 + 0.40 * out) * reaches * flicker;
            int wide = 5 + (int) (3.0F * random.f());
            Tongue tongue = new Tongue(i, 0.0, clock, theta, length, wide, 0.05 + 0.06 * random.f(), 6.28 * random.f(), rootX, rootY,
                    Math.sin(theta), Math.cos(theta), Math.cos(theta), -Math.sin(theta), 1.0, 1.0);
            add(tongue.spine(), wide * fuller, 1.0, life * (0.7 + 0.3 * pace), 90 + i, true);
        }
    }

    // ----

    private void add(double[] spine, double wide, double g, double life, double noise, boolean flares) {
        if (count >= MOST || g <= 0.0 || life <= 0.004) {
            return;
        }
        int o = count++ * STRIDE;
        double far = 0.0;
        for (int i = 0; i < spine.length; i += 2) {
            packed[o + i] = (float) (size * spine[i]);
            packed[o + i + 1] = (float) (size * spine[i + 1]);
            far = Math.max(far, Math.hypot(spine[i] - spine[6], spine[i + 1] - spine[7]));
        }
        packed[o + 14] = (float) (size * wide);
        packed[o + 15] = (float) g;
        packed[o + 16] = (float) life;
        packed[o + 17] = (float) (noise * NUMBER_OF_A_SLOT);
        packed[o + 18] = (float) (size * (far + RealRefAura.REACH * 0.5 * wide * RefAura.PX) + 0.01);
        packed[o + 19] = flares ? 1.0F : 0.0F;
    }

    private static double smooth(double x) {
        double k = Math.min(Math.max(x, 0.0), 1.0);
        return k * k * (3.0 - 2.0 * k);
    }
}
