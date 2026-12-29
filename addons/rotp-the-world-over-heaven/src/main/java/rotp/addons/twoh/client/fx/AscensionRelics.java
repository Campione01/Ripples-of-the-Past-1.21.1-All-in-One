package rotp.addons.twoh.client.fx;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The rite of the whole Saint's Corpse (ADDENDUM-55 section 5, ruling 6; REALM-FX.md 11.5), the choreography both looks
 * share, as a function of the clip's tick: the heart offered on the right palm at tick 4 (growing in three steps over 3
 * ticks), raised and glowing from tick 19; the other nine parts appearing every 2 ticks from 19 on a ring of 1.7 blocks
 * around the raised hand's height, leaning 18 degrees toward the user's front, turning from half a turn to a turn a
 * second; from 40 they spiral into the chest and from 43 the heart follows them out of the raised hand, all gone at 47.5;
 * at 48 the press with the flash; at 51 the burst. The parts are the corpse's own items ({@link CorpseRelicItems}, drawn by
 * AscensionClassic); each is in a ball of golden light.
 * The awakening of the Stand has the flash alone, weaker. Positions come from the baked clip (AscensionPalms). Reference:
 * realm/tools/realm55_ascension.py (held_state, orbit_states, chest_world, screen_flash).
 */
@OnlyIn(Dist.CLIENT)
public final class AscensionRelics {
    public static final int T_OFFER = 4;
    public static final int T_RAISE = 19;
    public static final int T_HELD_END = 40;
    /** The heart leaves the raised hand, before the arm comes down. */
    private static final int T_HEART_LEAVES = 43;
    /** All ten parts are in the breast. */
    private static final double T_PARTS_IN = 47.5;
    public static final int T_PRESS = 48;
    public static final int T_BURST = 51;
    /** The user's own aura breaks out with the burst, larger than usual, and is its usual self again at this tick. */
    public static final int T_AURA_USUAL = 70;
    private static final double AURA_OUT_TICKS = 2.0;
    /** The flash of an awakening against the rite's. */
    public static final float AWAKENING_FLASH = 0.4F;
    public static final int RELICS = 10;
    /** The largest side of the heart, of the other parts, and of the eyes and ears, in blocks. */
    private static final double HEART_BLOCKS = 0.5;
    private static final double PART_BLOCKS = 0.45;
    private static final double SMALL_PART_BLOCKS = 0.35;
    /** The heart's way into the breast bends toward this point, seen from the breast: straight it would go through the face. */
    private static final double HEART_BY_RIGHT_BLOCKS = 0.40;
    private static final double HEART_BY_UP_BLOCKS = 0.75;
    private static final double HEART_BY_BEFORE_BLOCKS = 0.95;
    /** Both eyes and the ears are the last of {@link CorpseRelicItems}. */
    private static final int FIRST_SMALL_PART = 7;
    private static final int LEFT_EYE = 7;
    private static final int RIGHT_EYE = 8;
    /** So far a part rocks to each side. */
    private static final double ROCK_DEGREES = 25.0;
    /** So far behind the middle of a part, in its largest sides, nothing of its light lies on the part itself. */
    private static final double LIGHT_BEHIND = 0.6;
    /** So far behind a part runs the realistic light of its way. */
    private static final double TRAIL_BEHIND_BLOCKS = 0.28;
    /** Realistic: how strong the balls of light round the parts are. */
    private static final double BALL_STRENGTH = 0.45;
    /** Realistic: deep gold, and a paler ball in it; the radii in largest sides of the part, the light through their middles. */
    private static final double BALL_RADIUS = 1.05;
    private static final double BALL_LIGHT = 1.25;
    private static final double BALL_CORE_RADIUS = 0.85;
    private static final double BALL_CORE_LIGHT = 0.45;
    /** Pixels: the radius in largest sides of the part. */
    private static final double BALL_PIXEL_RADIUS = 0.87;
    static final int BALL_TEXELS = 24;

    /**
     * A disc of the pixel ball: its share of the ball's radius, its gold, how much of that is added to the ground as light
     * and how much of the ground it covers after that. Gold that only covers is brown on the realm's violet, gold that is
     * only added is pink there.
     */
    private record Disc(double reach, int gold, float light, float cover) {}

