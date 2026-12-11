package rotp.addons.twoh.client.canonfx.fog.screen;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The numbers of the dark fog on the affected player's own screen (ADDENDUM-54 section 3; the gate's prototype
 * darkfog_screen.py). Distances on the screen are the ellipse radius: 0 at the centre, 1 in the corners, 0.71 at the
 * middle of an edge. A profile: clear inside r0, thickest from r1 out, at most {@code a}. In the fog, level I or II
 * (the caster has 3 parts or more); after leaving it, while still eroded, lighter wisps at the edges.
 */
public final class DarkFogScreen {
    public record Profile(float r0, float r1, float a) {}

    public static final Profile I = new Profile(0.50F, 0.98F, 0.86F);
    public static final Profile II = new Profile(0.34F, 0.86F, 0.95F);
    public static final Profile WISP = new Profile(0.60F, 1.00F, 0.60F);
    /** Vanilla Darkness's pulse at its darkest pushes the fog out this much (the clear area widens): together they hide
     * about as much as either alone. */
    public static final float BREATH = 0.10F;
    /** The classic textures grow this much per unit of breath (scaled about the centre). */
    public static final float ZOOM_PER_BREATH = 1.2F;
    /** The classic textures: 256 x 160 cells stretched over the screen (as the pumpkin and powder snow overlays). */
    public static final int TEX_W = 256;
    public static final int TEX_H = 160;
    /** The three variants of a level take turns every 6 ticks (the world fog's outlines on the same beat). */
    public static final int VARIANT_TICKS = 6;
    public static final int SPARKS = 3;
    public static final int SPARK_TICKS = 3;
    public static final int SPARK_SEED = 900;
    public static final float SPARK_ALPHA = 0.8F;
    public static final int SPARK = 0xB45CFF;
    /** The realistic fog: its colour (display values), the filaments' violet, the blur under it (of the height). */
    public static final float[] FOG_COLOUR = {0.030F, 0.020F, 0.042F};
    public static final float[] FILAMENT_COLOUR = {0x2A / 255.0F, 0x12 / 255.0F, 0x38 / 255.0F};
    public static final float FILAMENT = 0.55F;
    public static final float BLUR = 0.009F;
    public static final float BLUR_MIX = 0.9F;
    /** The wisps' noise runs this many seconds apart from the fog's. */
    public static final float WISP_TIME = 3.7F;

    public enum Kind { I, II, WISP }

    private DarkFogScreen() {}

    /** The fog's profile at a level weight (0: I, 1: II), blended. */
    public static Profile blend(float level) {
        return new Profile(I.r0 + (II.r0 - I.r0) * level, I.r1 + (II.r1 - I.r1) * level, I.a + (II.a - I.a) * level);
    }

    /** A profile pushed out by vanilla Darkness's pulse (0..1). */
    public static Profile breathed(Profile p, float pulse) {
        return new Profile(p.r0 + BREATH * pulse, p.r1 + BREATH * 0.6F * pulse, p.a);
    }

    /** The classic textures' scale about the screen's centre. */
    public static float zoom(float pulse) {
        return 1.0F + BREATH * ZOOM_PER_BREATH * pulse;
    }

    /**
     * Vanilla Darkness's pulse over its peak (LightTexture.calculateDarknessScale / 0.45, with darknessEffectScale twice
     * as vanilla applies it), 0..1. {@code age}: the player's tickCount minus the partial tick.
     */
    public static float pulse(float darknessBlend, float age, float setting) {
        float c = (float) Math.cos(age * Math.PI * 0.025);
        return Math.max(0.0F, c) * darknessBlend * setting * setting;
    }

    public static int variant(long tick) {
        return (int) Math.floorMod(tick / VARIANT_TICKS, 3L);
    }

    public static ResourceLocation texture(Kind kind, int variant) {
        return TheWorldOverHeavenAddon.id("textures/fx/canon/dark_fog_screen_" + kind.name().toLowerCase(java.util.Locale.ROOT)
                + "_" + variant + ".png");
    }

    /** The three sparks' texture cells (x, y) for the 3-tick window of {@code tick}, in the band of the level's profile. */
    public static int[][] sparkCells(long tick, float level) {
        CanonRandom rng = new CanonRandom(SPARK_SEED + Math.floorDiv(tick, SPARK_TICKS));
        Profile p = level >= 0.5F ? II : I;
        int[][] out = new int[SPARKS][];
        double half = Math.sqrt(2.0) / 2.0;
        for (int i = 0; i < SPARKS; i++) {
            double th = rng.f() * 2.0 * Math.PI;
            double rr = p.r0 + 0.08 + rng.f() * (p.r1 - p.r0 - 0.08);
            double x = 0.5 + rr * half * Math.cos(th);
            double y = 0.5 + rr * half * Math.sin(th);
            out[i] = new int[] {(int) (x * TEX_W), (int) (y * TEX_H)};
        }
        return out;
    }

    /** The opacity of each classic layer: the fog's two levels and the wisps, times the accessibility setting. */
    public static float[] classicAlphas(float fog, float level, float wisp, float setting) {
        return new float[] {fog * (1.0F - level) * setting, fog * level * setting, wisp * setting};
    }
}
