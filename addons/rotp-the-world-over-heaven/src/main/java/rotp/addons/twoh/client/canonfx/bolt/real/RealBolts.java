package rotp.addons.twoh.client.canonfx.bolt.real;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.bolt.ClusterCasts;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;

/**
 * The realistic version of the lightning (CANON-FX.md 12.4.1): a fractal channel of light on the classic route, its
 * light thrown round, the scorch, embers, sparks and dust where it struck. The classic version keeps the state (which
 * bolts may be drawn, their ages) and, while this draws, hands each bolt it would draw this frame to {@link #submit}
 * (from the bolt renderer and from its list of bolts with no entity) instead of drawing it; the realistic step after the
 * frame is {@link #collect}, the clear path {@link #clear}. The channel is drawn for the bolts handed over this frame,
 * the {@link #CAP} newest; the ground marks outlive the bolt entity, so each strike seen ({@link #mark}, over the channel
 * cap too) is remembered here for 3 s and the {@link #MARKS_CAP} newest are drawn (CANON-FX.md 13.3). A cluster cast's
 * centre flash ({@link ClusterCasts}) is one white light, glow and ground glow per cast, then shimmering air.
 */
@OnlyIn(Dist.CLIENT)
public final class RealBolts implements RealFxItem {
    public static final RealBolts INSTANCE = new RealBolts();
    public static final int CAP = 12;
    public static final int MARKS_CAP = 32;
    static final float CAST_LIGHT_HEIGHT = 2.0F;
    static final float CAST_LIGHT_I = 4.0F;
    static final float CAST_LIGHT_R0 = 2.0F;
    static final float CAST_LIGHT_REACH = 14.0F;
    static final float CAST_LIGHT_RMAX = 24.0F;
    static final float CAST_GLOW_I = 9.0F;
    static final float CAST_GROUND_I = 2.2F;
    static final float CAST_HEAT = 1.4F;
    static final float SPARK_CORE_I = 5.0F;
    static final float SPARK_GLOW_I = 0.25F;
    static final float SPARK_CORE_W = 0.012F;
    static final float SPARK_GLOW_W = 0.05F;

    private static final class Strike {
        final Vec3 ground;
        final long seed;
        final boolean red;
        final float first;
        float skyOffsetX;
        float skyOffsetZ;
        private List<RealBoltShape.Path> first0;
        private List<RealBoltShape.Path> restrike1;

        Strike(Vec3 ground, long seed, boolean red, float first, float skyOffsetX, float skyOffsetZ) {
            this.ground = ground;
            this.seed = seed;
            this.red = red;
            this.first = first;
            this.skyOffsetX = skyOffsetX;
            this.skyOffsetZ = skyOffsetZ;
        }

        /** The channel before (0) or from (1) the restrike, made once. */
        List<RealBoltShape.Path> channel(int restrike) {
            if (restrike == 0) {
                if (first0 == null) {
                    first0 = RealBoltShape.channel(seed, 0, skyOffsetX, skyOffsetZ);
                }
                return first0;
            }
            if (restrike1 == null) {
                restrike1 = RealBoltShape.channel(seed, 1, skyOffsetX, skyOffsetZ);
            }
            return restrike1;
        }
    }

    private static final Map<Integer, Strike> STRIKES = new HashMap<>();
    private static final Set<Integer> THIS_FRAME = new HashSet<>();
    private static int drawn;
    private static int marks;

    private RealBolts() {}

    /**
     * A bolt the classic version would draw this frame: its key (the entity id, or the negative key of a bolt with no
     * entity), its ground point, seed, colour, and its age at {@code now} (TwohBolts.now(): FxClock ticks with the
     * partial tick). May be called twice in a frame (a shader pack's shadow pass draws entities too).
     */
    public static void submit(int key, Vec3 ground, long seed, boolean red, float age, float now) {
        submit(key, ground, seed, red, age, now, 0.0F, 0.0F);
    }

    /** A slanted bolt (a cluster cast's): its sky end lies (skyOffsetX, 80, skyOffsetZ) from the ground point. */
    public static void submit(int key, Vec3 ground, long seed, boolean red, float age, float now,
            float skyOffsetX, float skyOffsetZ) {
        Strike s = STRIKES.get(key);
        if (s == null || s.seed != seed) {
            STRIKES.put(key, new Strike(ground, seed, red, now - age, skyOffsetX, skyOffsetZ));
        }
        else if (s.skyOffsetX != skyOffsetX || s.skyOffsetZ != skyOffsetZ) {
            s.skyOffsetX = skyOffsetX;
            s.skyOffsetZ = skyOffsetZ;
            s.first0 = null;
            s.restrike1 = null;
        }
        THIS_FRAME.add(key);
    }

