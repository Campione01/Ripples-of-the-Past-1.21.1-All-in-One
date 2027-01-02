package rotp.addons.twoh.client.canonfx.wind.real;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.fog.real.SmokeDraws;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxLight;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.wind.WhirlwindFx;

/**
 * The realistic version of the whirlwind (CANON-FX.md 12.4.2), drawn from WhirlwindFx.winds(): the lead-in's dust ring,
 * then a ray-marched funnel of dust; the nearest {@code RealFxBudget.maxWhirlwindVolumes()} (6, 4 a step down) are
 * volumes, the others plain dust puffs. The debris it carries is world geometry, lit by the game (and by a shader
 * pack's entity program), in the colours of the ground. A mini tornado (the Heaven Armament's, CANON-FX.md 13.2) is
 * RealMiniTornado: pale air and spiral lines, no debris, counted in the same volume cap.
 */
@OnlyIn(Dist.CLIENT)
public final class RealWhirlwind implements RealFxItem {
    public static final RealWhirlwind INSTANCE = new RealWhirlwind();
    public static final String FUNNEL = "whirlwind";
    public static final String LEAD = "whirlwind_lead";
    public static final String MINI = RealMiniTornadoMath.PROGRAM;
    /** The shared march's Sigma, PhaseG, StepLen, MinSteps, MaxSteps (realfx_items.draw_whirlwind). */
    static final float[] FUNNEL_MARCH = {3.4F, 0.45F, 0.2F, 8, 28};
    static final float[] LEAD_MARCH = {3.0F, 0.3F, 0.08F, 6, 16};
    private static final int DIRT = 0x876142;
    private static final int[][] FACES = {{3, 7, 5, 1}, {6, 2, 0, 4}, {2, 3, 7, 6}, {4, 5, 1, 0}, {6, 7, 5, 4}, {3, 2, 0, 1}};

    /**
     * One whirlwind as drawn: WhirlwindFx.Wind at this age in ticks, and the sky's light where it stands; for a mini tornado
     * the bodies it holds, each {feet x, y, z relative to the cast point, half width, lift}.
     */
    public record Wind(double x, double y, double z, float radius, int lead, int live, float age, long seed,
                       RealFxLight.Sky sky, boolean mini, List<double[]> held) {
        public Wind(double x, double y, double z, float radius, int lead, int live, float age, long seed, RealFxLight.Sky sky) {
            this(x, y, z, radius, lead, live, age, seed, sky, false, List.of());
        }
    }

    private RealWhirlwind() {}

    /**
     * The debris's render type: lit like an entity, translucent for the column's fade. Asked when drawn (vanilla keeps one
     * per texture), so loading this class needs no render type.
     */
    public static RenderType debris() {
        return RenderType.entityTranslucentCull(FxDraw.SOLID);
    }

    @Override
    public RealFx.Item item() {
        return RealFx.Item.WHIRLWIND;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return WhirlwindFx.active() > 0;
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(RealFxShaders.Spec.fullscreen(FUNNEL, "whirlwind.fsh"), RealFxShaders.Spec.fullscreen(LEAD, "whirlwind_lead.fsh"),
                RealFxShaders.Spec.fullscreen(MINI, "whirlwind_mini.fsh"));
    }

    @Override
    public void collect(RealFxFrame f) {
        List<Wind> winds = new ArrayList<>();
        for (WhirlwindFx.Wind w : WhirlwindFx.winds()) {
            List<double[]> held = new ArrayList<>();
            if (w.mini()) {
                for (WhirlwindFx.Held h : WhirlwindFx.held(f.level(), w, f.partial())) {
                    held.add(new double[] {h.feet().x - w.at().x, h.feet().y - w.at().y, h.feet().z - w.at().z, h.halfWidth(), h.lift()});
                }
            }
            winds.add(new Wind(w.at().x, w.at().y, w.at().z, w.radius(), w.time().lead(), w.time().live(),
                    w.time().age(f.level().getGameTime(), f.partial()), w.seed(), f.sky(w.at().add(0.0, 1.0, 0.0)), w.mini(), held));
        }
        emit(f, winds, f.budget().maxWhirlwindVolumes());
    }

    /** The frame's passes and puffs for these whirlwinds, the nearest {@code cap} as volumes. */
    public static void emit(RealFxFrame f, List<Wind> winds, int cap) {
        Vec3 cam = f.camera();
        List<Wind> order = new ArrayList<>(winds);
        order.sort(Comparator.comparingDouble(w -> distance(w, cam)));
        int volumes = 0;
        for (Wind w : order) {
            float t = w.age();
            if (w.mini()) {
                if (RealMiniTornado.emit(f, w, t, volumes < cap)) {
                    volumes++;
                }
                continue;
            }
            RealWhirlwindMath.Volume v = RealWhirlwindMath.volume(w.radius(), t, w.lead(), w.live());
            if (v == null) {
                continue;
            }
            if (volumes < cap) {
                volumes++;
                boolean lead = v.mode() == 1;
                double[] o = anchor(w.x(), w.y(), w.z());
                AABB box = new AABB(w.x() + v.lo()[0], w.y() + v.lo()[1], w.z() + v.lo()[2], w.x() + v.hi()[0], w.y() + v.hi()[1],
                        w.z() + v.hi()[2]);
                f.pass(RealFxBatch.Layer.VOLUME, lead ? LEAD : FUNNEL, box, p -> {
                    march(p, lead ? LEAD_MARCH : FUNNEL_MARCH);
                    sky(p, w.sky());
                    p.set("CamPos", (float) (cam.x - o[0]), (float) (cam.y - o[1]), (float) (cam.z - o[2]));
                    p.set("Centre", (float) (w.x() - o[0]), (float) (w.y() - o[1]), (float) (w.z() - o[2]));
                    p.set("Clock", v.clock());
                    p.set("Turn", v.turnCos(), v.turnSin());
                    if (lead) {
                        p.set("RingR", v.ringR());
                        p.set("Pulse", v.pulse());
                    } else {
                        p.set("Radius", w.radius());
                        p.set("Fade", v.fade());
                    }
                });
                continue;
            }
            List<SmokeDraws.Smoke> puffs = v.mode() == 1 ? RealWhirlwindMath.leadFallback(w.radius(), t, w.lead(), w.seed())
                    : RealWhirlwindMath.fallback(w.radius(), v.clock(), v.fade(), w.seed());
            for (SmokeDraws.Smoke s : puffs) {
                f.smoke(new Vec3(w.x() + s.x(), w.y() + s.y(), w.z() + s.z()), s.radius(), new float[] {s.r(), s.g(), s.b()},
                        s.alpha(), s.seed(), s.rot(), s.soft());
            }
        }
    }

