package rotp.addons.twoh.client.canonfx.wind;

import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The Heaven Armament's mini tornado, classic (CANON-FX.md 13.2, ADDENDUM-50 section 4), pure: the whirlwind's column
 * made small, in three shades of white-grey and never the ground's colour (the owner, 2026-11-26: no gold, no yellow).
 * The same sequences as the smoke lane's prototype mini_tornado.py (classic_motes, classic_ring, classic_hold, eye_fade;
 * palette "grey"), which drew the stills the owner approved.
 */
public final class MiniTornadoShapes {
    public static final int MOTES = 60;
    public static final int ARCS = 2;
    public static final int ARC_POINTS = 24;
    public static final float HEIGHT = 3.5F;
    public static final float TURN_TICKS = 6.0F;
    public static final float RISE_PER_TICK = 0.35F;
    public static final float TWIST = 0.8F;
    public static final float SPIN_UP = 3.0F;
    public static final int HOLD_RING = 12;
    public static final int JETS = 4;
    public static final int JET_MOTES = 3;
    public static final int STREAKS = 4;
    public static final int STREAK_MOTES = 2;
    public static final float EYE_NEAR = 0.8F;
    public static final float EYE_FAR = 1.6F;
    /** A mote whose opacity the eye fade takes under this is not drawn. */
    public static final float EYE_CUT = 0.02F;
    /** Pale white and light grey are the whirlwind's (WhirlwindFx.WHITE, GREY); the deeper grey under them. */
    public static final int LIGHT = 0xE8F0F2;
    public static final int MID = 0xB9C3C8;
    public static final int DARK = 0x8E989E;
    /** RGB of the colour indices the methods hand out. */
    public static final int[] COLOURS = {LIGHT, MID, DARK};
    public static final int ARC_COLOUR = 0;
    public static final int JET_COLOUR = 0;
    public static final int STREAK_COLOUR = 1;
    /** The ground ring's two texels: inside the radius, outside it. */
    public static final int RING_INNER = MID;
    public static final int RING_OUTER = LIGHT;
    /** Opacities at the full fade: the column's motes, the arcs, the ground ring, a held body's ring, jets, streaks. */
    public static final float MOTE_ALPHA = 0.9F;
    public static final float ARC_ALPHA = 0.7F;
    public static final float RING_ALPHA = 0.55F;
    public static final float HOLD_RING_ALPHA = 0.85F;
    public static final float JET_ALPHA = 0.75F;
    public static final float STREAK_ALPHA = 0.6F;
    /** Edges in texels: an arc point and a held body's ring mote; a jet or streak mote. */
    public static final int ARC_SIZE = 2;
    public static final int HOLD_RING_SIZE = 2;
    public static final int JET_SIZE = 1;
    public static final int STREAK_SIZE = 1;
    /** A body counts as held under the lift of at least this (blocks above the ground). */
    public static final float MIN_LIFT = 0.05F;

    private MiniTornadoShapes() {}

    /** In over 3 ticks, out over the last 5 (the whirlwind's column); 0 outside. */
    public static float fade(float t, float live) {
        if (t < 0.0F || t > live) {
            return 0.0F;
        }
        return Math.min(1.0F, t / 3.0F) * Math.min(1.0F, (live - t) / 5.0F);
    }

    /** How high the column has risen: from the ground to its full height in {@link #SPIN_UP} ticks. */
    public static float reach(float t) {
        return HEIGHT * Math.min(1.0F, Math.max(0.0F, (t + 0.5F) / SPIN_UP));
    }

