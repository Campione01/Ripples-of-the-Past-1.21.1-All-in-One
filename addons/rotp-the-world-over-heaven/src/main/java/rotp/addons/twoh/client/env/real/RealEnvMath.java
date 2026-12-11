package rotp.addons.twoh.client.env.real;

import java.util.List;

import rotp.addons.twoh.client.env.EnvGravity;
import rotp.addons.twoh.client.env.EnvLook;
import rotp.addons.twoh.client.env.EnvSky;
import rotp.addons.twoh.client.env.EnvZone;
import rotp.addons.twoh.client.env.LightmapCell;

/**
 * The realistic environment picture's numbers (ADDENDUM-52 section 3; env_mock.real_layers, relight, real_rain,
 * real_snow, real_motes), pure: a sky state's light-map colour, the pass's uniforms for up to four rules, and the drops,
 * flakes and motes as sprites. Colours of the pass and the sprites are linear except where named display values.
 */
public final class RealEnvMath {
    /** The realm's medium colour (no sky light there), display values. */
    public static final float[] REALM_FOG = {0.30F, 0.27F, 0.40F};

    /** A sky state: day time, rain and thunder levels, the lightning flash. */
    public record State(double dayTime, float rain, float thunder, boolean flash) {
        public double tod() {
            return EnvSky.timeOfDay(dayTime);
        }
    }

    /**
     * One rule as the pass sees it: its presence, how far the camera has switched to it (kcam), the camera inside its
     * wall, it flashes now; its own state and the medium's colour (display values: its state's fog colour, or the realm's).
     */
    public record Zone(EnvZone zone, float presence, float kcam, boolean cameraInside, boolean flashing, State state,
                       float[] fog, double base) {}

    /** A sprite for the batch: centre (camera-relative), radius (blocks), linear colour, opacity, a trail it smears back along. */
    public record Sprite(float x, float y, float z, float radius, float r, float g, float b, float a, float tx, float ty,
                         float tz) {}

    private RealEnvMath() {}

    public static float lin(float c) {
        return (float) Math.pow(Math.max(0.0F, Math.min(1.0F, c)), 2.2);
    }

    public static float[] lin(float[] c) {
        return new float[] {lin(c[0]), lin(c[1]), lin(c[2])};
    }

    /** The light-map colour of a sky state at a sky and block level (display values; the brightness setting's gamma). */
    public static float[] light(State s, float gamma, float skyLevel, float blockLevel) {
        float darken = EnvSky.skyDarken(s.tod(), s.rain(), s.thunder());
        LightmapCell.Inputs in = new LightmapCell.Inputs(darken, s.flash(), 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, false, 0.0F, gamma, null);
        return LightmapCell.cell(in, skyLevel, blockLevel, new float[3]);
    }