    static double distance(Wind w, Vec3 camera) {
        double dx = w.x() - camera.x;
        double dy = w.y() + (w.mini() ? RealMiniTornadoMath.HEIGHT : RealWhirlwindMath.HEIGHT) / 2.0 - camera.y;
        double dz = w.z() - camera.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** A pass's frame: snapped to 16 blocks near the effect, so the march's absolute positions stay small floats. */
    public static double[] anchor(double x, double y, double z) {
        return new double[] {Math.floor(x / 16.0) * 16.0, Math.floor(y / 16.0) * 16.0, Math.floor(z / 16.0) * 16.0};
    }

    static void march(RealFxProgram p, float[] m) {
        p.set("Sigma", m[0]).set("PhaseG", m[1]).set("StepLen", m[2]).setInt("MinSteps", (int) m[3]).setInt("MaxSteps", (int) m[4]);
    }

    /** The sky's light where the effect stands (RealFxFrame.sky), over the frame's (at the camera). */
    public static void sky(RealFxProgram p, RealFxLight.Sky s) {
        p.set("SunDir", s.sunDir().x, s.sunDir().y, s.sunDir().z);
        p.set("SunColor", s.sun().x, s.sun().y, s.sun().z);
        p.set("Ambient", s.ambient().x, s.ambient().y, s.ambient().z);
    }

    /**
     * The debris: small tumbling cubes in the colours of the ground (the classic's dust colour, the block under the cast
     * point; and the block under that), lit by the world's light where each cube is.
     */
    @Override
    public void world(FxDraw.Ctx ctx, ClientLevel level, float now, float partial) {
        List<WhirlwindFx.Wind> winds = WhirlwindFx.winds();
        if (winds.isEmpty()) {
            return;
        }
        RenderType type = debris();
        VertexConsumer out = ctx.buffers().getBuffer(type);
        PoseStack.Pose pose = ctx.pose();
        for (WhirlwindFx.Wind w : winds) {
            if (w.mini()) {
                continue;
            }
            List<RealWhirlwindMath.Cube> cubes = RealWhirlwindMath.debris(w.seed(), w.seed() * 31L, w.radius(),
                    w.time().age(level.getGameTime(), partial), w.time().lead(), w.time().live());
            if (cubes.isEmpty()) {
                continue;
            }
            BlockPos under = BlockPos.containing(w.at().x, w.at().y - 0.5, w.at().z).below();
            int[] colours = {w.dust() & 0xFFFFFF, groundColour(level, under, DIRT)};
            double ox = ctx.rx(w.at().x), oy = ctx.ry(w.at().y), oz = ctx.rz(w.at().z);
            for (RealWhirlwindMath.Cube c : cubes) {
                double[][] k = RealWhirlwindMath.corners(c);
                int light = LevelRenderer.getLightColor(level, BlockPos.containing(w.at().x + c.x(), w.at().y + c.y(), w.at().z + c.z()));
                int argb = Math.round(Math.max(0.0F, Math.min(1.0F, c.alpha())) * 255.0F) << 24 | colours[c.kind()];
                for (int[] face : FACES) {
                    face(out, pose, k, face, ox, oy, oz, argb, light);
                }
            }
        }
        if (ctx.buffers() instanceof MultiBufferSource.BufferSource buffers) {
            buffers.endBatch(type);
        }
    }

    private static void face(VertexConsumer out, PoseStack.Pose pose, double[][] k, int[] f, double ox, double oy, double oz,
                             int argb, int light) {
        double[] a = k[f[0]], b = k[f[1]], c = k[f[2]];
        double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        double vx = c[0] - b[0], vy = c[1] - b[1], vz = c[2] - b[2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1.0E-12) {
            return;
        }
        for (int i = 0; i < 4; i++) {
            double[] p = k[f[i]];
            out.addVertex(pose, (float) (ox + p[0]), (float) (oy + p[1]), (float) (oz + p[2])).setColor(argb)
                    .setUv(i == 1 || i == 2 ? 1.0F : 0.0F, i >= 2 ? 1.0F : 0.0F).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose, (float) (nx / nl), (float) (ny / nl), (float) (nz / nl));
        }
    }

    private static int groundColour(ClientLevel level, BlockPos pos, int fallback) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return fallback;
        }
        int col = state.getMapColor(level, pos).col;
        return col == MapColor.NONE.col ? fallback : col & 0xFFFFFF;
    }
}
