package rotp.addons.twoh.client.canonfx.refvideo.real;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.fog.real.RealErosionMath;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.refvideo.SoulStar;

/**
 * The realistic soul star (ADDENDUM-55 section 2): the same timeline and path as SoulStar. A gold glow and light at the
 * victim for 2 ticks; the star a hot white point with a blue halo and four thin rays, scaled 0.55 to 1.45 as it nears,
 * lighting what is round it; a pale-blue streak and eight thin puffs of black smoke behind; the gold glint with its
 * flare; the arrival's cross and eight motes. Everything dims by fade (1 - k) with no eroder in sight, so such a soul
 * is gone by the arrival. Static: the smoke lane's RealErosion calls {@link #emit} in place of its own soul.
 */
@OnlyIn(Dist.CLIENT)
public final class RealSoulStar {
    public static final float[] WHITE = {1.0F, 1.0F, 1.0F};
    public static final float[] STAR_CORE = RealMarkCracks.linear(SoulStar.STAR_WHITE);
    public static final float[] ARM = RealMarkCracks.linear(SoulStar.STAR_ARM);
    public static final float[] BLUE = RealMarkCracks.linear(SoulStar.STAR_BLUE);
    public static final float[] GOLD = RealMarkCracks.linear(SoulStar.GOLD);
    public static final float[] VAPOUR = RealErosionMath.VAPOUR_BLACK;

    private RealSoulStar() {}

    /** One death's soul at t ticks of a flight of {@code duration}; eroder: in sight (else it rises and fades). */
    public static void emit(RealFxFrame f, Vec3 from, Vec3 to, float t, float duration, boolean corpse, boolean eroder) {
        Vector3f right = f.view().right();
        Vector3f up = f.view().up();
        Vector3f fwd = f.view().fwd();
        double k = SoulStar.k(t, duration);
        float fade = eroder ? 1.0F : (float) Math.max(0.0, 1.0 - k);
        if (fade <= 0.0F) {
            return;
        }
        if (t < SoulStar.FLASH) {
            float e = (1.0F - t / SoulStar.FLASH) * fade;
            f.glow(from, 0.6F, GOLD, 2.5F * e);
            f.glow(from, 0.12F, WHITE, 10.0F * e);
            f.light(from, GOLD, 1.2F * e, 1.0F, 4.0F);
        }
        if (k > 0 && k < 1) {
            for (int i = 0; i < SoulStar.TRAIL; i++) {
                double kk = k - (i + 1) * 0.03;
                if (kk <= 0) {
                    break;
                }
                f.smoke(SoulStar.arc(from, to, kk), 0.09F + 0.02F * i, VAPOUR, 0.6F * (1.0F - i / 8.0F) * fade, 50 + i, 0.0F,
                        0.1F);
            }
            List<Vec3> pts = new ArrayList<>();
            float[] inten = new float[8];
            for (int j = 0; j < 8; j++) {
                pts.add(SoulStar.arc(from, to, Math.max(0.0, k - j * 0.02)));
                inten[j] = (1.0F - j / 7.0F) * fade;
            }
            f.path(pts, inten, scale(ARM, 2.0F), 0.006F, scale(BLUE, 0.5F), 0.05F, null, 0.0F, 1);
            Vec3 head = SoulStar.arc(from, to, k);
            star(f, head, t, (float) (0.55 + 0.9 * k), right, up, fade);
            f.light(head, BLUE, 0.8F * fade, 0.7F, 3.0F);
        }
        if (corpse && t >= SoulStar.GOLD_DELAY) {
            double kg = SoulStar.k(t - SoulStar.GOLD_DELAY, duration);
            if (kg > 0 && kg < 1) {
                Vec3 g = SoulStar.arc(from, to, kg);
                float tw = (Math.floorMod((long) Math.floor(t), 2L) == 0 ? 1.0F : 0.5F) * fade;
                f.glow(g, 0.08F, GOLD, 9.0F * tw);
                f.glow(g, 0.3F, GOLD, 0.6F * tw);
                float[] flare = {GOLD[0] * 0.6F + 0.4F, GOLD[1] * 0.6F + 0.4F, GOLD[2] * 0.6F + 0.4F};
                for (Vector3f ax : new Vector3f[] {right, up}) {
                    Vec3 a = offset(g, ax, -0.2F * tw);
                    Vec3 b = offset(g, ax, 0.2F * tw);
                    f.batch().lineCore(f.rx(a.x), f.ry(a.y), f.rz(a.z), 1.0F, f.rx(b.x), f.ry(b.y), f.rz(b.z), 1.0F,
                            flare[0] * 3.0F * tw, flare[1] * 3.0F * tw, flare[2] * 3.0F * tw, 0.006F);
                }
            }
        }
        double since = t - duration;
        if (since >= 0 && since < SoulStar.ARRIVAL) {
            float e = new float[] {1.0F, 0.6F, 0.35F, 0.15F}[(int) since];
            Vec3 c = new Vec3(to.x - fwd.x() * 0.35, to.y - fwd.y() * 0.35, to.z - fwd.z() * 0.35);
            star(f, c, t, 1.6F * e + 0.3F, right, up, 1.0F);
            f.glow(to, 0.7F, BLUE, 0.6F * e);
            for (int i = 0; i < 8; i++) {
                double a = 2.0 * Math.PI * i / 8.0;
                double x = Math.cos(a) * 0.42;
                double y = Math.sin(a) * 0.42 + 0.05 * since;
                f.glow(to.add(right.x() * x + up.x() * y, right.y() * x + up.y() * y, right.z() * x + up.z() * y), 0.03F,
                        WHITE, 5.0F * e);
            }
        }
    }

    /** The star: a hot white point, a blue halo, four thin rays fading out (refvideo_mock.star_real). */
    static void star(RealFxFrame f, Vec3 p, float t, float scale, Vector3f right, Vector3f up, float fade) {
        float tw = (float) SoulStar.twinkle(t);
        f.glow(p, 0.06F * scale, STAR_CORE, 12.0F * fade);
        f.glow(p, 0.4F * scale, BLUE, 0.9F * tw * fade);
        float len = 0.32F * scale * tw;
        for (Vector3f ax : new Vector3f[] {right, up}) {
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                Vec3 b = offset(p, ax, len * sgn);
                f.batch().lineCore(f.rx(p.x), f.ry(p.y), f.rz(p.z), fade, f.rx(b.x), f.ry(b.y), f.rz(b.z), 0.0F,
                        ARM[0] * 4.0F, ARM[1] * 4.0F, ARM[2] * 4.0F, 0.006F * scale);
                f.batch().lineGlow(f.rx(p.x), f.ry(p.y), f.rz(p.z), fade, f.rx(b.x), f.ry(b.y), f.rz(b.z), 0.0F,
                        BLUE[0] * 0.3F, BLUE[1] * 0.3F, BLUE[2] * 0.3F, 0.025F * scale, 0, 0, 0, 0);
            }
        }
    }

    static Vec3 offset(Vec3 p, Vector3f ax, float by) {
        return p.add(ax.x() * by, ax.y() * by, ax.z() * by);
    }

    static float[] scale(float[] c, float k) {
        return new float[] {c[0] * k, c[1] * k, c[2] * k};
    }
}
