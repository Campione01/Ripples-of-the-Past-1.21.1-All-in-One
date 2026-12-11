package rotp.addons.twoh.client.fx;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The ascension's relics (ADDENDUM-55 section 5, ruling 6; REALM-FX.md 11.5), the choreography both looks share, as a
 * function of the clip's tick: one relic offered on the right palm at tick 4 (growing in three steps over 3 ticks),
 * raised and glowing from tick 19; the other nine appearing every 2 ticks from 19 on a ring of 1.7 blocks around the
 * raised hand's height, leaning 18 degrees toward the Stand's front, turning from half a turn to a turn a second; from
 * 40 they spiral into the chest, gone at 47.5; at 48 the press with the flash; at 51 the burst. No D4C corpse model:
 * ten abstract glowing gold lumps, one per part of the Saint's Corpse with the eyes as two (a flat base, a narrower
 * top, a nub on one side, each a pixel different); the ring spaces the nine evenly. Positions come from the baked clip
 * (AscensionPalms). Reference: realm/tools/realm55_ascension.py (held_state, orbit_states, chest_world, relic_boxes,
 * spin_matrix, screen_flash), which still draws nine.
 */
@OnlyIn(Dist.CLIENT)
public final class AscensionRelics {
    public static final int T_OFFER = 4;
    public static final int T_RAISE = 19;
    public static final int T_HELD_END = 40;
    public static final int T_HAND_CHEST = 45;
    public static final int T_PRESS = 48;
    public static final int T_BURST = 51;
    public static final int RELICS = 10;
    public static final double ORBIT_R = 1.7;
    public static final double ORBIT_UP = 28.0;
    public static final double ORBIT_TILT = 18.0;
    public static final int GOLD = 0xF4C95D;
    public static final int GOLD_HI = 0xFFF1B8;
    public static final int GOLD_DEEP = 0xC8962E;
    public static final int WHITE_GOLD = 0xFFF8EC;
    /** The screen flash at the press (ruling 5): warm gold, 4 ticks. */
    public static final int FLASH_GOLD = 0xFFE9B0;
    static final float[] FLASH = {0.75F, 0.75F, 0.5F, 0.25F};
    static final double PX = 1.0 / 16.0;

    private AscensionRelics() {}

    /** A Stand's feet and facing (Minecraft yaw, degrees): its model's axes in the world. */
    public record Pose(Vec3 feet, float yaw) {
        Vec3 left() {
            double y = Math.toRadians(yaw);
            return new Vec3(Math.cos(y), 0.0, Math.sin(y));
        }

        Vec3 front() {
            double y = Math.toRadians(yaw);
            return new Vec3(-Math.sin(y), 0.0, Math.cos(y));
        }

        Vec3 world(float[] modelPx) {
            return AscensionPalms.world(feet, yaw, modelPx);
        }
    }

    /** The relic in the hand: where, its largest side in blocks, its glow (0..1.3) and how grown (0..1). */
    public record Held(Vec3 pos, double size, double glow, double grow) {}

    /** One of the other nine: its index (1..9), where, size, glow, its angle on the ring and the ring's radius now. */
    public record Orbiting(int index, Vec3 pos, double size, double glow, double angle, double radius) {}

    public static Held held(double tick, Pose pose) {
        if (tick < T_OFFER || tick >= T_PRESS) {
            return null;
        }
        Vec3 p = pose.world(AscensionPalms.at(AscensionPalms.RIGHT, tick)).add(0.0, 0.16, 0.0).add(pose.front().scale(0.04));
        double grow = Math.min(1.0, (tick - T_OFFER) / 3.0);
        double g;
        if (tick < T_RAISE) {
            g = 0.35;
        } else if (tick < T_RAISE + 5) {
            g = 0.35 + 0.65 * (tick - T_RAISE) / 5.0;
        } else if (tick < T_HELD_END) {
            g = 1.0 + 0.1 * Math.sin(tick * 0.9);
        } else {
            g = 1.2;
        }
        return new Held(p, 0.5 * grow, g, grow);
    }

