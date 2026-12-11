package rotp.addons.twoh.client.env;

/**
 * The environment rules in the realm (ADDENDUM-52 section 3; the prototype's heaven_backdrop, heaven_day, heaven_light):
 * the realm's sky is its own star ocean at a fixed midnight with no sky light, so a weather rule greys it as vanilla
 * greys a sky (half on the mirror floor; thunder darker; a flash whitens it) and a time rule other than midnight lays
 * that time's vanilla sky over it (the plains' colours: the sky disc under its fog, the sunrise fan, the sun and the
 * moon; ruling 6 of 2026-11-27: 0.65 above, half on the floor). The realm has sky light now (G6-D15), so vanilla
 * lights its day; its night is lifted toward starlight in a Heaven's arena ({@link #nightAmount}, {@link #nightLift},
 * applied in HeavenRealmEffects.adjustLightmapColors). Pure numbers; {@link #frame} and {@link #night} hold this
 * frame's.
 */
public final class EnvHeaven {
    /** This frame's veil: weather levels, the flash, the day amount and the vanilla sky's parts at the rule's time. */
    public record Veil(float rain, float thunder, float flash, float day, float skyDarken, float[] sky, float[] fog,
                       float[] sunrise, float[] fanX, float[] fanY, float[] fanZ, float[] sunN, float[] sunX, float[] sunZ,
                       float[] moonUv, float far) {
        public static final Veil NONE = new Veil(0, 0, 0, 0, 0, new float[3], new float[3], new float[4], new float[3],
                new float[3], new float[3], new float[3], new float[3], new float[3], new float[2], 192.0F);
    }

    private static Veil frame = Veil.NONE;
    private static float night;

    /** A sky-lit cell's floor at night in a Heaven's arena, as a share of its sky level's brightness. */
    public static final float STARLIGHT = 0.45F;
    /** Starlight's cold tint (red, green, blue). */
    static final float[] STARLIGHT_TINT = {0.92F, 0.90F, 1.0F};

    private EnvHeaven() {}

    public static Veil frame() {
        return frame;
    }

    public static void setFrame(Veil v) {
        frame = v == null ? Veil.NONE : v;
    }

    /** This frame's night lift (0..1). */
    public static float night() {
        return night;
    }

    public static void setNight(float amount) {
        night = Math.max(0.0F, Math.min(1.0F, amount));
    }

    /**
     * How far the realm's night is lit (0..1): only inside a Heaven's arena, for its caster and anyone pulled in alike
     * (the place's light, coordinator 2026-12-04), by how far its local time (a time rule's or the realm's own clock)
     * is from day; whether the dimension has sky light does not matter.
     */
    public static float nightAmount(boolean insideHeaven, double dayTime) {
        if (!insideHeaven) {
            return 0.0F;
        }
        return Math.max(0.0F, 1.0F - EnvLook.heavenDay(EnvSky.timeOfDay(dayTime)));
    }

    /**
     * A light map cell raised toward starlight by the night amount: no channel below {@link #STARLIGHT} times the sky
     * level's brightness in the starlight tint; brighter cells (block light, a flash) stay as they are.
     */
    public static void nightLift(float night, float ambient, int skyLevel, float[] rgb) {
        if (night <= 0.0F) {
            return;
        }
        float floor = STARLIGHT * LightmapCell.brightness(ambient, skyLevel);
        for (int c = 0; c < 3; c++) {
            float target = floor * STARLIGHT_TINT[c];
            if (rgb[c] < target) {
                rgb[c] += (target - rgb[c]) * night;
            }
        }
    }

    /**
     * The veil for the camera's weather (rain, thunder, flash 0..1) and day time, looking east by {@code lookEast}, with
     * this render distance (chunks), the moon in this phase (0..7).
     */
    public static Veil veil(float rain, float thunder, float flash, double dayTime, float lookEast, int chunks, int moonPhase) {
        double tod = EnvSky.timeOfDay(dayTime);
        float day = EnvLook.heavenDay(tod);
        float[] skyBase = EnvSky.rgb(EnvLook.VEIL_SKY);
        float[] fogBase = EnvSky.rgb(EnvLook.VEIL_FOG);
        float[] sky = EnvSky.skyColor(skyBase, tod, rain, thunder, 0.0F);
        float[] fog = EnvSky.fogColor(fogBase, skyBase, tod, rain, thunder, lookEast, 0.0F, chunks);
        float[] sr = EnvSky.sunriseColor(tod);
        double f3 = Math.sin(tod * 2.0 * Math.PI) < 0.0 ? Math.PI : 0.0;
        float[][] fan = {fan(new double[] {1, 0, 0}, f3), fan(new double[] {0, 1, 0}, f3), fan(new double[] {0, 0, 1}, f3)};
        float[] n = celestial(new double[] {0, 1, 0}, tod);
        float[] ex = celestial(new double[] {1, 0, 0}, tod);
        float[] ez = celestial(new double[] {0, 0, 1}, tod);
        float[] moon = {(moonPhase % 4) / 4.0F, (moonPhase / 4 % 2) / 2.0F};
        return new Veil(rain, thunder, flash, day, EnvSky.skyDarken(tod, rain, thunder), sky, fog,
                sr == null ? new float[4] : sr, fan[0], fan[1], fan[2], n, ex, ez, moon, chunks * 16.0F);
    }

    /** The sunrise fan's frame: X(90) Z(0 or 180) Z(90), applied to v (LevelRenderer.renderSky). */
    static float[] fan(double[] v, double f3) {
        double[] r = rotZ(rotZ(v, Math.PI / 2.0), f3);
        return toF(rotX(r, Math.PI / 2.0));
    }

    /** The sun, moon and stars' frame: X(tod 360) applied first, then Y(-90). */
    public static float[] celestial(double[] v, double tod) {
        return toF(rotY(rotX(v, tod * 2.0 * Math.PI), -Math.PI / 2.0));
    }

    static double[] rotX(double[] v, double a) {
        double c = Math.cos(a);
        double s = Math.sin(a);
        return new double[] {v[0], v[1] * c - v[2] * s, v[1] * s + v[2] * c};
    }

    static double[] rotY(double[] v, double a) {
        double c = Math.cos(a);
        double s = Math.sin(a);
        return new double[] {v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c};
    }

    static double[] rotZ(double[] v, double a) {
        double c = Math.cos(a);
        double s = Math.sin(a);
        return new double[] {v[0] * c - v[1] * s, v[0] * s + v[1] * c, v[2]};
    }

    private static float[] toF(double[] v) {
        return new float[] {(float) v[0], (float) v[1], (float) v[2]};
    }
}
