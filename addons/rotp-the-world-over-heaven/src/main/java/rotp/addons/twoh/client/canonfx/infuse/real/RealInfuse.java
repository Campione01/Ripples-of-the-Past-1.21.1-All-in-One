package rotp.addons.twoh.client.canonfx.infuse.real;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricColours;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;
import rotp.addons.twoh.client.canonfx.bolt.real.FrameSink;
import rotp.addons.twoh.client.canonfx.infuse.InfuseFx;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.overwrite.fx.FxShapes;

/**
 * The realistic version of infuse (CANON-FX.md 12.4.8): arcs crawling on the body; the dust burning away into embers and
 * ash. Reads InfuseFx.crackling() and InfuseFx.dusts() (the classic version keeps the state and still hides a dissolved
 * body); while this draws, the classic arcs and motes are not drawn. Two arcs crawl on each crackling body with a little
 * gold light on it, three sparks a second fly off; the dust's flakes (lit by the sky, so dark at night) burn into embers
 * and ash with gold sparks, heat shimmer and a warm light while it burns.
 */
@OnlyIn(Dist.CLIENT)
public final class RealInfuse implements RealFxItem {
    public static final RealInfuse INSTANCE = new RealInfuse();
    static final float ARC_CORE_I = 6.0F;
    static final float ARC_CORE_W = 0.008F;
    static final float ARC_GLOW_I = 0.45F;
    static final float ARC_GLOW_W = 0.05F;
    static final float ARC_LIGHT_I = 0.35F;
    static final float ARC_LIGHT_R0 = 0.35F;
    static final float ARC_LIGHT_RMAX = 1.4F;
    static final float SPARK_CORE_I = 4.0F;
    static final float SPARK_CORE_W = 0.006F;
    static final float SPARK_GLOW_I = 0.2F;
    static final float SPARK_GLOW_W = 0.04F;
    /** White with 55 % of the gold (largest channel 1): the arcs' core. */
    static final float[] CORE = ElectricColours.mix(new float[] {1.0F, 1.0F, 1.0F}, ElectricColours.hexUnit(RealDissolve.GOLD),
            0.55F);
    static final float[] GOLD = ElectricColours.hexUnit(RealDissolve.GOLD);

