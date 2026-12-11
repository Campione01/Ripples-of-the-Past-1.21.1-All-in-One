package rotp.addons.twoh.client.canonfx.refvideo.real;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.refvideo.EraseTwirl;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirlPass;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirls;

/**
 * The erase's realistic decoration (ADDENDUM-55 sections 10, 11.2; refvideo_mock.erase3_frame, realistic): the two short
 * purple arcs at the region's edge as lines of light (ticks 2 to 9) and, from tick 10, the pale violet glow where it
 * stood with six motes. The twirl itself is RefTwirlPass's; its program is listed here so it is built with the
 * realistic FX's at every resource reload (with the setting off too).
 */
@OnlyIn(Dist.CLIENT)
public final class RealRefErase implements RealFxItem {
    public static final RealRefErase INSTANCE = new RealRefErase();
    public static final float[] ARC_CORE = RealMarkCracks.linear(EraseTwirl.ARC_CORE);
    public static final float[] ARC_GLOW = RealMarkCracks.linear(EraseTwirl.ARC_GLOW);
    public static final float[] GLOW = RealMarkCracks.linear(EraseTwirl.AFTERGLOW);
    public static final float[] GLOW_CORE = RealMarkCracks.linear(EraseTwirl.AFTERGLOW_CORE);

    private RealRefErase() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.REF_ERASE;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return RefTwirls.anyErase();
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(RealFxShaders.Spec.fullscreen(RefTwirlPass.PROGRAM, "reftwirl.fsh"));
    }

    @Override
    public void collect(RealFxFrame f) {
        for (RefTwirls.Twirl t : RefTwirls.twirls()) {
            if (t.erase()) {
                emit(f, t.feet(), t.h(), t.w(), RefTwirls.seed(t), f.now() - t.start());
            }
        }
    }

    /** One erase's decoration at tick t (the offline harness calls this directly). */
    public static void emit(RealFxFrame f, Vec3 feet, double h, double w, long seed, double t) {
        Vector3f r = f.view().right();
        Vector3f u = f.view().up();
        Vector3f fw = f.view().fwd();
        Vec3 c = feet.add(0.0, EraseTwirl.CENTRE * h, 0.0);
        EraseTwirl.Glow g = EraseTwirl.afterglow(seed, t);
        float e = (float) g.strength();
        if (e > 0) {
            f.glow(c.subtract(fw.x() * EraseTwirl.GLOW_FRONT, fw.y() * EraseTwirl.GLOW_FRONT, fw.z() * EraseTwirl.GLOW_FRONT),
                    0.7F, GLOW, 0.7F * e);
            for (double[] m : g.motes()) {
                Vec3 p = feet.add(m[0], m[1], m[2]);
                float sz = (float) m[3];
                f.glow(p, 0.05F * sz, GLOW_CORE, 4.0F * e);
                f.glow(p, 0.22F * sz, GLOW, 0.5F * e);
            }
        }
        if (t >= EraseTwirl.ARC_FROM && t < EraseTwirl.ARC_TO) {
            double[] rad = EraseTwirl.radii(h, w, EraseTwirl.PAD);
            Vec3 at = c.subtract(fw.x() * EraseTwirl.ARC_FRONT, fw.y() * EraseTwirl.ARC_FRONT, fw.z() * EraseTwirl.ARC_FRONT);
            for (double[][] pts : EraseTwirl.arcs(seed, t, rad[0], rad[1])) {
                List<Vec3> world = new ArrayList<>(pts.length);
                float[] inten = new float[pts.length];
                for (int i = 0; i < pts.length; i++) {
                    double x = pts[i][0];
                    double y = pts[i][1];
                    world.add(at.add(r.x() * x + u.x() * y, r.y() * x + u.y() * y, r.z() * x + u.z() * y));
                    inten[i] = 0.8F;
                }
                f.path(world, inten, scale(ARC_CORE, 5.0F), 0.006F, scale(ARC_GLOW, 0.7F), 0.035F, null, 0.0F, 1);
            }
        }
    }

    static float[] scale(float[] c, float k) {
        return new float[] {c[0] * k, c[1] * k, c[2] * k};
    }
}