    public static List<Orbiting> orbit(double tick, Pose pose) {
        List<Orbiting> out = new ArrayList<>();
        if (tick < T_RAISE) {
            return out;
        }
        Vec3 cw = pose.world(AscensionPalms.at(AscensionPalms.CHEST, Math.min(tick, 50.0)));
        Vec3 center0 = pose.feet().add(0.0, ORBIT_UP * PX, 0.0);
        double s = (Math.min(tick, 47.5) - T_RAISE) / 20.0;
        double turns = 0.5 * s + 0.25 * s * s / 1.05;
        Vec3 left = pose.left();
        Vec3 front = pose.front();
        double tilt = Math.toRadians(ORBIT_TILT);
        for (int k = 0; k < RELICS - 1; k++) {
            int in = T_RAISE + 2 * k;
            if (tick < in) {
                continue;
            }
            double grow = Math.min(1.0, (tick - in) / 3.0);
            double u = tick < T_HELD_END ? 0.0 : Math.min(1.0, (tick - T_HELD_END) / 7.5);
            if (u >= 1.0) {
                continue;
            }
            double ease = u * u * u;
            double r = ORBIT_R * (1.0 - ease);
            double ang = 2.0 * Math.PI * ((double) k / (RELICS - 1) + turns);
            double lx = Math.cos(ang) * r;
            double ly = Math.sin(ang) * r * Math.sin(tilt);
            double lz = Math.sin(ang) * r * Math.cos(tilt);
            Vec3 center = center0.scale(1.0 - ease).add(cw.scale(ease));
            Vec3 p = center.add(left.scale(lx)).add(0.0, ly, 0.0).add(front.scale(lz));
            out.add(new Orbiting(k + 1, p, 0.45 * grow * (1.0 - 0.5 * ease), 0.6 + 0.6 * ease, ang, r));
        }
        return out;
    }

    /** Where the parts go in and the press lands: the chest's front, a little before it. */
    public static Vec3 chest(double tick, Pose pose) {
        return pose.world(AscensionPalms.at(AscensionPalms.CHEST, Math.min(tick, 52.0))).add(pose.front().scale(0.05));
    }

    /** A point on relic k's ring at angle a, from the relic at its own angle (its trail). */
    public static Vec3 onRing(Orbiting o, double a, Pose pose) {
        double tilt = Math.toRadians(ORBIT_TILT);
        Vec3 left = pose.left();
        Vec3 front = pose.front();
        double r = o.radius();
        Vec3 center = o.pos().subtract(left.scale(Math.cos(o.angle()) * r)).subtract(0.0, Math.sin(o.angle()) * r * Math.sin(tilt), 0.0)
                .subtract(front.scale(Math.sin(o.angle()) * r * Math.cos(tilt)));
        return center.add(left.scale(Math.cos(a) * r)).add(0.0, Math.sin(a) * r * Math.sin(tilt), 0.0)
                .add(front.scale(Math.sin(a) * r * Math.cos(tilt)));
    }

    /** Relic k's boxes in its own pixels (x across, y up, z deep), centred on its middle: {x0, y0, z0, x1, y1, z1}. */
    public static double[][] boxes(int k) {
        int h0 = (int) Math.floorMod(k * 7919L + 13L, 3L);
        int h1 = (int) Math.floorMod(k * 104729L + 7L, 3L);
        int h2 = (int) Math.floorMod(k * 1299709L + 3L, 3L);
        double w = 8 + h0 - 1;
        double d = 6 + h1 - 1;
        int side = h2 != 1 ? 1 : -1;
        return new double[][] {
                {-w / 2, -3, -d / 2, w / 2, 0, d / 2},
                {-w / 2 + 1, 0, -d / 2 + 1, w / 2 - 1, 2, d / 2 - 1},
                {side * (w / 2 - 2) - 1, 2, -1, side * (w / 2 - 2) + 1, 3, 1}};
    }

    /** Relic k's largest side in its pixels (its size is given for this). */
    public static double extent(int k) {
        int h0 = (int) Math.floorMod(k * 7919L + 13L, 3L);
        int h1 = (int) Math.floorMod(k * 104729L + 7L, 3L);
        return Math.max(8 + h0 - 1, 6 + h1 - 1);
    }

    /** Its slow tumble at t seconds (row-major 3 x 3): turn about y, rock about x, a fixed lean about z. */
    public static double[] spin(double t, int seed) {
        double[] a = axis('y', 40.0 * t + seed * 47.0);
        double[] b = axis('x', 18.0 * Math.sin(0.9 * t + seed));
        double[] c = axis('z', 12.0 * seed);
        return mul(mul(a, b), c);
    }

    /** The screen flash's strength {@code since} ticks after the press (whole ticks), 0 outside. */
    public static float flash(double since) {
        int i = (int) Math.floor(since);
        return since >= 0 && i < FLASH.length ? FLASH[i] : 0.0F;
    }

