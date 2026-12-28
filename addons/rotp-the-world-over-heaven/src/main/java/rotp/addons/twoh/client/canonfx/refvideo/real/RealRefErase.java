package rotp.addons.twoh.client.canonfx.refvideo.real;

import java.util.List;

import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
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
 * The erase's realistic motes: once the ground has unwound (tick 9, EraseTwirl.GLOW_FROM), a pale violet glow where the
 * bodies stood with six motes, until tick 27 (no arcs, nothing from the caster). Also the swirl of a light warp the
 * twirl pass missed, as tiny soft glows. The twirl itself is RefTwirlPass's; its program is listed here so it is built
 * with the realistic FX's at every resource reload (with the setting off too).
 */
@OnlyIn(Dist.CLIENT)
public final class RealRefErase implements RealFxItem {
    public static final RealRefErase INSTANCE = new RealRefErase();
    public static final float[] GLOW = RealMarkCracks.linear(EraseTwirl.AFTERGLOW);
    public static final float[] GLOW_CORE = RealMarkCracks.linear(EraseTwirl.AFTERGLOW_CORE);
    public static final float[] SWIRL = RealMarkCracks.linear(EraseTwirl.SWIRL_COLOUR);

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
        return RefTwirls.anyErase() || RefTwirls.anyLightFallback();
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(RealFxShaders.Spec.fullscreen(RefTwirlPass.PROGRAM, "reftwirl.fsh"));
    }

    @Override
    public void collect(RealFxFrame f) {
        ClientLevel level = Minecraft.getInstance().level;
        for (RefTwirls.Twirl t : RefTwirls.twirls()) {
            if (t.erase()) {
                AABB box = t.box(f.now());
                emit(f, t.feet(), box.getYsize(), box.getXsize(), RefTwirls.seed(t), f.now() - t.start());
            } else if (level != null && RefTwirls.fallback(t, f.now())) {
                swirl(f, RefTwirls.feet(level, t, f.partial()), t, f.now());
            }
        }
    }

    /**
     * One erase's motes at tick t round the feet where its bodies stood, h high (the offline harness calls this directly;
     * {@code w} is not used since the arcs went).
     */
    public static void emit(RealFxFrame f, Vec3 feet, double h, double w, long seed, double t) {
        Vector3f fw = f.view().fwd();
        EraseTwirl.Glow g = EraseTwirl.afterglow(seed, t);
        float e = (float) g.strength();
        if (e <= 0) {
            return;
        }
        Vec3 c = feet.add(0.0, EraseTwirl.CENTRE * h, 0.0);
        f.glow(c.subtract(fw.x() * EraseTwirl.GLOW_FRONT, fw.y() * EraseTwirl.GLOW_FRONT, fw.z() * EraseTwirl.GLOW_FRONT),
                0.7F, GLOW, 0.7F * e);
        for (double[] m : g.motes()) {
            Vec3 p = feet.add(m[0], m[1], m[2]);
            float sz = (float) m[3];
            f.glow(p, 0.05F * sz, GLOW_CORE, 4.0F * e);
            f.glow(p, 0.22F * sz, GLOW, 0.5F * e);
        }
    }

    /** A missed light warp's swirl at {@code now}, round its target standing at {@code feet}. */
    static void swirl(RealFxFrame f, Vec3 feet, RefTwirls.Twirl t, double now) {
        RefTwirls.Region region = RefTwirls.region(t, now);
        if (region == null) {
            return;
        }
        Vector3f r = f.view().right();
        Vector3f u = f.view().up();
        Vec3 c = region.centre().add(feet.subtract(t.feet()));
        for (double[] m : EraseTwirl.lightSwirl(RefTwirls.seed(t), now - t.start(), region.rx(), region.ry())) {
            Vec3 at = c.add(r.x() * m[0] + u.x() * m[1], r.y() * m[0] + u.y() * m[1], r.z() * m[0] + u.z() * m[1]);
            f.glow(at, 0.03F, SWIRL, 2.5F * (float) m[2]);
            f.glow(at, 0.08F, SWIRL, 0.3F * (float) m[2]);
        }
    }
}