    /**
     * The pass's uniforms. {@code camLight}: the camera's light-map colour; {@code worldLight}, {@code worldFog}: the
     * world's own light-map colour and fog colour (display values); {@code dustLight}: the light the pressed dust is under
     * (display values); {@code realm}: in the realm nothing is relit.
     */
    public static RealEnvPass.Params params(List<Zone> zones, double camX, double camY, double camZ, float[] camLight,
                                            float[] worldLight, float[] worldFog, float[] dustLight, float gamma, boolean realm) {
        RealEnvPass.Params p = RealEnvPass.Params.empty();
        int n = Math.min(zones.size(), RealEnvPass.MAX_ZONES);
        for (int i = 0; i < n; i++) {
            Zone z = zones.get(i);
            EnvZone zn = z.zone();
            int o = i * 4;
            boolean walled = zn.walled();
            p.geo()[o] = walled ? (float) (zn.cx() - camX) : 0.0F;
            p.geo()[o + 1] = walled ? (float) (zn.cz() - camZ) : 0.0F;
            p.geo()[o + 2] = walled ? (float) zn.radius() : 1.0e6F;
            p.geo()[o + 3] = (float) (z.base() - camY);
            float[] own = light(z.state(), gamma, 15.0F, 0.0F);
            boolean relit = walled && zn.kind() != EnvZone.Kind.GRAVITY && !realm;
            for (int c = 0; c < 3; c++) {
                p.in()[o + c] = worldLight[c] + (own[c] - worldLight[c]) * z.presence();
                p.out()[o + c] = worldLight[c];
            }
            p.in()[o + 3] = relit ? 1.0F : 0.0F;
            p.out()[o + 3] = relit && z.cameraInside() ? EnvLook.BAND * z.kcam() : 0.0F;
            float[] fog = lin(z.fog());
            if (zn.kind() == EnvZone.Kind.WEATHER && walled) {
                EnvZone.Weather w = zn.weather();
                if (w == EnvZone.Weather.RAIN || w == EnvZone.Weather.THUNDER) {
                    p.haze()[o] = (w == EnvZone.Weather.THUNDER ? EnvLook.THUNDER_SIGMA : EnvLook.RAIN_SIGMA) * z.presence();
                    p.haze()[o + 1] = EnvLook.RAIN_H;
                    for (int c = 0; c < 3; c++) {
                        p.colour()[o + c] = fog[c] * 0.95F + (z.flashing() ? EnvLook.FLASH_HAZE[c] : 0.0F);
                    }
                } else if (w == EnvZone.Weather.SNOW) {
                    p.haze()[o] = EnvLook.SNOW_SIGMA * z.presence();
                    p.haze()[o + 1] = EnvLook.SNOW_H;
                    for (int c = 0; c < 3; c++) {
                        p.colour()[o + c] = Math.min(1.0F, fog[c] * 1.15F + 0.03F);
                    }
                }
            } else if (zn.kind() == EnvZone.Kind.TIME && walled) {
                // the camera inside sees that time's sky already: the medium is for the view from outside
                p.haze()[o] = EnvLook.TIME_SIGMA * (1.0F - z.kcam()) * z.presence();
                p.haze()[o + 1] = EnvLook.TIME_H;
                System.arraycopy(fog, 0, p.colour(), o, 3);
            } else if (zn.kind() == EnvZone.Kind.GRAVITY && zn.gravity() > 1.0F) {
                p.haze()[o + 2] = EnvLook.DUST_SIGMA * z.presence();
                p.haze()[o + 3] = (float) (0.08 / Math.sqrt(zn.gravity()));
            }
        }
        float[] dust = lin(EnvSky.rgb(EnvLook.DUST));
        float[] dl = lin(dustLight);
        float[] cl = camLight.clone();
        float[] wf = worldFog.clone();
        float[] du = {dust[0] * dl[0], dust[1] * dl[1], dust[2] * dl[2]};
        return new RealEnvPass.Params(n, p.geo(), p.in(), p.out(), p.haze(), p.colour(), cl, wf, du);
    }

    /** The prototype's 3D cell hash (realm_bg.hash3). */
    public static double hash3(int ix, int iy, int iz, int seed) {
        return EnvGravity.hash(ix * 31 + iz * 17, iy * 13 - iz * 7, seed);
    }

    /** A column's top of the ground. */
    public interface Ground {
        int at(int x, int z);
    }

    /** The column belongs to the rule (its drops are drawn for it). */
    public interface Owns {
        boolean test(int x, int z);
    }