    /** Pixels: the outermost two texels, faint light alone; its gold has more green, or it is pink on the violet. */
    private static final Disc BALL_FADE = new Disc(1.0, 0xFFE000, 0.085F, 0.0F);
    /** Pixels, from the rim inward; the steps differ little, or a ring is seen. */
    private static final Disc[] BALL_DISCS = {BALL_FADE,
        new Disc(0.8333, 0xFFC400, 0.20F, 0.27F), new Disc(0.6917, 0xFFC808, 0.28F, 0.27F), new Disc(0.55, 0xFFD838, 0.37F, 0.26F)};
    /** An eye is pale gold itself: with a weaker ball its outline is seen. */
    private static final Disc[] EYE_BALL_DISCS = {BALL_FADE,
        new Disc(0.8333, 0xFFC400, 0.09F, 0.25F), new Disc(0.6917, 0xFFC400, 0.12F, 0.27F)};
    /** Pixels: so much of its strength a ball has lost when its part goes into the breast, where all ten lie over each other. */
    private static final double BALL_PIXEL_WANES = 0.7;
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

    /** The user's feet, body yaw in degrees and model scales. Relic sizes and ring radii stay in blocks. */
    public record Pose(Vec3 feet, float yaw, float widthScale, float heightScale) {
        Vec3 left() {
            double y = Math.toRadians(yaw);
            return new Vec3(Math.cos(y), 0.0, Math.sin(y));
        }

        Vec3 front() {
            double y = Math.toRadians(yaw);
            return new Vec3(-Math.sin(y), 0.0, Math.cos(y));
        }

        Vec3 world(float[] modelPx) {
            return AscensionPalms.world(feet, yaw, widthScale, heightScale, modelPx);
        }
    }

    /**
     * The relic in the hand: where, its largest side in blocks, its glow (0..1.3), how grown (0..1) and how far it has gone
     * from the hand into the breast (0..1).
     */
    public record Held(Vec3 pos, double size, double glow, double grow, double gone) {}

    /** One of the other nine: its index (1..9), where, size, glow, its angle on the ring and the ring's radius now. */
    public record Orbiting(int index, Vec3 pos, double size, double glow, double angle, double radius) {}

    public static Held held(double tick, Pose pose) {
        if (tick < T_OFFER || tick >= T_PARTS_IN) {
            return null;
        }
        double grow = Math.min(1.0, (tick - T_OFFER) / 3.0);
        double size = HEART_BLOCKS * grow;
        // the heart is as high as it is large: its foot stands on the palm
        Vec3 p = pose.world(AscensionPalms.at(AscensionPalms.RIGHT, Math.min(tick, T_HEART_LEAVES))).add(0.0, size / 2.0, 0.0)
                .add(pose.front().scale(0.04));
        double gone = smooth((tick - T_HEART_LEAVES) / (T_PARTS_IN - T_HEART_LEAVES));
        if (gone > 0.0) {
            Vec3 breast = pose.world(AscensionPalms.at(AscensionPalms.CHEST, tick));
            Vec3 by = breast.add(pose.left().scale(-HEART_BY_RIGHT_BLOCKS * pose.widthScale()))
                    .add(0.0, HEART_BY_UP_BLOCKS * pose.heightScale(), 0.0)
                    .add(pose.front().scale(HEART_BY_BEFORE_BLOCKS * pose.widthScale()));
            p = p.lerp(by, gone).lerp(by.lerp(breast, gone), gone);
            size *= 1.0 - 0.5 * gone;
        }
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
        return new Held(p, size, g, grow, gone);
    }

