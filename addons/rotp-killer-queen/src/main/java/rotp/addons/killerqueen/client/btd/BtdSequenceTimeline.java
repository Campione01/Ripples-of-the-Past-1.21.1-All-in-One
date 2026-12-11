package rotp.addons.killerqueen.client.btd;

import java.util.ArrayList;
import java.util.List;

/**
 * The rewind as the one who remembers sees it (DESIGN-btd.md 4.5), as data: what is drawn at a time from the rewind
 * (T = 0, in ticks), for a kind and a cinematic setting, on a screen of a size in GUI units. Role A, the user's
 * activation: blast flash, smoke wipe, the nebula fall with the clock rolling back, white, the white tunnel, the
 * magenta vortex and lavender clouds, the clouds parting on the landing. Role B, a player host after a detonation: the
 * pink-red burst, the black tear, white, the blue tunnel and a lavender white-out. Role D, the target the blast killed:
 * Killer Queen's eyes in violet flame, a sepia-red flash, dark red to the cut. Plain Java, so that the module's
 * contract checks it without a client; {@link BtdSequenceLayer} draws it.
 */
final class BtdSequenceTimeline {
    /**
     * The depth of every step within the sequence's own GUI layer. NeoForge puts each GUI layer 200 above the one
     * before it and widens the GUI's far plane to 200 per layer, so the top layer of a long stack keeps only its own
     * 200: what is drawn 200 or more above it is clipped (DESIGN-btd.md 4.5).
     */
    static final float LAYER_Z = 0.0F;
    /** The clock's digits, just above their panel. */
    static final float TEXT_Z = LAYER_Z + 1.0F;

    static final float FULL_ACTIVATION_START = -40.0F;
    static final float FULL_ACTIVATION_END = 50.0F;
    static final float FULL_HOST_START = -30.0F;
    static final float FULL_HOST_END = 40.0F;
    static final float DEATH_START = -20.0F;
    static final float SHORT_TOTAL = 40.0F;
    static final float CUT_HALF = 5.0F;

    enum Op {
        FILL,
        IMAGE,
        CLOCK
    }

    /**
     * One thing drawn, at depth {@code z} within the layer. FILL: the rectangle (x, y, width, height) in {@code rgb}.
     * IMAGE: the part (u0..u1, v0..v1) of the texture {@code name} centred at (x, y), width x height, turned by
     * {@code degrees}. CLOCK: the digits {@code name} on their panel.
     */
    record Step(Op op, String name, float u0, float v0, float u1, float v1, float x, float y, float width,
            float height, float degrees, int rgb, float alpha, float z) {}

    private BtdSequenceTimeline() {}

    static List<Step> frame(BtdLook.SequenceKind kind, BtdClientConfig.Cinematic cinematic, float t,
            long fromDayTime, long toDayTime, float width, float height) {
        List<Step> steps = new ArrayList<>();
        if (cinematic == BtdClientConfig.Cinematic.OFF) {
            fill(steps, 0xFFFFFF, pulse(t, -CUT_HALF, CUT_HALF, 2.0F, 3.0F), width, height);
            return steps;
        }
        float k = stretch(kind, cinematic);
        switch (kind) {
            case ACTIVATION -> activation(steps, t * k, fromDayTime, toDayTime, width, height);
            case DETONATION_HOST -> detonationHost(steps, t * k, fromDayTime, toDayTime, width, height);
            case DEATH_PICTURE -> deathPicture(steps, t, width, height);
        }
        return steps;
    }

    /** The last tick (from T) the sequence draws anything. */
    static float endOf(BtdLook.SequenceKind kind, BtdClientConfig.Cinematic cinematic) {
        if (cinematic == BtdClientConfig.Cinematic.OFF) {
            return CUT_HALF;
        }
        return switch (kind) {
            case ACTIVATION -> FULL_ACTIVATION_END / stretch(kind, cinematic);
            case DETONATION_HOST -> FULL_HOST_END / stretch(kind, cinematic);
            case DEATH_PICTURE -> 0.0F;
        };
    }

    /** When the activation's reversal sound starts, in ticks from T (the nebula fall, or the white cut). */
    static float reversalSoundAt(BtdLook.SequenceKind kind, BtdClientConfig.Cinematic cinematic) {
        return cinematic == BtdClientConfig.Cinematic.OFF ? -CUT_HALF : -24.0F / stretch(kind, cinematic);
    }

    // SHORT presses the whole sequence into two seconds around T; the death picture is short already.
    static float stretch(BtdLook.SequenceKind kind, BtdClientConfig.Cinematic cinematic) {
        if (cinematic != BtdClientConfig.Cinematic.SHORT) {
            return 1.0F;
        }
        return switch (kind) {
            case ACTIVATION -> (FULL_ACTIVATION_END - FULL_ACTIVATION_START) / SHORT_TOTAL;
            case DETONATION_HOST -> (FULL_HOST_END - FULL_HOST_START) / SHORT_TOTAL;
            case DEATH_PICTURE -> 1.0F;
        };
    }