    private RealInfuse() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.INFUSE;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return !InfuseFx.crackling().isEmpty() || !InfuseFx.dusts().isEmpty();
    }

    @Override
    public void collect(RealFxFrame frame) {
        ElectricSink out = new FrameSink(frame);
        ClientLevel level = frame.level();
        Vec3 eye = frame.camera();
        float now = frame.now();
        for (int id : InfuseFx.crackling()) {
            Entity e = level.getEntity(id);
            if (e != null) {
                float partial = FxShapes.drawnTick(e, frame.partial());
                Vec3 feet = e.getPosition(partial);
                float yaw = e instanceof LivingEntity living ? Mth.rotLerp(partial, living.yBodyRotO, living.yBodyRot)
                        : e.getViewYRot(partial);
                crackle(out, feet, yaw, e.getBbWidth(), e.getBbHeight(), e.getId(), eye, now);
            }
        }
        for (InfuseFx.Dust d : InfuseFx.dusts()) {
            dissolve(out, d, eye, now - d.start());
        }
    }

    /** One crackling body: feet, body yaw (0 faces +z), width, height, entity id, seen from the eye, at now (ticks). */
    public static void crackle(ElectricSink out, Vec3 feet, float yaw, float width, float height, int id, Vec3 eye, float now) {
        emit(out, RealCrackleShape.at(feet.x, feet.y, feet.z, yaw, width, height, eye.x, eye.y, eye.z, now,
                id * 0x9E3779B9L));
    }

    /** One body's arcs (core, fork, light) and sparks. */
    static void emit(ElectricSink out, RealCrackleShape.Frame f) {
        for (RealCrackleShape.Arc a : f.arcs()) {
            path(out, a.path(), a.intensity(), a.flick());
            path(out, a.fork(), a.forkIntensity(), a.flick());
            double[] l = a.light();
            out.light(l[0], l[1], l[2], GOLD[0], GOLD[1], GOLD[2], ARC_LIGHT_I * a.flick(), ARC_LIGHT_R0, ARC_LIGHT_RMAX);
        }
        for (RealCrackleShape.Spark s : f.sparks()) {
            double[][] p = s.points();
            for (int j = 0; j + 1 < p.length; j++) {
                out.ribbon(p[j][0], p[j][1], p[j][2], p[j + 1][0], p[j + 1][1], p[j + 1][2],
                        CORE[0], CORE[1], CORE[2], SPARK_CORE_I, SPARK_CORE_W, GOLD[0], GOLD[1], GOLD[2], SPARK_GLOW_I,
                        SPARK_GLOW_W, 0.0F, 0.0F, 0.0F, 0.0F, s.left() * j / 3.0F, s.left() * (j + 1) / 3.0F);
            }
        }
    }

    /** A path's core on every point, its glow on every fourth (the shared lines' fine and coarse paths). */
    static void path(ElectricSink out, double[][] p, float[] in, float flick) {
        for (int j = 0; j + 1 < p.length; j++) {
            out.ribbon(p[j][0], p[j][1], p[j][2], p[j + 1][0], p[j + 1][1], p[j + 1][2],
                    CORE[0], CORE[1], CORE[2], ARC_CORE_I * flick, ARC_CORE_W, GOLD[0], GOLD[1], GOLD[2], 0.0F, ARC_GLOW_W,
                    0.0F, 0.0F, 0.0F, 0.0F, in[j], in[j + 1]);
        }
        int[] idx = coarse(p.length);
        for (int j = 0; j + 1 < idx.length; j++) {
            double[] a = p[idx[j]];
            double[] b = p[idx[j + 1]];
            out.ribbon(a[0], a[1], a[2], b[0], b[1], b[2], CORE[0], CORE[1], CORE[2], 0.0F, ARC_CORE_W,
                    GOLD[0], GOLD[1], GOLD[2], ARC_GLOW_I * flick, ARC_GLOW_W, 0.0F, 0.0F, 0.0F, 0.0F, in[idx[j]], in[idx[j + 1]]);
        }
    }

    static int[] coarse(int size) {
        int n = (size - 1) / 4 + 1 + ((size - 1) % 4 != 0 ? 1 : 0);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = Math.min(i * 4, size - 1);
        }
        return out;
    }

    /**
     * One dissolve at t ticks: the gold sparks; each mote's flake of dust or ash (lit by the sky; the pipeline lays the
     * volume layer far to near) and, while it burns, its ember; then the warm light and the heat shimmer.
     */
    public static void dissolve(ElectricSink out, InfuseFx.Dust d, Vec3 eye, float t) {
        if (t < 0.0F || t >= RealDissolve.TICKS) {
            return;
        }
        Vec3 feet = d.feet();
        int i = 0;
        for (InfuseFx.Mote m : d.motes()) {
            RealDissolve.Mote s = RealDissolve.state(feet.x, feet.y, feet.z, i++, m.x(), m.y(), m.z(), m.release(), m.vy(),
                    m.drift(), m.rgb(), t);
            switch (s.kind()) {
                case 1, 2 -> {
                    out.flake(s.x(), s.y(), s.z(), s.radius(), s.rot(), s.r(), s.g(), s.b(), s.alpha(), RealDissolve.SOFT, true);
                    if (s.emberI() > 0.0F) {
                        out.flakeGlow(s.x(), s.y(), s.z(), s.radius() * 0.8F, s.rot(), s.er(), s.eg(), s.eb(), s.emberI());
                    }
                }
                case 3 -> out.glow(s.x(), s.y(), s.z(), s.radius(), s.r(), s.g(), s.b(), s.alpha());
                default -> { }
            }
        }
        float heat = RealDissolve.heat(t);
        if (heat > 0.0F) {
            double[] l = RealDissolve.warmLight(feet.x, feet.y, feet.z, d.height(), eye.x, eye.z);
            float[] c = ElectricColours.blackbody(RealDissolve.WARM_KELVIN);
            out.light(l[0], l[1], l[2], c[0], c[1], c[2], RealDissolve.WARM_I * heat, RealDissolve.WARM_R0, RealDissolve.WARM_RMAX);
            double[] b = RealDissolve.heatBox(d.width(), d.height());
            if (!RealDissolve.inside(b, eye.x - feet.x, eye.y - feet.y, eye.z - feet.z)) {
                out.heat(feet.x + b[0], feet.y + b[1], feet.z + b[2], feet.x + b[3], feet.y + b[4], feet.z + b[5],
                        RealDissolve.HEAT_PX * heat, t);
            }
        }
    }
}