    public static List<Orbiting> orbit(double tick, Pose pose) {
        List<Orbiting> out = new ArrayList<>();
        if (tick < T_RAISE) {
            return out;
        }
        Vec3 cw = pose.world(AscensionPalms.at(AscensionPalms.CHEST, Math.min(tick, 50.0)));
        Vec3 center0 = pose.feet().add(0.0, ORBIT_UP * PX * pose.heightScale(), 0.0);
        double s = (Math.min(tick, T_PARTS_IN) - T_RAISE) / 20.0;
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
            double u = tick < T_HELD_END ? 0.0 : Math.min(1.0, (tick - T_HELD_END) / (T_PARTS_IN - T_HELD_END));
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
            double size = k + 1 >= FIRST_SMALL_PART ? SMALL_PART_BLOCKS : PART_BLOCKS;
            out.add(new Orbiting(k + 1, p, size * grow * (1.0 - 0.5 * ease), 0.6 + 0.6 * ease, ang, r));
        }
        return out;
    }

    /** How much of the user's own aura there is, 0 to 1: none until the burst. */
    public static float aura(double tick) {
        return smooth((tick - T_BURST) / AURA_OUT_TICKS);
    }

    /** What is still there of an aura that was up when the rite began: gone by the time the heart is offered. */
    public static float auraLeft(double tick) {
        return 1.0F - smooth(tick / T_OFFER);
    }

    /** How much larger than usual it is from the burst on, 1 at first and 0 from {@link #T_AURA_USUAL} on. */
    public static float auraLarger(double tick) {
        return 1.0F - smooth((tick - T_BURST) / (T_AURA_USUAL - T_BURST));
    }

    private static float smooth(double x) {
        double k = Math.min(Math.max(x, 0.0), 1.0);
        return (float) (k * k * (3.0 - 2.0 * k));
    }

    /** Where the parts go in and the press lands: the chest's front, a little before it. */
    public static Vec3 chest(double tick, Pose pose) {
        return pose.world(AscensionPalms.at(AscensionPalms.CHEST, tick)).add(pose.front().scale(0.05));
    }

    /** The chest from which the flash comes; at an awakening the user stands as they stood. */
    private static Vec3 pressed(double tick, Pose pose, boolean rite) {
        return chest(rite ? tick : 0.0, pose);
    }

    /** How strong the flash is, of which there is one in both. */
    public static float flashOf(boolean rite) {
        return rite ? 1.0F : AWAKENING_FLASH;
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

    /**
     * A part of the corpse to be drawn: {@code index} as in {@link CorpseRelicItems}, the middle of its model, its largest
     * side in blocks and how it is turned (row-major 3 x 3).
     */
    public record Relic(int index, Vec3 at, double size, double[] turned) {}

    /**
     * The parts there are at the clip's tick.
     *
     * @param eye   the camera, toward which the parts show their picture
     * @param steps the heart grows in three steps, as the pixel look has it
     */
    public static List<Relic> relics(double tick, Pose pose, Vec3 eye, boolean steps) {
        List<Relic> out = new ArrayList<>();
        Held h = held(tick, pose);
        if (h != null) {
            out.add(new Relic(0, h.pos(), steps ? steppedSize(h) : h.size(), turned(tick / 20.0, 1, h.pos(), eye)));
        }
        for (Orbiting o : orbit(tick, pose)) {
            out.add(new Relic(o.index(), o.pos(), o.size(), turned(tick / 20.0, o.index(), o.pos(), eye)));
        }
        return out;
    }

    /** The heart's largest side as the pixel look has it, which lets it grow in three steps. */
    private static double steppedSize(Held h) {
        double q = h.grow() < 1.0 ? new double[] {0.33, 0.66, 1.0}[Math.min(2, (int) (h.grow() * 3.0 - 1e-6))] : 1.0;
        return h.size() * q;
    }

    /** Realistic: how strong a part's ball is, by the part's own glow. */
    private static double ballStrength(double glow) {
        return BALL_STRENGTH * (0.75 + 0.25 * Math.min(glow, 1.2));
    }

    /** The ball round a part, realistic: the shader keeps most of its light behind the part. */
    private static void addBall(List<Prim> out, Vec3 at, double size, double glow, boolean ofEye) {
        double k = ballStrength(glow);
        out.add(Prim.ball(at, BALL_RADIUS * size, GOLD_DEEP, BALL_LIGHT * k));
        // an eye is pale gold itself: with less light in the middle its outline is seen
        if (!ofEye) out.add(Prim.ball(at, BALL_CORE_RADIUS * size, GOLD_HI, BALL_CORE_LIGHT * k));
    }

    private static boolean isEye(Orbiting part) {
        return part.index() == LEFT_EYE || part.index() == RIGHT_EYE;
    }

    /** The ball round a part in pixels: added light and thin gold, both behind the part and as large as seen at it. */
    private static void addPixelBall(List<Prim> out, Vec3 at, Vec3 eye, double size, double strength, boolean ofEye) {
        double far = at.distanceTo(eye);
        // from within the ball there is nothing to see of it
        if (far <= BALL_PIXEL_RADIUS * size) return;
        double back = LIGHT_BEHIND * size;
        double wide = 2.0 * BALL_PIXEL_RADIUS * size * (1.0 + back / far);
        Vec3 behind = behind(at, eye, back);
        out.add(Prim.sprite(ofEye ? Kind.EYE_BALL_LIGHT : Kind.BALL_LIGHT, behind, wide, strength));
        out.add(Prim.sprite(ofEye ? Kind.EYE_BALL : Kind.BALL, behind, wide, strength));
    }

    /** The same point of the picture, {@code blocks} further from the eye: light there stands round a part, not on it. */
    private static Vec3 behind(Vec3 at, Vec3 eye, double blocks) {
        Vec3 ray = at.subtract(eye);
        double far = ray.length();
        return far < 1e-3 ? at : at.add(ray.scale(blocks / far));
    }

    /**
     * How a part at {@code at} is turned at t seconds (row-major 3 x 3): its front to the eye, level, rocking about y and x,
     * a fixed lean about z. The parts are flat pictures, turned all the way round they would be seen from their edge.
     */
    public static double[] turned(double t, int seed, Vec3 at, Vec3 eye) {
        double toEye = Math.toDegrees(Math.atan2(eye.x - at.x, eye.z - at.z));
        double[] a = axis('y', toEye + ROCK_DEGREES * Math.sin(0.9 * t + seed));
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

    public enum Kind { BALL, EYE_BALL, BALL_LIGHT, EYE_BALL_LIGHT, STAR, MOTE, GLOW, LIGHT, PATH }

    /**
     * One drawn light. BALL: in pixels a camera-facing sprite of see-through gold, {@code size} blocks wide, {@code amount}
     * how much of its own cover it has; realistic a ball of light, radius {@code size}, colour {@code rgb}, intensity
     * {@code amount} through its middle. EYE_BALL: in pixels the one round an eye. BALL_LIGHT, EYE_BALL_LIGHT: in pixels the
     * light added under these two.
     * STAR: a camera-facing pixel sprite of {@code size} blocks, {@code amount} its strength (added light). MOTE: a camera-facing square of {@code size} blocks, colour
     * {@code rgb}, opacity {@code amount}, added. GLOW: a realistic glowing point, radius {@code size}, colour {@code rgb}
     * (sRGB, linear when emitted), intensity {@code amount}. LIGHT: a light thrown on the scene, colour, intensity, params {r0, radius}. PATH: a ribbon
     * through {@code path} with {@code inten} at each point, core colour {@code rgb}, params {core intensity, core
     * width, glow colour, glow intensity, glow width}.
     */
    public record Prim(Kind kind, Vec3 at, double size, int rgb, double amount, double[] params, List<Vec3> path,
                       double[] inten) {
        static Prim sprite(Kind kind, Vec3 at, double size, double strength) {
            return new Prim(kind, at, size, 0, strength, null, null, null);
        }

        static Prim mote(Vec3 at, double size, int rgb, double alpha) {
            return new Prim(Kind.MOTE, at, size, rgb, alpha, null, null, null);
        }

        static Prim ball(Vec3 at, double radius, int rgb, double intensity) {
            return new Prim(Kind.BALL, at, radius, rgb, intensity, null, null, null);
        }

        static Prim glow(Vec3 at, double radius, int rgb, double intensity) {
            return new Prim(Kind.GLOW, at, radius, rgb, intensity, null, null, null);
        }

        static Prim light(Vec3 at, int rgb, double intensity, double r0, double radius) {
            return new Prim(Kind.LIGHT, at, 0, rgb, intensity, new double[] {r0, radius}, null, null);
        }

        static Prim ribbon(List<Vec3> pts, double[] inten, int core, double coreI, double coreW, int glow, double glowI,
                           double glowW) {
            return new Prim(Kind.PATH, pts.get(0), 0, core, 0, new double[] {coreI, coreW, glow, glowI, glowW}, pts, inten);
        }
    }

    /**
     * The classic look at the clip's tick (realm55_ascension.classic): sprites and squares, the balls round the parts see-through,
     * the rest added light.
     *
     * @param eye  the camera, as seen from which most of the light round a part lies behind it
     * @param rite false: the awakening, of which the flash at the press is all there is
     */
    public static List<Prim> classic(double tick, Pose pose, Vec3 eye, boolean rite) {
        List<Prim> out = new ArrayList<>();
        Held h = rite ? held(tick, pose) : null;
        if (h != null) {
            double back = LIGHT_BEHIND * h.size();
            addPixelBall(out, h.pos(), eye, steppedSize(h), 1.0 - BALL_PIXEL_WANES * h.gone(), false);
            for (int i = 0; i < 10; i++) {
                double age = ((tick + i * 1.7) % 10.0) / 10.0;
                Vec3 p = h.pos().add(-0.25 + 0.5 * hash2(i, 0, 301), age * 0.9, -0.25 + 0.5 * hash2(i, 1, 301));
                out.add(Prim.mote(behind(p, eye, back), 1.5 * PX, i % 3 == 0 ? GOLD_HI : GOLD,
                        0.5 * Math.sin(age * Math.PI) * Math.min(h.glow(), 1.0) * (1.0 - h.gone())));
            }
        }
        for (Orbiting o : rite ? orbit(tick, pose) : List.<Orbiting>of()) {
            double back = LIGHT_BEHIND * o.size();
            addPixelBall(out, o.pos(), eye, o.size(), 1.0 - BALL_PIXEL_WANES * (1.0 - o.radius() / ORBIT_R), isEye(o));
            for (int i = 1; i <= 3; i++) {
                out.add(Prim.mote(behind(onRing(o, o.angle() - 0.16 * i, pose), eye, back), 2.0 * PX, GOLD, 0.7 - 0.2 * i));
            }
        }
        Vec3 cw = pressed(tick, pose, rite);
        int it = (int) Math.floor(tick);
        if (it >= T_PRESS && it < T_PRESS + 5) {
            double k = new double[] {1.0, 1.0, 0.66, 0.4, 0.2}[it - T_PRESS];
            out.add(Prim.sprite(Kind.STAR, cw, 1.6 * k + 0.4, flashOf(rite)));
        }
        if (rite && tick >= T_BURST) {
            double age = tick - T_BURST;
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
     * The realistic look (realm55_ascension.real_layers): balls of light, glows, lights and ribbons through the shared pipeline.
     *
     * @param eye  the camera, as seen from which the light of a part's way lies behind it
     * @param rite false: the awakening, of which the flash at the press is all there is
     */
    public static List<Prim> realistic(double tick, Pose pose, Vec3 eye, boolean rite) {
        List<Prim> out = new ArrayList<>();
        Held h = rite ? held(tick, pose) : null;
        if (h != null) {
            addBall(out, h.pos(), h.size(), h.glow(), false);
            out.add(Prim.light(h.pos(), GOLD, 0.9 * h.glow() * h.grow(), 1.2, 6.0));
        }
        for (Orbiting o : rite ? orbit(tick, pose) : List.<Orbiting>of()) {
            addBall(out, o.pos(), o.size(), o.glow(), isEye(o));
            List<Vec3> pts = new ArrayList<>();
            double[] inten = new double[9];
            for (int i = 0; i < 9; i++) {
                pts.add(behind(onRing(o, o.angle() - 0.09 * i, pose), eye, TRAIL_BEHIND_BLOCKS));
                // it begins where the part ends
                inten[i] = i < 2 ? 0.0 : 1.0 - i / 9.0;
            }
            out.add(Prim.ribbon(pts, inten, GOLD_HI, 1.4 * o.glow(), 0.012, GOLD, 0.35 * o.glow(), 0.06));
        }
        Vec3 cw = pressed(tick, pose, rite);
        int it = (int) Math.floor(tick);
        if (it >= T_PRESS && it < T_PRESS + 8) {
            double k = Math.exp(-(tick - T_PRESS) / 2.2) * flashOf(rite);
            out.add(Prim.glow(cw, 0.9, GOLD_HI, 9.0 * k));
            out.add(Prim.light(cw, GOLD, 4.0 * k, 2.0, 12.0));
        }
        if (rite && tick >= T_BURST) {
            double age = tick - T_BURST;
            if (age < 10) {
                out.add(Prim.light(cw, GOLD, 2.0 * (1.0 - age / 10.0), 2.5, 12.0));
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

    /**
     * The ball round a part in pixels (RGBA 0..1): discs of gold in each other, a little stronger toward the part.
     *
     * @param ofEye the one round an eye
     * @param light true: the light that is added first, else the gold that covers
     */
    public static float[][] ball(boolean ofEye, boolean light) {
        int n = BALL_TEXELS;
        float[][] out = new float[n * n][];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                double r = Math.hypot(i - (n - 1) / 2.0, j - (n - 1) / 2.0) / (n / 2.0);
                float[] c = new float[4];
                for (Disc disc : ofEye ? EYE_BALL_DISCS : BALL_DISCS) {
                    if (r < disc.reach()) c = rgba(disc.gold(), light ? disc.light() : disc.cover());
                }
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
