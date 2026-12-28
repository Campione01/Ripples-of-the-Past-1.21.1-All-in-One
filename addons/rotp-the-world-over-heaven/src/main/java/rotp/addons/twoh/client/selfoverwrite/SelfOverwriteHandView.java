package rotp.addons.twoh.client.selfoverwrite;

import static rotp.addons.twoh.selfoverwrite.SelfOverwriteMoment.smooth;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricColours;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;

/**
 * The user's own arm as they see it: up from below, laid on the chest, opened at the write, away; and the light on its
 * palm. View space in blocks: x right, y up, z towards the viewer. Minecraft draws the hands with a field of view of
 * {@link #HAND_FOV_DEGREES} whatever the player chose. In the arm's own space the shoulder is the origin, y runs to the
 * hand's end and the right arm's palm looks along +x, the left one's along -x. Pure functions of time.
 */
final class SelfOverwriteHandView {
    static final float HAND_FOV_DEGREES = 70.0F;
    /** From the shoulder to the hand's end, in the arm's pixels (16 to a block). */
    static final float HAND_END_PX = 10.0F;
    /** The light lies on the palm just over the skin's outer layer, round this place between shoulder and hand's end. */
    static final float PALM_FACE_PX = 1.27F;
    static final float PALM_MIDDLE_PX = 7.8F;
    /** Its cells are half a skin pixel wide. */
    static final float CELL_PX = 0.5F;

    /** The Stand's own light, as its aura has it, from its black to its brightest: nothing of it is gold or white. */
    static final int INK = RefAura.INK;
    static final int MID = RefAura.MID;
    static final int LITE = RefAura.LITE;
    /** The lit cells from the rim to a flare's middle: the light of the aura's tongues, as it shows when it is so strong. */
    private static final int RIM_CELL = asLight(LITE, 0.35F);
    private static final int CELL = asLight(LITE, 0.8F);
    private static final int BRIGHT_CELL = asLight(LITE, 1.4F);
    private static final int FLARE_CELL = asLight(LITE, 2.0F);

    private static final float PALM_AHEAD_BLOCKS = 0.17F;
    private static final float BREATH_BLOCKS = 0.004F;
    /** How much brighter a flare makes the cells. */
    private static final float FLARE_GAIN = 0.3F;

    /** The right arm at one key: where the hand ends, which way it points, where the palm looks. */
    private record View(float hx, float hy, float hz, float ax, float ay, float az, float px, float py, float pz) {
        View toward(View to, float k) {
            return new View(hx + (to.hx - hx) * k, hy + (to.hy - hy) * k, hz + (to.hz - hz) * k, ax + (to.ax - ax) * k,
                    ay + (to.ay - ay) * k, az + (to.az - az) * k, px + (to.px - px) * k, py + (to.py - py) * k,
                    pz + (to.pz - pz) * k);
        }
    }

    private static final View HIDDEN = new View(0.70F, -1.45F, -1.05F, -0.45F, 0.86F, -0.22F, 0.60F, -0.10F, 0.75F);
    private static final View FRONT = new View(0.04F, -0.31F, -1.12F, -0.68F, 0.65F, -0.34F, 0.42F, 0.02F, 0.90F);
    private static final View LAID = new View(-0.02F, -0.30F, -0.98F, -0.70F, 0.63F, -0.34F, 0.20F, -0.14F, 0.97F);
    private static final View PRESSED = new View(-0.03F, -0.305F, -0.95F, -0.71F, 0.62F, -0.33F, 0.16F, -0.20F, 0.96F);
    private static final View OPEN = new View(0.52F, -0.36F, -1.08F, -0.30F, 0.84F, -0.46F, 0.40F, 0.42F, 0.82F);
    private static final View AWAY = new View(1.05F, -1.35F, -1.00F, -0.15F, 0.92F, -0.25F, 0.70F, 0.10F, 0.70F);

    private SelfOverwriteHandView() {}

    private static View view(SelfOverwriteAct act, float ticks) {
        float write = act.chargeTicks();
        float laid = act.laidTick();
        float[] times = {0.0F, laid - 3.0F, laid + 1.0F, write - act.swellTicks(), write - 1.0F, write + 1.0F, write + 3.5F,
                act.lengthTicks()};
        View[] views = {HIDDEN, FRONT, LAID, LAID, PRESSED, PRESSED, OPEN, AWAY};
        if (ticks <= 0.0F) {
            return HIDDEN;
        }
        for (int i = 1; i < times.length; i++) {
            if (ticks <= times[i]) {
                float x = (ticks - times[i - 1]) / (times[i] - times[i - 1]);
                return views[i - 1].toward(views[i], i == 1 ? 1.0F - (float) Math.pow(1.0F - x, 1.6) : smooth(x));
            }
        }
        return AWAY;
    }