    /** The flash's ceiling under the vanilla "Hide Lightning Flashes" (as the GER evolution's flash). */
    public static final float HIDDEN_FLASH_CAP = 0.2F;

    /**
     * The flash as the vanilla accessibility settings allow it (coordinator, B gate 2026-11-27): times "Screen Effect
     * Scale" (0: none at all), and at most 0.2 with "Hide Lightning Flashes".
     */
    public static float accessibleFlash(float alpha, float screenEffectScale, boolean hideLightningFlashes) {
        float a = alpha * Math.max(0.0F, screenEffectScale);
        return hideLightningFlashes ? Math.min(a, HIDDEN_FLASH_CAP) : a;
    }

    // ---- what each look draws (lists, so the offline checks compare them with the prototype call for call) ----

    public enum Kind { HALO, STAR, RELIC, MOTE, GLOW, LIGHT, PATH }

    /**
     * One drawn thing. HALO, STAR: a camera-facing pixel sprite of {@code size} blocks, {@code amount} its strength
     * (added light). RELIC: relic {@code index} with its largest side {@code size}, turned by {@code params} (3 x 3).
     * MOTE: a camera-facing square of {@code size} blocks, colour {@code rgb}, opacity {@code amount}, added. GLOW: a
     * realistic glowing point, radius {@code size}, colour {@code rgb} (sRGB, linear when emitted), intensity
     * {@code amount}. LIGHT: a light thrown on the scene, colour, intensity, params {r0, radius}. PATH: a ribbon
     * through {@code path} with {@code inten} at each point, core colour {@code rgb}, params {core intensity, core
     * width, glow colour, glow intensity, glow width}.
     */
    public record Prim(Kind kind, Vec3 at, double size, int rgb, double amount, int index, double[] params,
                       List<Vec3> path, double[] inten) {
        static Prim sprite(Kind kind, Vec3 at, double size, double strength) {
            return new Prim(kind, at, size, 0, strength, 0, null, null, null);
        }

        static Prim relic(int k, Vec3 at, double size, double[] spin) {
            return new Prim(Kind.RELIC, at, size, 0, 1.0, k, spin, null, null);
        }

        static Prim mote(Vec3 at, double size, int rgb, double alpha) {
            return new Prim(Kind.MOTE, at, size, rgb, alpha, 0, null, null, null);
        }

        static Prim glow(Vec3 at, double radius, int rgb, double intensity) {
            return new Prim(Kind.GLOW, at, radius, rgb, intensity, 0, null, null, null);
        }

        static Prim light(Vec3 at, int rgb, double intensity, double r0, double radius) {
            return new Prim(Kind.LIGHT, at, 0, rgb, intensity, 0, new double[] {r0, radius}, null, null);
        }

        static Prim ribbon(List<Vec3> pts, double[] inten, int core, double coreI, double coreW, int glow, double glowI,
                           double glowW) {
            return new Prim(Kind.PATH, pts.get(0), 0, core, 0, 0, new double[] {coreI, coreW, glow, glowI, glowW}, pts,
                    inten);
        }
    }

