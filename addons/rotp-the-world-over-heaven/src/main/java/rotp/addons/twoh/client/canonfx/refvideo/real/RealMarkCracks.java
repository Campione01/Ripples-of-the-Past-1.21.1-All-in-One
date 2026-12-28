package rotp.addons.twoh.client.canonfx.refvideo.real;

import java.util.List;

import org.joml.Vector3f;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.refvideo.MarkCrackFx;
import rotp.addons.twoh.client.canonfx.refvideo.MarkCracks;

/**
 * The realistic first-mark cracks (ADDENDUM-55 sections 2, 9; redrawn for the owner 2026-12-17): the same fracture as
 * the classic texels (MarkCracks.lines), each stroke a gap that tapers from the impact. The gap is a near-black medium
 * as wide as the crack; through it a thin line of pale light from beyond, which the pipeline's bloom spreads; round it
 * a faint violet halo. A dark void and a glow sit on the impact, a white spark marks the touch for 2 ticks, and the air
 * round the point shimmers while the fracture lasts. The composite draws all of it after a shader pack's final image.
 */
@OnlyIn(Dist.CLIENT)
public final class RealMarkCracks implements RealFxItem {
    public static final RealMarkCracks INSTANCE = new RealMarkCracks();
    /** The medium's opacity before ribbon.fsh's cap of 0.85: a flat dark band across about 1.5 glow widths. */
    public static final float GAP_OPACITY = 2.0F;
    /** The glow width of the medium for a crack of width w is w x this (its band is about 1.5 glow widths). */
    public static final float GAP_SPREAD = 0.6F;
    public static final float LIGHT = 2.5F;
    /** The light's width, of the crack's. */
    public static final float LIGHT_WIDTH = 0.22F;
    public static final float HALO = 0.24F;
    /** The halo's glow width, of the crack's. */
    public static final float HALO_SPREAD = 1.7F;
    public static final float FRINGE = 0.06F;
    public static final float VOID = 0.05F;
    public static final float HEAT = 1.2F;
    public static final float[] DARK = linearRaw(MarkCracks.CORE);
    public static final float[] PALE = linear(MarkCracks.LIP);
    public static final float[] VIOLET = linear(0x8F78EA);
    static final float[] WHITE = {1.0F, 1.0F, 1.0F};

    private RealMarkCracks() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.MARK_CRACKS;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return MarkCrackFx.active() > 0;
    }

    @Override
    public void collect(RealFxFrame f) {
        Vector3f fwd = f.view().fwd();
        Vector3f right = f.view().right();
        Vector3f up = f.view().up();
        for (MarkCrackFx.Mark m : MarkCrackFx.marks()) {
            float t = f.now() - m.start();
            if (t < 0 || t >= MarkCracks.TICKS) {
                continue;
            }
            emit(f, m.touch(), m.cracks(), t, fwd, right, up);
        }
    }

    /** One mark's cracks, impact, spark and shimmer. */
    public static void emit(RealFxFrame f, Vec3 touch, List<MarkCracks.Crack> cracks, float t, Vector3f fwd,
                            Vector3f right, Vector3f up) {
        Vec3 o = MarkCrackFx.origin(touch, fwd);
        for (MarkCracks.Line s : MarkCracks.lines(cracks, t)) {
            Vec3 a = on(o, right, up, s.ax(), s.ay());
            Vec3 b = on(o, right, up, s.bx(), s.by());
            float w = (float) s.width();
            float k = (float) s.light();
            float ax = f.rx(a.x);
            float ay = f.ry(a.y);
            float az = f.rz(a.z);
            float bx = f.rx(b.x);
            float by = f.ry(b.y);
            float bz = f.rz(b.z);
            f.batch().lineGlow(ax, ay, az, k, bx, by, bz, k, VIOLET[0] * FRINGE, VIOLET[1] * FRINGE, VIOLET[2] * FRINGE,
                    w * GAP_SPREAD, DARK[0], DARK[1], DARK[2], GAP_OPACITY);
            f.batch().lineGlow(ax, ay, az, k, bx, by, bz, k, VIOLET[0] * HALO, VIOLET[1] * HALO, VIOLET[2] * HALO,
                    w * HALO_SPREAD, 0.0F, 0.0F, 0.0F, 0.0F);
            f.batch().lineCore(ax, ay, az, k, bx, by, bz, k, PALE[0] * LIGHT, PALE[1] * LIGHT, PALE[2] * LIGHT,
                    w * LIGHT_WIDTH);
        }
        float impact = (float) MarkCracks.impact(t);
        if (impact > 0.0F) {
            f.batch().lineGlow(f.rx(o.x), f.ry(o.y), f.rz(o.z), impact, f.rx(o.x), f.ry(o.y), f.rz(o.z), impact,
                    0.0F, 0.0F, 0.0F, VOID, DARK[0], DARK[1], DARK[2], GAP_OPACITY);
            f.glow(o, 0.2F, VIOLET, 0.5F * impact);
        }
        if (t < 2) {
            float k = 1.0F - t / 2.0F;
            f.glow(o, 0.04F, WHITE, 10.0F * k);
            f.glow(o, 0.25F, VIOLET, 0.8F * k);
        }
        float k = 1.0F - t / MarkCracks.TICKS;
        f.batch().heat(f.rx(o.x - 0.5), f.ry(o.y - 0.5), f.rz(o.z - 0.5), f.rx(o.x + 0.5), f.ry(o.y + 0.5),
                f.rz(o.z + 0.5), HEAT * k, t * 0.3F, 0.0F, 0.0F);
    }

    private static Vec3 on(Vec3 o, Vector3f right, Vector3f up, double x, double y) {
        return o.add(right.x() * x + up.x() * y, right.y() * x + up.y() * y, right.z() * x + up.z() * y);
    }

    /** sRGB hex to linear, largest channel 1 (the prototype's lin()). */
    static float[] linear(int rgb) {
        float[] c = linearRaw(rgb);
        float m = Math.max(c[0], Math.max(c[1], c[2]));
        return new float[] {c[0] / m, c[1] / m, c[2] / m};
    }

    /** sRGB hex to linear (the prototype's hexlin: x^2.2). */
    static float[] linearRaw(int rgb) {
        return new float[] {(float) Math.pow(((rgb >> 16) & 255) / 255.0, 2.2), (float) Math.pow(((rgb >> 8) & 255) / 255.0,
                2.2), (float) Math.pow((rgb & 255) / 255.0, 2.2)};
    }
}