    /**
     * The column's motes at tick t: per mote x and z from the centre, height, size in texels, colour index into
     * {@link #COLOURS} (40 % pale white, 40 % light grey, 20 % deeper grey). Motes higher than {@link #reach} are not
     * drawn yet (the caller skips them); every mote draws its numbers either way, so the sequence does not depend on t.
     */
    public static float[] motes(long seed, float r, float t) {
        CanonRandom rng = new CanonRandom(seed);
        float[] out = new float[MOTES * 5];
        for (int i = 0; i < MOTES; i++) {
            int band = i % 3;
            float phase0 = rng.f() * (float) (2 * Math.PI);
            float h0 = rng.f() * HEIGHT;
            float h = (h0 + RISE_PER_TICK * t) % HEIGHT;
            float rad = r * (0.55F + 0.45F * h / HEIGHT) * (0.85F + 0.3F * rng.f());
            float ang = phase0 + band * 2.094F + (float) (2 * Math.PI) * t / TURN_TICKS + h * TWIST;
            float q = rng.f();
            int colour = q < 0.4F ? 0 : (q < 0.8F ? 1 : 2);
            int size = 2 + (int) (rng.f() * 2);
            out[i * 5] = (float) Math.cos(ang) * rad;
            out[i * 5 + 1] = (float) Math.sin(ang) * rad;
            out[i * 5 + 2] = h;
            out[i * 5 + 3] = size;
            out[i * 5 + 4] = colour;
        }
        return out;
    }

    /** Arc b's height. */
    public static float arcHeight(int b) {
        return 0.8F + b * 1.5F;
    }

    /** Point s of arc b at tick t: x, y, z from the centre on the ground. */
    public static float[] arcPoint(int b, int s, float r, float t) {
        float hb = arcHeight(b);
        float rad = r * (0.55F + 0.45F * hb / HEIGHT) * 1.05F;
        double a0 = b * 2.6 + 2 * Math.PI * t / TURN_TICKS;
        double ang = a0 + (s / (double) ARC_POINTS) * (2 * Math.PI / 3);
        return new float[] {(float) (Math.cos(ang) * rad), (float) (hb + 0.1 * Math.sin(ang * 2)), (float) (Math.sin(ang) * rad)};
    }

    /** Mote i of the ring under a held body's feet: x, y, z from the feet, colour index (0 pale white, 1 light grey). */
    public static float[] holdRing(int i, float halfWidth, float t) {
        double ang = 2 * Math.PI * i / HOLD_RING + 2 * Math.PI * t / 4.0;
        double rad = halfWidth + 0.2;
        return new float[] {(float) (Math.cos(ang) * rad), (float) (-0.03 + 0.04 * Math.sin(3 * ang)), (float) (Math.sin(ang) * rad),
                i % 2 == 1 ? 1 : 0};
    }

    /** Mote s of jet j rising from the ground to the feet: x, y, z from the feet, opacity factor. */
    public static float[] jet(int j, int s, float halfWidth, float lift, float t) {
        double ang = j * Math.PI / 2 + Math.PI / 4 + t * 0.3;
        double rad = halfWidth * 0.6;
        double u = (t * 0.25 + s / 3.0 + j * 0.17) % 1.0;
        return new float[] {(float) (Math.cos(ang) * rad), (float) (-lift + u * lift), (float) (Math.sin(ang) * rad),
                (float) (0.3 + 0.7 * u)};
    }

    /** Mote s of streak j rising along a held body's side: x, y, z from the feet, opacity factor. */
    public static float[] streak(int j, int s, float halfWidth, float t) {
        double ang = j * Math.PI / 2 + t * 0.5;
        double rad = halfWidth + 0.12;
        double u = (t * 0.12 + s * 0.5 + j * 0.25) % 1.0;
        return new float[] {(float) (Math.cos(ang) * rad), (float) (u * 1.8), (float) (Math.sin(ang) * rad), (float) (1.0 - u)};
    }

    /** A mote's opacity factor at {@code dist} blocks from the eye: 0 within 0.8, 1 from 1.6 (smoothstep). */
    public static float eyeFade(double dist) {
        double k = Math.min(1.0, Math.max(0.0, (dist - EYE_NEAR) / (EYE_FAR - EYE_NEAR)));
        return (float) (k * k * (3 - 2 * k));
    }
}
