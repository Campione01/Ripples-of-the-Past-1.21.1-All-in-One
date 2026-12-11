package rotp.addons.twoh.client.canonfx.wind.real;

import java.util.List;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.fog.real.SmokeDraws;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxLight;
import rotp.addons.twoh.client.canonfx.wind.MiniTornadoShapes;

/**
 * The realistic mini tornado (CANON-FX.md 13.2), one of RealWhirlwind's winds: the air as a pass of whirlwind_mini.fsh
 * while the whirlwind volume cap allows it, faint puffs past it; the four spiral lines and the held bodies' ring arcs as
 * the shared line medium either way. The numbers are RealMiniTornadoMath's.
 */
@OnlyIn(Dist.CLIENT)
final class RealMiniTornado {
    private static final String[] LINE = {"Line0", "Line1", "Line2", "Line3"};
    private static final String[] HELD = {"Held0", "Held1", "Held2", "Held3"};

    private RealMiniTornado() {}

    /** The frame's draws for one mini tornado; true when it took a volume (it may when {@code volume}). */
    static boolean emit(RealFxFrame f, RealWhirlwind.Wind w, float t, boolean volume) {
        float tc = t - w.lead();
        float fade = MiniTornadoShapes.fade(tc, w.live());
        if (tc < 0.0F || fade <= 0.0F) {
            return false;
        }
        Vec3 cam = f.camera();
        double[] eye = {cam.x - w.x(), cam.y - w.y(), cam.z - w.z()};
        List<double[]> held = w.held().size() > RealMiniTornadoMath.HELD ? w.held().subList(0, RealMiniTornadoMath.HELD) : w.held();
        if (volume) {
            double[] o = RealWhirlwind.anchor(w.x(), w.y(), w.z());
            double e = RealMiniTornadoMath.boxHalf(w.radius());
            AABB box = new AABB(w.x() - e, w.y() - 0.1, w.z() - e, w.x() + e, w.y() + RealMiniTornadoMath.HEIGHT + 0.1, w.z() + e);
            RealMiniTornadoMath.Steps steps = RealMiniTornadoMath.marchSteps(Math.hypot(eye[0], eye[2]), f.budget().step());
            float[] lines = RealMiniTornadoMath.lineUniforms(tc, w.seed());
            float[] turn = RealMiniTornadoMath.turn(tc);
            float top = MiniTornadoShapes.reach(tc);
            f.pass(RealFxBatch.Layer.VOLUME, RealMiniTornadoMath.PROGRAM, box, p -> {
                p.set("Sigma", RealMiniTornadoMath.SIGMA).set("PhaseG", RealMiniTornadoMath.PHASE_G).set("StepLen", steps.len())
                        .setInt("MinSteps", steps.min()).setInt("MaxSteps", steps.max());
                RealWhirlwind.sky(p, w.sky());
                p.set("CamPos", (float) (cam.x - o[0]), (float) (cam.y - o[1]), (float) (cam.z - o[2]));
                p.set("Centre", (float) (w.x() - o[0]), (float) (w.y() - o[1]), (float) (w.z() - o[2]));
                p.set("Radius", w.radius()).set("Clock", tc).set("Turn", turn[0], turn[1]).set("Fade", fade).set("Top", top);
                for (int i = 0; i < RealMiniTornadoMath.LINES; i++) {
                    p.set(LINE[i], lines[i * 3], lines[i * 3 + 1], lines[i * 3 + 2]);
                }
                float[] widths = new float[RealMiniTornadoMath.HELD];
                for (int i = 0; i < RealMiniTornadoMath.HELD; i++) {
                    if (i < held.size()) {
                        double[] h = held.get(i);
                        p.set(HELD[i], (float) (w.x() + h[0] - o[0]), (float) (w.y() + h[1] - o[1]), (float) (w.z() + h[2] - o[2]),
                                (float) h[4]);
                        widths[i] = (float) h[3];
                    } else {
                        p.set(HELD[i], 0.0F, 0.0F, 0.0F, 0.0F);
                    }
                }
                p.set("HeldW", widths[0], widths[1], widths[2], widths[3]);
            });
        } else {
            for (SmokeDraws.Smoke s : RealMiniTornadoMath.fallback(w.radius(), tc, w.live(), w.seed())) {
                f.smoke(new Vec3(w.x() + s.x(), w.y() + s.y(), w.z() + s.z()), s.radius(), new float[] {s.r(), s.g(), s.b()},
                        s.alpha(), s.seed(), s.rot(), s.soft());
            }
        }
        RealFxLight.Sky sky = w.sky();
        float[] colour = RealMiniTornadoMath.lineColour(new float[] {sky.sunDir().x, sky.sunDir().y, sky.sunDir().z},
                new float[] {sky.sun().x, sky.sun().y, sky.sun().z}, new float[] {sky.ambient().x, sky.ambient().y, sky.ambient().z});
        RealFxBatch batch = f.batch();
        for (float[] s : RealMiniTornadoMath.shadedLines(w.radius(), tc, w.live(), w.seed(), held, eye)) {
            batch.lineGlow(f.rx(w.x() + s[0]), f.ry(w.y() + s[1]), f.rz(w.z() + s[2]), s[7], f.rx(w.x() + s[3]), f.ry(w.y() + s[4]),
                    f.rz(w.z() + s[5]), s[8], 0.0F, 0.0F, 0.0F, s[6], colour[0], colour[1], colour[2], RealMiniTornadoMath.LINE_A);
        }
        return volume;
    }
}