    /** A strike seen, its channel drawn or not: its ground marks are remembered from its first sight. */
    public static void mark(int key, Vec3 ground, long seed, boolean red, float age, float now) {
        Strike s = STRIKES.get(key);
        if (s == null || s.seed != seed) {
            STRIKES.put(key, new Strike(ground, seed, red, now - age, 0.0F, 0.0F));
        }
    }

    @Override
    public RealFx.Item item() {
        return RealFx.Item.BOLTS;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return !STRIKES.isEmpty() || ClusterCasts.remembered() > 0;
    }

    @Override
    public void collect(RealFxFrame frame) {
        render(new FrameSink(frame), frame.now());
    }

    /** This frame's channels and the remembered ground marks, then the frame's hand-over is forgotten. */
    public static void render(ElectricSink out, float now) {
        Iterator<Map.Entry<Integer, Strike>> it = STRIKES.entrySet().iterator();
        while (it.hasNext()) {
            if (now - it.next().getValue().first >= RealBoltTimeline.SCORCH_LIFE) {
                it.remove();
            }
        }
        List<Map.Entry<Integer, Strike>> order = new ArrayList<>(STRIKES.entrySet());
        order.sort((a, b) -> Float.compare(b.getValue().first, a.getValue().first));
        drawn = 0;
        marks = 0;
        for (int i = 0; i < order.size() && i < MARKS_CAP; i++) {
            Strike s = order.get(i).getValue();
            float age = now - s.first;
            RealBoltTimeline.Style st = s.red ? RealBoltTimeline.RED : RealBoltTimeline.YELLOW;
            if (drawn < CAP && THIS_FRAME.contains(order.get(i).getKey()) && age < RealBoltTimeline.CHANNEL_TICKS) {
                channel(out, s, st, age);
                drawn++;
            }
            ground(out, s, age);
            marks++;
        }
        for (ClusterCasts.Cast cast : ClusterCasts.showing(now)) {
            castFlash(out, cast, cast.flashAge(now));
        }
        THIS_FRAME.clear();
    }

    /**
     * A cast's centre flash (the lane's a50_proto real_centre_flash): one white light 2 blocks up and a white glow at 1
     * block while it lasts, the ground round the centre glowing white, then the air over the area shimmering.
     */
    static void castFlash(ElectricSink out, ClusterCasts.Cast cast, float age) {
        if (age < 0.0F) {
            return;
        }
        double cx = cast.centre().x;
        double cy = cast.centre().y;
        double cz = cast.centre().z;
        float radius = Math.max(cast.radius(), 1.0F);
        if (age < ClusterCasts.FLASH_TICKS) {
            float k = (float) Math.exp(-age / 2.0);
            // white with a little of the bolts' set colour (largest channel 1)
            float[] set = (cast.red() ? RealBoltTimeline.RED : RealBoltTimeline.YELLOW).glow();
            float[] col = new float[3];
            for (int i = 0; i < 3; i++) {
                col[i] = 0.85F + 0.15F * set[i];
            }
            out.light(cx, cy + CAST_LIGHT_HEIGHT, cz, col[0], col[1], col[2], CAST_LIGHT_I * k, CAST_LIGHT_R0,
                    Math.min(CAST_LIGHT_RMAX, radius + CAST_LIGHT_REACH));
            out.glow(cx, cy + 1.0, cz, 1.4F + 0.2F * radius, 1.0F, 1.0F, 1.0F,
                    CAST_GLOW_I * (float) Math.exp(-age / 1.5));
            float w = CAST_GROUND_I * k;
            float c = 0.8F * k;
            out.surfaceGlow(cx, cy, cz, radius * 2.6F, 0.6F, new float[] {
                    w, w, w, 0.55F * radius,
                    col[0] * c, col[1] * c, col[2] * c, radius,
                    0.0F, 0.0F, 0.0F, 1.0F}, 1.0F);
        }
        if (age < ClusterCasts.SHIMMER_TICKS) {
            out.heat(cx - radius, cy, cz - radius, cx + radius, cy + 3.0, cz + radius,
                    CAST_HEAT * (1.0F - age / ClusterCasts.SHIMMER_TICKS), age);
        }
    }

