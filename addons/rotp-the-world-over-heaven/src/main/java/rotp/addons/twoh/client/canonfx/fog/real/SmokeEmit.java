package rotp.addons.twoh.client.canonfx.fog.real;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;

/**
 * The smoke lane's pure draws (SmokeDraws) handed to the shared primitives (CANON-FX.md 12.13): a smoke puff lit by the
 * sky, a glowing point, a segment of light as a core instance and a glow instance (each only when it is lit; the
 * prototype's ribbon adds the two, the GPU takes the larger of each), a point light.
 */
@OnlyIn(Dist.CLIENT)
public final class SmokeEmit {
    private SmokeEmit() {}

    public static void smoke(RealFxFrame f, SmokeDraws.Smoke s) {
        f.smoke(new Vec3(s.x(), s.y(), s.z()), s.radius(), new float[] {s.r(), s.g(), s.b()}, s.alpha(), s.seed(), s.rot(),
                s.soft());
    }

    public static void glow(RealFxFrame f, SmokeDraws.Glow g) {
        f.glow(new Vec3(g.x(), g.y(), g.z()), g.radius(), new float[] {g.r(), g.g(), g.b()}, g.intensity());
    }

    public static void light(RealFxFrame f, SmokeDraws.Light l) {
        f.light(new Vec3(l.x(), l.y(), l.z()), new float[] {l.r(), l.g(), l.b()}, l.intensity(), l.r0(), l.rMax());
    }

    public static void line(RealFxFrame f, SmokeDraws.Line l) {
        float ax = f.rx(l.ax()), ay = f.ry(l.ay()), az = f.rz(l.az());
        float bx = f.rx(l.bx()), by = f.ry(l.by()), bz = f.rz(l.bz());
        if (l.coreI() > 0.0F) {
            f.batch().lineCore(ax, ay, az, l.i0(), bx, by, bz, l.i1(), l.coreR() * l.coreI(), l.coreG() * l.coreI(),
                    l.coreB() * l.coreI(), l.coreW());
        }
        if (l.glowI() > 0.0F) {
            f.batch().lineGlow(ax, ay, az, l.i0(), bx, by, bz, l.i1(), l.glowR() * l.glowI(), l.glowG() * l.glowI(),
                    l.glowB() * l.glowI(), l.glowW(), 0.0F, 0.0F, 0.0F, 0.0F);
        }
    }
}
