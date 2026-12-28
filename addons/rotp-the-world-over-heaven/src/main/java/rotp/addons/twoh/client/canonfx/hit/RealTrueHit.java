package rotp.addons.twoh.client.canonfx.hit;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricColours;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;
import rotp.addons.twoh.client.canonfx.bolt.real.FrameSink;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.selfoverwrite.VioletSink;

/**
 * The true-damage hit's flash, realistic (the lane's a50_proto real_hit): a white-hot core, four rays along the
 * camera's up and right and four short diagonal glints, a white-gold diamond frame opening and fading, a white-gold
 * light, six shards and a small refraction ring; at an item that is written on the same in violet, without the ring. The
 * hits and their ages are {@link TrueHitFx}'s.
 */
@OnlyIn(Dist.CLIENT)
public final class RealTrueHit implements RealFxItem {
    public static final RealTrueHit INSTANCE = new RealTrueHit();
    static final float[] WHITE = {1.0F, 1.0F, 1.0F};
    static final float[] GOLD = ElectricColours.hexUnit(TrueHitFx.GOLD);
    static final float[] WHITE_GOLD = ElectricColours.mix(WHITE, GOLD, 0.55F);
    static final float RING = 0.025F;

    private RealTrueHit() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.TRUE_HIT;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return !TrueHitFx.hits().isEmpty();
    }

    @Override
    public void collect(RealFxFrame frame) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        render(new FrameSink(frame), frame.camera(), new double[] {-left.x(), -left.y(), -left.z()},
                new double[] {up.x(), up.y(), up.z()}, frame.now());
    }

    /** Every hit at {@code now}; right and up are the camera's unit vectors. */
    public static void render(ElectricSink out, Vec3 eye, double[] right, double[] up, float now) {
        for (TrueHitFx.Hit h : TrueHitFx.hits()) {
            hit(h.written() ? VioletSink.over(out) : out, TrueHitFx.shown(h.place(), eye), eye, right, up, h.scale(),
                    now - h.first(), h.seed());
        }
    }

    public static void hit(ElectricSink out, Vec3 p, Vec3 eye, double[] r, double[] u, float s, float age, long seed) {
        if (age < 0.0F || age >= TrueHitFx.TICKS) {
            return;
        }
        out.glow(p.x, p.y, p.z, 0.10F * s, WHITE[0], WHITE[1], WHITE[2], 10.0F * (float) Math.exp(-age));
        float k = (float) Math.exp(-age / 1.2);
        double len = 0.32 * s * (1.0 + 0.4 * Math.min(age, 1.0));
        double h = 0.7071;
        double[][] rays = {
                {r[0], r[1], r[2], len}, {-r[0], -r[1], -r[2], len}, {u[0], u[1], u[2], len}, {-u[0], -u[1], -u[2], len},
                {(r[0] + u[0]) * h, (r[1] + u[1]) * h, (r[2] + u[2]) * h, 0.4 * len},
                {(r[0] - u[0]) * h, (r[1] - u[1]) * h, (r[2] - u[2]) * h, 0.4 * len},
                {(-r[0] + u[0]) * h, (-r[1] + u[1]) * h, (-r[2] + u[2]) * h, 0.4 * len},
                {(-r[0] - u[0]) * h, (-r[1] - u[1]) * h, (-r[2] - u[2]) * h, 0.4 * len}};
        for (double[] d : rays) {
            line(out, p.x, p.y, p.z, p.x + d[0] * d[3], p.y + d[1] * d[3], p.z + d[2] * d[3], 7.0F * k, 0.008F,
                    0.6F * k, 0.04F, 1.0F, 0.0F);
        }
        double frame = (0.12 + 0.09 * age) * s;
        float fk = (1.0F - age / TrueHitFx.TICKS) * (1.0F - age / TrueHitFx.TICKS);
        double[][] corners = {
                {p.x + r[0] * frame, p.y + r[1] * frame, p.z + r[2] * frame},
                {p.x + u[0] * frame, p.y + u[1] * frame, p.z + u[2] * frame},
                {p.x - r[0] * frame, p.y - r[1] * frame, p.z - r[2] * frame},
                {p.x - u[0] * frame, p.y - u[1] * frame, p.z - u[2] * frame}};
        for (int i = 0; i < 4; i++) {
            double[] a = corners[i];
            double[] b = corners[(i + 1) % 4];
            line(out, a[0], a[1], a[2], b[0], b[1], b[2], 3.0F * fk, 0.006F, 0.3F * fk, 0.03F, 1.0F, 1.0F);
        }
        Vec3 n = eye.subtract(p);
        double nl = Math.max(n.length(), 1.0E-6);
        out.ring(p.x, p.y, p.z, (float) (n.x / nl), (float) (n.y / nl), (float) (n.z / nl), (0.10F + 0.12F * age) * s,
                0.05F * s, RING * (1.0F - age / TrueHitFx.TICKS), 0.0F, 0.0F);
        out.light(p.x, p.y, p.z, WHITE_GOLD[0], WHITE_GOLD[1], WHITE_GOLD[2], 1.6F * (float) Math.exp(-age / 0.8),
                0.6F, 4.0F);
        if (age >= 0.5F) {
            float k2 = 1.0F - age / TrueHitFx.TICKS;
            for (float[] sh : TrueHitFx.shards(seed)) {
                double d0 = sh[1] * Math.max(0.0F, age - 0.8F) * s;
                double d1 = sh[1] * age * s;
                double cx = Math.cos(sh[0]);
                double sy = Math.sin(sh[0]);
                double dx = r[0] * cx + u[0] * sy;
                double dy = r[1] * cx + u[1] * sy;
                double dz = r[2] * cx + u[2] * sy;
                line(out, p.x + dx * d0, p.y + dy * d0, p.z + dz * d0, p.x + dx * d1, p.y + dy * d1, p.z + dz * d1,
                        4.0F * k2, 0.006F, 0.2F * k2, 0.03F, 1.0F, 1.0F);
            }
        }
    }

    private static void line(ElectricSink out, double ax, double ay, double az, double bx, double by, double bz,
            float coreI, float coreW, float glowI, float glowW, float i0, float i1) {
        out.ribbon(ax, ay, az, bx, by, bz, WHITE_GOLD[0], WHITE_GOLD[1], WHITE_GOLD[2], coreI, coreW,
                GOLD[0], GOLD[1], GOLD[2], glowI, glowW, 0.0F, 0.0F, 0.0F, 0.0F, i0, i1);
    }
}
