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
 * The realistic first-mark cracks (ADDENDUM-55 sections 2, 9): the same paths as MarkCracks, each visible step a line
 * with a near-black medium (the crack) and a faint violet glow (light through it); a white spark at the touch for 2
 * ticks; the air round the point shimmers for the cracks' 14 ticks. Read from MarkCrackFx; same timeline.
 */
@OnlyIn(Dist.CLIENT)
public final class RealMarkCracks implements RealFxItem {
    public static final RealMarkCracks INSTANCE = new RealMarkCracks();
    public static final float WIDTH = 0.016F;
    public static final float GLOW = 0.07F;
    public static final float TINT_ALPHA = 0.95F;
    public static final float HEAT = 1.2F;
    public static final float[] SHEEN = linear(MarkCracks.CRACK_SHEEN);
    public static final float[] DARK = linearRaw(MarkCracks.CRACK);
    static final float[] WHITE = {1.0F, 1.0F, 1.0F};
    static final float[] LITE = linear(0x8F78EA);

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

    /** One mark's lines, spark and shimmer (the offline harness calls this directly). */
    public static void emit(RealFxFrame f, Vec3 touch, List<MarkCracks.Crack> cracks, float t, Vector3f fwd,
                            Vector3f right, Vector3f up) {
        Vec3 o = MarkCrackFx.origin(touch, fwd);
        for (double[] s : MarkCracks.segments(cracks, t)) {
            float fade = (float) s[4];
            Vec3 a = o.add(right.x() * s[0] + up.x() * s[1], right.y() * s[0] + up.y() * s[1],
                    right.z() * s[0] + up.z() * s[1]);
            Vec3 b = o.add(right.x() * s[2] + up.x() * s[3], right.y() * s[2] + up.y() * s[3],
                    right.z() * s[2] + up.z() * s[3]);
            f.batch().lineGlow(f.rx(a.x), f.ry(a.y), f.rz(a.z), 1.0F, f.rx(b.x), f.ry(b.y), f.rz(b.z), 1.0F,
                    SHEEN[0] * GLOW * fade, SHEEN[1] * GLOW * fade, SHEEN[2] * GLOW * fade, WIDTH, DARK[0], DARK[1],
                    DARK[2], TINT_ALPHA * fade);
        }
        if (t < 2) {
            float k = 1.0F - t / 2.0F;
            f.glow(o, 0.04F, WHITE, 10.0F * k);
            f.glow(o, 0.25F, LITE, 0.8F * k);
        }
        if (t < MarkCracks.TICKS) {
            float k = 1.0F - t / MarkCracks.TICKS;
            f.batch().heat(f.rx(o.x - 0.5), f.ry(o.y - 0.5), f.rz(o.z - 0.5), f.rx(o.x + 0.5), f.ry(o.y + 0.5),
                    f.rz(o.z + 0.5), HEAT * k, t * 0.3F, 0.0F, 0.0F);
        }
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