    /** 0 below {@code from}, 1 above {@code to}, smooth in between. */
    static float ramp(float t, float from, float to) {
        if (to <= from) {
            return t >= to ? 1.0F : 0.0F;
        }
        float x = Math.max(0.0F, Math.min(1.0F, (t - from) / (to - from)));
        return x * x * (3.0F - 2.0F * x);
    }

    /** Up over {@code rise}, flat, down over {@code fall}, inside [from, to]. */
    static float pulse(float t, float from, float to, float rise, float fall) {
        if (t < from || t > to) {
            return 0.0F;
        }
        return Math.min(ramp(t, from, from + rise), 1.0F - ramp(t, to - fall, to));
    }

    private static void activation(List<Step> steps, float t, long from, long to, float width, float height) {
        float cx = width / 2.0F;
        float cy = height / 2.0F;
        if (t < FULL_ACTIVATION_START || t > FULL_ACTIVATION_END) {
            return;
        }
        // -40 to -30: the blast's flash (P3)
        if (t < -30.0F) {
            float flash = pulse(t, -40.0F, -30.0F, 3.0F, 6.0F);
            float size = height * (0.6F + 1.4F * ramp(t, -40.0F, -30.0F));
            image(steps, "fireball_flash", cx, cy, size, size, 0.0F, flash);
            fill(steps, 0xFFF0C0, flash * 0.35F, width, height);
        }
        // -32 to -24: black smoke wipes the screen from the left
        if (t >= -32.0F && t < -24.0F) {
            float edge = ramp(t, -32.0F, -24.0F) * width * 1.35F;
            fill(steps, 0.0F, 0.0F, Math.round(Math.max(edge - width * 0.45F, 0.0F)), height, 0x000000, 1.0F);
            slice(steps, "smoke_wipe", 0.0F, 1.0F, edge - width * 0.6F, 0.0F, width * 0.6F, height, 1.0F);
        }
        // -24 to 0: the fall through the nebula among yellow-green streaks; the clock rolls back
        if (t >= -24.0F && t < 0.0F) {
            float fall = ramp(t, -24.0F, 0.0F);
            fill(steps, 0x000000, 1.0F, width, height);
            cover(steps, "nebula", 1.0F + 0.6F * fall, t * 0.6F, ramp(t, -24.0F, -20.0F), width, height);
            cover(steps, "streaks", 0.6F + 1.6F * fall, -t * 2.5F, 0.85F, width, height);
            clock(steps, from, to, fall);
        }
        // T: white; 0 to +10: the white tunnel bursts outwards
        if (t >= 0.0F && t < 10.0F) {
            float burst = ramp(t, 0.0F, 10.0F);
            fill(steps, 0xFFFFFF, 1.0F - 0.5F * burst, width, height);
            cover(steps, "tunnel_white", 0.3F + 2.2F * burst, t * 3.0F, 1.0F - 0.3F * burst, width, height);
        }
        // +10 to +30: lavender clouds behind the magenta vortex, whose ring closes
        if (t >= 10.0F && t < 30.0F) {
            float close = ramp(t, 10.0F, 30.0F);
            fill(steps, 0xFFFFFF, 1.0F - close, width, height);
            cover(steps, "clouds_lavender", 1.0F, 0.0F, close, width, height);
            cover(steps, "vortex_ring", 1.6F - 0.9F * close, t * 6.0F, 1.0F - 0.6F * close, width, height);
        }
        // +30 to +50: the clouds part on the world at the landing
        if (t >= 30.0F) {
            float shift = ramp(t, 30.0F, FULL_ACTIVATION_END) * width * 0.6F;
            float alpha = 1.0F - ramp(t, 40.0F, FULL_ACTIVATION_END);
            slice(steps, "clouds_lavender", 0.0F, 0.5F, -shift, 0.0F, width / 2.0F, height, alpha);
            slice(steps, "clouds_lavender", 0.5F, 1.0F, width / 2.0F + shift, 0.0F, width / 2.0F, height, alpha);
        }
    }