    /**
     * Rain as thin streaks: one drop in most cells of the rule within 24 blocks, from the ground to 14 above the camera,
     * falling 8 blocks/s, 0.9 block long, tilted 8 %; 0.42 near, gone by 40 blocks; coloured by the rule's sky and light
     * ({@code base}: 0.55 sky + 0.45 light, linear), a glint toward its sun, and its flash.
     */
    public static void drops(double camX, double camY, double camZ, double t, Ground ground, Owns owns, float[] base,
                             float[] sun, float glintScale, float flash, float presence, List<Sprite> out) {
        int r = EnvLook.RAIN_RADIUS;
        int cx = (int) Math.floor(camX);
        int cz = (int) Math.floor(camZ);
        int top = (int) Math.floor(camY + EnvLook.RAIN_ABOVE);
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                if (Math.hypot(x + 0.5 - camX, z + 0.5 - camZ) > r || !owns.test(x, z)) {
                    continue;
                }
                for (int y = ground.at(x, z); y < top; y++) {
                    if (hash3(x, y, z, 51) >= EnvLook.RAIN_DENSITY) {
                        continue;
                    }
                    double hx = x + hash3(x, y, z, 52);
                    double hy = y + frac(hash3(x, y, z, 54) - t * EnvLook.RAIN_SPEED);
                    double hz = z + hash3(x, y, z, 53);
                    double dx = hx - camX;
                    double dy = hy - camY;
                    double dz = hz - camZ;
                    double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    float a = EnvLook.RAIN_ALPHA * (1.0F - EnvLook.smoothstep(EnvLook.RAIN_FADE0, EnvLook.RAIN_FADE1, (float) dist))
                            * presence;
                    if (a <= 1.0e-3F) {
                        continue;
                    }
                    double v = dist > 1.0e-6 ? (dx * sun[0] + dy * sun[1] + dz * sun[2]) / dist : 0.0;
                    float glint = (float) Math.pow(Math.max(0.0, Math.min(1.0, v)), 8) * glintScale;
                    out.add(new Sprite((float) dx, (float) dy, (float) dz, 1.0e-4F, base[0] + glint + 0.8F * flash,
                            base[1] + glint + 0.85F * flash, base[2] + glint + flash, a, -EnvLook.RAIN_TILT, -EnvLook.RAIN_LEN,
                            0.0F));
                }
            }
        }
    }

    /**
     * Snow as soft flakes: in some cells within 20 blocks, falling 1 block/s and swaying 0.3, 0.04-0.07 across; none
     * within half a block of the eye.
     */
    public static void flakes(double camX, double camY, double camZ, double t, Ground ground, Owns owns, float[] colour,
                              float presence, List<Sprite> out) {
        int r = EnvLook.SNOW_RADIUS;
        int cx = (int) Math.floor(camX);
        int cz = (int) Math.floor(camZ);
        int top = (int) Math.floor(camY + EnvLook.SNOW_ABOVE);
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                if (Math.hypot(x + 0.5 - camX, z + 0.5 - camZ) > r || !owns.test(x, z)) {
                    continue;
                }
                for (int y = ground.at(x, z); y < top; y++) {
                    if (hash3(x, y, z, 61) >= EnvLook.SNOW_DENSITY) {
                        continue;
                    }
                    double h4 = hash3(x, y, z, 65);
                    double px = x + hash3(x, y, z, 62) + 0.3 * Math.sin(2.0 * Math.PI * (t / 3.0 + h4));
                    double py = y + frac(hash3(x, y, z, 64) - t);
                    double pz = z + hash3(x, y, z, 63) + 0.3 * Math.cos(2.0 * Math.PI * (t / 3.7 + h4));
                    double dx = px - camX;
                    double dy = py - camY;
                    double dz = pz - camZ;
                    float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                    float a = EnvLook.SNOW_ALPHA * (1.0F - EnvLook.smoothstep(EnvLook.SNOW_FADE0, EnvLook.SNOW_FADE1, dist)) * presence
                            * EnvLook.smoothstep(EnvLook.EYE_NEAR0, EnvLook.EYE_NEAR1, dist);
                    if (a <= 1.0e-3F) {
                        continue;
                    }
                    float size = 0.04F + 0.03F * (float) hash3(x, y, z, 66);
                    out.add(new Sprite((float) dx, (float) dy, (float) dz, 0.5F * size, colour[0], colour[1], colour[2], a, 0.0F,
                            0.0F, 0.0F));
                }
            }
        }
    }

    /**
     * Gravity motes as soft specks: the dust colour under the light (x 1.7), glinting when the sun is behind them
     * (Henyey-Greenstein, g 0.6); radius 0.4 x their size; none within half a block of the eye.
     */
    public static void motes(List<EnvGravity.Mote> motes, double camX, double camY, double camZ, float[] dust, float[] light,
                             float[] sun, float dayFactor, List<Sprite> out) {
        for (EnvGravity.Mote m : motes) {
            if (m.alpha() <= 0.01F) {
                continue;
            }
            double dx = m.x() - camX;
            double dy = m.y() - camY;
            double dz = m.z() - camZ;
            double len = Math.max(Math.sqrt(dx * dx + dy * dy + dz * dz), 1.0e-6);
            float a = Math.min(1.0F, m.alpha()) * EnvLook.smoothstep(EnvLook.EYE_NEAR0, EnvLook.EYE_NEAR1, (float) len);
            if (a <= 1.0e-3F) {
                continue;
            }
            double cos = (dx * sun[0] + dy * sun[1] + dz * sun[2]) / len;
            float glint = (float) (hg(cos, 0.6) * 0.35 * dayFactor);
            out.add(new Sprite((float) dx, (float) dy, (float) dz, 0.4F * m.size(), dust[0] * light[0] * 1.7F + glint,
                    dust[1] * light[1] * 1.7F + glint * 0.95F, dust[2] * light[2] * 1.7F + glint * 0.85F, a,
                    0.0F, 0.0F, 0.0F));
        }
    }

    public static double hg(double cos, double g) {
        return (1.0 - g * g) / (4.0 * Math.PI * Math.pow(1.0 + g * g - 2.0 * g * cos, 1.5));
    }

    static double frac(double v) {
        return v - Math.floor(v);
    }
}