    static void channel(ElectricSink out, Strike s, RealBoltTimeline.Style st, float age) {
        RealBoltTimeline.Levels lv = RealBoltTimeline.levels(age);
        float[] core = st.core();
        float[] glow = st.glow();
        float[] tint = st.tint();
        double gx = s.ground.x;
        double gy = s.ground.y;
        double gz = s.ground.z;
        for (RealBoltShape.Path p : s.channel(RealBoltTimeline.restrike(age))) {
            double[][] pts = p.points();
            float[] in = p.intensity();
            if (lv.core() > 0.0F) {
                for (int j = 0; j + 1 < pts.length; j++) {
                    double[] a = pts[j];
                    double[] b = pts[j + 1];
                    out.ribbon(gx + a[0], gy + a[1], gz + a[2], gx + b[0], gy + b[1], gz + b[2],
                            core[0], core[1], core[2], RealBoltTimeline.CORE_I * lv.core(), st.coreW(),
                            glow[0], glow[1], glow[2], 0.0F, st.glowW(), 0.0F, 0.0F, 0.0F, 0.0F, in[j], in[j + 1]);
                }
            }
            if (lv.glow() > 0.0F) {
                int[] idx = RealBoltShape.coarse(pts.length);
                for (int j = 0; j + 1 < idx.length; j++) {
                    double[] a = pts[idx[j]];
                    double[] b = pts[idx[j + 1]];
                    out.ribbon(gx + a[0], gy + a[1], gz + a[2], gx + b[0], gy + b[1], gz + b[2],
                            core[0], core[1], core[2], 0.0F, st.coreW(),
                            glow[0], glow[1], glow[2], st.glowI() * lv.glow(), st.glowW(),
                            tint[0], tint[1], tint[2], st.tintA() * lv.glow(), in[idx[j]], in[idx[j + 1]]);
                }
            }
        }
        if (lv.core() > 0.0F) {
            out.glow(gx, gy + 0.12, gz, RealBoltTimeline.FLASH_RADIUS, core[0], core[1], core[2],
                    RealBoltTimeline.FLASH_I * lv.core());
        }
        if (lv.light() > 0.0F) {
            float[] lc = st.lightColour();
            out.light(gx, gy + RealBoltTimeline.LIGHT_HEIGHT, gz, lc[0], lc[1], lc[2], st.light() * lv.light(),
                    RealBoltTimeline.LIGHT_R0, RealBoltTimeline.LIGHT_RMAX);
        }
    }

    static void ground(ElectricSink out, Strike s, float age) {
        double gx = s.ground.x;
        double gy = s.ground.y;
        double gz = s.ground.z;
        if (RealBoltTimeline.groundPass(age)) {
            out.scorch(gx, gy, gz, RealBoltTimeline.seedPhase(s.seed), age, RealBoltTimeline.scorch(age));
        }
        for (RealBoltTimeline.Spark sp : RealBoltTimeline.sparks(s.seed, age)) {
            float[] c = ElectricColours.blackbody(sp.kelvin());
            double[] a = sp.from();
            double[] b = sp.to();
            out.ribbon(gx + a[0], gy + a[1], gz + a[2], gx + b[0], gy + b[1], gz + b[2],
                    c[0], c[1], c[2], SPARK_CORE_I * sp.left(), SPARK_CORE_W,
                    c[0], c[1], c[2], SPARK_GLOW_I * sp.left(), SPARK_GLOW_W, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F);
        }
        float[] dust = RealBoltTimeline.DUST_ALBEDO;
        for (RealBoltTimeline.Puff p : RealBoltTimeline.dust(s.seed, age)) {
            double[] c = p.centre();
            out.smoke(gx + c[0], gy + c[1], gz + c[2], p.radius(), dust[0], dust[1], dust[2], p.alpha(),
                    (int) (s.seed + p.seedOffset()), p.rot(), RealBoltTimeline.DUST_SOFT, true);
        }
    }

    /** Channels drawn in the last frame (at most {@link #CAP}). */
    public static int drawn() {
        return drawn;
    }

    /** Strikes remembered (their ground marks may still show). */
    public static int remembered() {
        return STRIKES.size();
    }

    /** Ground marks drawn in the last frame (at most {@link #MARKS_CAP}). */
    public static int marksDrawn() {
        return marks;
    }

    @Override
    public void clear() {
        STRIKES.clear();
        THIS_FRAME.clear();
        ClusterCasts.clear();
        drawn = 0;
        marks = 0;
    }
}