    /** The classic look at the clip's tick (realm55_ascension.classic): sprites, relics and squares, all added light. */
    public static List<Prim> classic(double tick, Pose pose) {
        List<Prim> out = new ArrayList<>();
        Held h = held(tick, pose);
        if (h != null) {
            double q = h.grow() < 1.0 ? new double[] {0.33, 0.66, 1.0}[Math.min(2, (int) (h.grow() * 3.0 - 1e-6))] : 1.0;
            double g = Math.min(h.glow(), 1.2);
            out.add(Prim.sprite(Kind.HALO, h.pos(), 0.55 + 0.6 * g, 0.55 * g));
            out.add(Prim.relic(0, h.pos(), h.size() * q, spin(tick / 20.0, 1)));
            for (int i = 0; i < 10; i++) {
                double age = ((tick + i * 1.7) % 10.0) / 10.0;
                Vec3 p = h.pos().add(-0.25 + 0.5 * hash2(i, 0, 301), age * 0.9, -0.25 + 0.5 * hash2(i, 1, 301));
                out.add(Prim.mote(p, 1.5 * PX, i % 3 == 0 ? GOLD_HI : GOLD, 0.8 * Math.sin(age * Math.PI) * Math.min(h.glow(), 1.0)));
            }
        }
        for (Orbiting o : orbit(tick, pose)) {
            out.add(Prim.sprite(Kind.HALO, o.pos(), 0.45, 0.35 * o.glow()));
            out.add(Prim.relic(o.index(), o.pos(), o.size(), spin(tick / 20.0, o.index())));
            for (int i = 1; i <= 3; i++) {
                out.add(Prim.mote(onRing(o, o.angle() - 0.16 * i, pose), 2.0 * PX, GOLD, 0.7 - 0.2 * i));
            }
        }
        Vec3 cw = chest(tick, pose);
        int it = (int) Math.floor(tick);
        if (it >= T_PRESS && it < T_PRESS + 5) {
            double k = new double[] {1.0, 1.0, 0.66, 0.4, 0.2}[it - T_PRESS];
            out.add(Prim.sprite(Kind.STAR, cw, 1.6 * k + 0.4, 1.0));
        }
        if (tick >= T_BURST) {
            double age = tick - T_BURST;
            if (age < 9) {
                double r = 0.5 + 0.55 * age;
                int tone = age < 3 ? GOLD_HI : age < 6 ? GOLD : GOLD_DEEP;
                for (int i = 0; i < 160; i++) {
                    double a = 2.0 * Math.PI * i / 160.0;
                    out.add(Prim.mote(cw.add(Math.cos(a) * r, 0.0, Math.sin(a) * r), 2.0 * PX, tone, 0.9));
                }
            }
            if (age < 14) {
                for (int i = 0; i < 24; i++) {
                    double a = 2.0 * Math.PI * i / 24.0 + 0.13 * (i % 3);
                    double v = 0.30 + 0.08 * (i % 4);
                    Vec3 p = cw.add(Math.cos(a) * v * age, 0.15 * age - 0.02 * age * age, Math.sin(a) * v * age);
                    out.add(Prim.mote(p, 2.5 * PX, i % 4 == 0 ? GOLD_HI : GOLD, 1.0 - age / 14.0));
                }
            }
        }
        return out;
    }

    /**
     * The realistic look (realm55_ascension.real_geometry and real_layers): the relics as geometry, then glows, lights
     * and ribbons through the shared pipeline.
     */
    public static List<Prim> realistic(double tick, Pose pose) {
        List<Prim> out = new ArrayList<>();
        Held h = held(tick, pose);
        List<Orbiting> orbiting = orbit(tick, pose);
        if (h != null) {
            out.add(Prim.relic(0, h.pos(), h.size(), spin(tick / 20.0, 1)));
        }
        for (Orbiting o : orbiting) {
            out.add(Prim.relic(o.index(), o.pos(), o.size(), spin(tick / 20.0, o.index())));
        }
        if (h != null) {
            out.add(Prim.glow(h.pos(), 0.22 + 0.18 * h.glow(), GOLD_HI, 1.6 * h.glow() * h.grow()));
            out.add(Prim.light(h.pos(), GOLD, 0.9 * h.glow() * h.grow(), 1.2, 6.0));
        }
        for (Orbiting o : orbiting) {
            out.add(Prim.glow(o.pos(), 0.14, GOLD_HI, 1.2 * o.glow()));
            List<Vec3> pts = new ArrayList<>();
            double[] inten = new double[9];
            for (int i = 0; i < 9; i++) {
                pts.add(onRing(o, o.angle() - 0.09 * i, pose));
                inten[i] = 1.0 - i / 9.0;
            }
            out.add(Prim.ribbon(pts, inten, GOLD_HI, 1.4 * o.glow(), 0.012, GOLD, 0.35 * o.glow(), 0.06));
        }
        Vec3 cw = chest(tick, pose);
        int it = (int) Math.floor(tick);
        if (it >= T_PRESS && it < T_PRESS + 8) {
            double k = Math.exp(-(tick - T_PRESS) / 2.2);
            out.add(Prim.glow(cw, 0.9, GOLD_HI, 9.0 * k));
            out.add(Prim.light(cw, GOLD, 4.0 * k, 2.0, 12.0));
        }
        if (tick >= T_BURST) {
            double age = tick - T_BURST;
            if (age < 10) {
                double r = 0.5 + 0.55 * age;
                double k = 1.0 - age / 10.0;
                List<Vec3> pts = new ArrayList<>();
                double[] inten = new double[49];
                for (int i = 0; i < 49; i++) {
                    double a = 2.0 * Math.PI * i / 48.0;
                    pts.add(cw.add(Math.cos(a) * r, 0.0, Math.sin(a) * r));
                    inten[i] = k;
                }
                out.add(Prim.ribbon(pts, inten, GOLD_HI, 1.6, 0.02, GOLD, 0.5, 0.12));
                out.add(Prim.light(cw, GOLD, 2.0 * k, 2.5, 12.0));
            }
            if (age < 16) {
                for (int i = 0; i < 40; i++) {
                    double a = 2.0 * Math.PI * i / 40.0 + 0.21 * (i % 5);
                    double v = 0.26 + 0.05 * (i % 6);
                    Vec3 p = cw.add(Math.cos(a) * v * age, 0.14 * age - 0.018 * age * age, Math.sin(a) * v * age);
                    out.add(Prim.glow(p, 0.05, GOLD_HI, 2.2 * (1.0 - age / 16.0)));
                }
            }
        }
        return out;
    }