    /**
     * From the arm's space (in blocks) to the view.
     *
     * @param fade 1 while the act runs, down to 0 as an act that was broken off lets the arm sink again
     */
    static Matrix4f arm(SelfOverwriteAct act, boolean rightHand, float ticks, float fade) {
        View v = view(act, ticks).toward(HIDDEN, 1.0F - fade);
        Vector3f y = new Vector3f(v.ax, v.ay, v.az).normalize();
        Vector3f x = new Vector3f(v.px, v.py, v.pz);
        x.sub(new Vector3f(y).mul(x.dot(y))).normalize();
        Vector3f z = new Vector3f(x).cross(y);
        float reach = HAND_END_PX / 16.0F;
        float ox = v.hx - y.x * reach;
        float oy = v.hy + (float) Math.sin(ticks * 0.22F) * BREATH_BLOCKS - y.y * reach;
        float oz = v.hz - y.z * reach;
        // the left arm is the right one's picture in a mirror
        float s = rightHand ? 1.0F : -1.0F;
        return new Matrix4f(x.x, s * x.y, s * x.z, 0.0F, s * y.x, y.y, y.z, 0.0F, s * z.x, z.y, z.z, 0.0F, s * ox, oy, oz, 1.0F);
    }

    /** Where the light floats before the palm, in the view. */
    static Vector3f palm(Matrix4f arm, boolean rightHand) {
        return arm.transformPosition(new Vector3f(rightHand ? PALM_AHEAD_BLOCKS : -PALM_AHEAD_BLOCKS, PALM_MIDDLE_PX / 16.0F, 0.0F));
    }

    /** A lit cell of the palm: its middle in the arm's pixels, and how bright: 0 to 1, over 1 only in a flare. */
    interface Cells {
        void cell(float yPx, float zPx, float value);
    }

    /**
     * The light lying on the palm: brighter and wider with {@code light}, its rim broken and slowly moving. In a
     * {@code flare} its middle turns to the aura's brightest violet.
     */
    static void cells(float light, float flare, float ticks, Cells out) {
        float strength = Math.max(light, flare);
        if (strength <= 0.0F) {
            return;
        }
        double radius = (1.1 + 2.9 * strength) * (1.0 + 0.05 * Math.sin(ticks * 0.9));
        for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 12; j++) {
                float z = -2.0F + (i + 0.5F) * CELL_PX;
                float y = 4.0F + (j + 0.5F) * CELL_PX;
                CanonRandom random = new CanonRandom(i * 7919L + j * 104729L + 11L);
                float n = random.f();
                double wave = 0.10 * Math.sin(ticks * (0.35 + 0.3 * random.f()) + 6.28 * n);
                double value = 1.0 - Math.hypot(z, y - PALM_MIDDLE_PX) / radius + 0.16 * (n - 0.5)
                        + wave * (1.0 - strength * 0.5);
                value *= 0.45 + 0.55 * strength;
                if (value > 0.05) {
                    out.cell(y, z, (float) Math.min(value * 1.25, 1.0) * (1.0F + FLARE_GAIN * flare));
                }
            }
        }
    }

    static int cellColour(float value) {
        return value < 0.42F ? RIM_CELL : value < 0.72F ? CELL : value <= 1.0F ? BRIGHT_CELL : FLARE_CELL;
    }

    /**
     * What a light of this hue and strength is seen as where nothing lies behind it: it burns out as the realistic effects'
     * light does, from violet towards lavender, which the flat colour never is.
     */
    private static int asLight(int rgb, float strength) {
        int shown = 0;
        for (float channel : ElectricColours.hexUnit(rgb)) {
            double display = Math.pow(1.0 - Math.exp(-strength * channel), 1.0 / 2.2);
            shown = shown << 8 | (int) Math.round(255.0 * display);
        }
        return shown;
    }

    static float cellAlpha(float value) {
        return value > 1.0F ? 0.92F : 0.10F + 0.68F * value;
    }
}