    private static void detonationHost(List<Step> steps, float t, long from, long to, float width, float height) {
        if (t < FULL_HOST_START || t > FULL_HOST_END) {
            return;
        }
        // -30 to -10: a radial pink-red-orange burst with white veins (P9)
        if (t < -10.0F) {
            float grow = ramp(t, -30.0F, -15.0F);
            cover(steps, "burst_red", 0.35F + 1.4F * grow, t * 1.5F, pulse(t, -30.0F, -10.0F, 4.0F, 5.0F),
                    width, height);
        }
        // -15 to 0: a black jagged tear opens and swallows the view; the clock rolls back
        if (t >= -15.0F && t < 0.0F) {
            float open = ramp(t, -15.0F, 0.0F);
            float tearWidth = width * (0.04F + 3.2F * open * open);
            image(steps, "tear_black", width / 2.0F, height / 2.0F, tearWidth, height * 1.25F, 0.0F, 1.0F);
            if (open > 0.85F) {
                fill(steps, 0x000000, ramp(open, 0.85F, 1.0F), width, height);
            }
            clock(steps, from, to, open);
        }
        // T: white; 0 to +20: the blue tunnel in a lavender white-out
        if (t >= 0.0F && t < 20.0F) {
            float run = ramp(t, 0.0F, 20.0F);
            fill(steps, 0xEDE4FF, 1.0F - 0.35F * run, width, height);
            cover(steps, "tunnel_blue", 0.4F + 2.0F * run, -t * 4.0F, 1.0F - 0.4F * run, width, height);
        }
        // +20 to +40: the white-out clears on the world at the landing
        if (t >= 20.0F) {
            fill(steps, 0xEDE4FF, 0.65F * (1.0F - ramp(t, 20.0F, FULL_HOST_END)), width, height);
        }
    }

    private static void deathPicture(List<Step> steps, float t, float width, float height) {
        if (t < DEATH_START || t > 0.0F) {
            return;
        }
        float rise = ramp(t, -20.0F, -12.0F);
        float side = Math.max(width, height) * (1.5F - 0.35F * rise);
        image(steps, "death_vignette", width / 2.0F, height / 2.0F, side, side, 0.0F, rise);
        fill(steps, 0xC04A26, pulse(t, -9.0F, -4.0F, 1.0F, 4.0F) * 0.8F, width, height);
        fill(steps, 0x300408, ramp(t, -6.0F, 0.0F), width, height);
    }

    // An LCD clock rolling back from now to the landing in the game's clock (day time 0 = 06:00), as the anime proves
    // its rewinds (P10).
    private static void clock(List<Step> steps, long from, long to, float progress) {
        if (from == to) {
            return;
        }
        float eased = progress * progress * (3.0F - 2.0F * progress);
        long shown = from - Math.round((from - to) * (double) eased);
        long dayTicks = Math.floorMod(shown, 24000L);
        int hours = (int) ((dayTicks / 1000L + 6L) % 24L);
        int minutes = (int) ((dayTicks % 1000L) * 60L / 1000L);
        steps.add(new Step(Op.CLOCK, String.format("%d:%02d", hours, minutes), 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 0.0F,
                0.0F, 0.0F, 0.0F, 0x120A16, 1.0F, LAYER_Z));
    }

    private static void fill(List<Step> steps, int rgb, float alpha, float width, float height) {
        fill(steps, 0.0F, 0.0F, width, height, rgb, alpha);
    }

    private static void fill(List<Step> steps, float x, float y, float width, float height, int rgb, float alpha) {
        if (alpha > 0.003F && width > 0.0F && height > 0.0F) {
            steps.add(new Step(Op.FILL, null, 0.0F, 0.0F, 1.0F, 1.0F, x, y, width, height, 0.0F, rgb, alpha,
                    LAYER_Z));
        }
    }

    private static void image(List<Step> steps, String texture, float u0, float v0, float u1, float v1, float cx,
            float cy, float width, float height, float degrees, float alpha) {
        if (alpha > 0.003F && width > 0.0F && height > 0.0F) {
            steps.add(new Step(Op.IMAGE, texture, u0, v0, u1, v1, cx, cy, width, height, degrees, 0xFFFFFF, alpha,
                    LAYER_Z));
        }
    }

    private static void image(List<Step> steps, String texture, float cx, float cy, float width, float height,
            float degrees, float alpha) {
        image(steps, texture, 0.0F, 0.0F, 1.0F, 1.0F, cx, cy, width, height, degrees, alpha);
    }

    // a square texture covering the whole screen at zoom, turned by degrees
    private static void cover(List<Step> steps, String texture, float zoom, float degrees, float alpha, float width,
            float height) {
        float side = Math.max(width, height) * 1.45F * zoom;
        image(steps, texture, width / 2.0F, height / 2.0F, side, side, degrees, alpha);
    }

    // one part of a texture (u0..u1 of its width) stretched over a screen rectangle
    private static void slice(List<Step> steps, String texture, float u0, float u1, float x, float y, float width,
            float height, float alpha) {
        image(steps, texture, u0, 0.0F, u1, 1.0F, x + width / 2.0F, y + height / 2.0F, width, height, 0.0F, alpha);
    }
}