    /** The halo behind a relic (16 x 16, RGBA 0..1): diamond steps in three tones and four short rays. */
    public static float[][] halo() {
        int n = 16;
        float[][] out = new float[n * n][];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                double x = i - (n - 1) / 2.0;
                double y = j - (n - 1) / 2.0;
                double d = Math.abs(x) + Math.abs(y);
                float[] c = {0, 0, 0, 0};
                if (d < n * 0.45) c = rgba(GOLD_DEEP, 0.35F);
                if (d < n * 0.32) c = rgba(GOLD, 0.6F);
                if (d < n * 0.18) c = rgba(GOLD_HI, 0.9F);
                if ((Math.abs(x) < 0.6 || Math.abs(y) < 0.6) && d < n * 0.5 && c[3] < 0.5F) c = rgba(GOLD, 0.5F);
                out[j * n + i] = c;
            }
        }
        return out;
    }

    /** The press's eight-point star (32 x 32, RGBA 0..1): a white core, gold and deep gold rays. */
    public static float[][] star() {
        int n = 32;
        float[][] out = new float[n * n][];
        double[][] steps = {{2.6, n * 0.5, GOLD_DEEP, 0.45}, {1.6, n * 0.42, GOLD, 0.75}, {0.7, n * 0.3, GOLD_HI, 1.0}};
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                double x = i - (n - 1) / 2.0;
                double y = j - (n - 1) / 2.0;
                double ax = Math.min(Math.abs(x), Math.abs(y));
                double ln = Math.max(Math.abs(x), Math.abs(y));
                double diag = Math.abs(Math.abs(x) - Math.abs(y)) / Math.sqrt(2.0);
                double dl = (Math.abs(x) + Math.abs(y)) / Math.sqrt(2.0);
                float[] c = {0, 0, 0, 0};
                for (double[] s : steps) {
                    boolean m = (ax < s[0] && ln < s[1]) || (diag < s[0] * 0.8 && dl < s[1] * 0.7);
                    if (m && c[3] < s[3]) c = rgba((int) s[2], (float) s[3]);
                }
                if (Math.hypot(x, y) < n * 0.13) c = rgba(WHITE_GOLD, 1.0F);
                out[j * n + i] = c;
            }
        }
        return out;
    }

    static float[] rgba(int rgb, float a) {
        return new float[] {((rgb >> 16) & 255) / 255.0F, ((rgb >> 8) & 255) / 255.0F, (rgb & 255) / 255.0F, a};
    }

    /** The integer hash every realm effect shares (heaven_static.glsl, HeavenSky55): 0..1. */
    static double hash2(int ix, int iy, int seed) {
        int h = ix * 374761393 + iy * 668265263 + seed * 2147483647;
        h = (h ^ (h >>> 13)) * 1274126177;
        h = h ^ (h >>> 16);
        return (h & 0xFFFFFF) / 16777216.0;
    }

    static double[] axis(char ax, double degrees) {
        double a = Math.toRadians(degrees);
        double c = Math.cos(a);
        double s = Math.sin(a);
        return switch (ax) {
            case 'x' -> new double[] {1, 0, 0, 0, c, -s, 0, s, c};
            case 'y' -> new double[] {c, 0, s, 0, 1, 0, -s, 0, c};
            default -> new double[] {c, -s, 0, s, c, 0, 0, 0, 1};
        };
    }

    static double[] mul(double[] a, double[] b) {
        double[] out = new double[9];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                out[r * 3 + c] = a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c];
            }
        }
        return out;
    }
}
