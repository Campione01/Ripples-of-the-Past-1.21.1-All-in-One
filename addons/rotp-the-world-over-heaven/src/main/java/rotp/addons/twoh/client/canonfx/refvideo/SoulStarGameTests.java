package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.List;

import org.joml.Vector3f;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * The classic soul star's layering without a client renderer: the vapour squares are composited after the added light,
 * so each must leave out exactly what the texel draws after it cover from the viewer's eye (RA-43 d).
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulStarGameTests {
    private static final int GRID = 23;

    private SoulStarGameTests() {}

    /** A camera at {@code eye} looking along {@code fwd}, with the orthonormal left and up FxDraw's context gives. */
    private record View(Vec3 eye, Vector3f fwd, Vector3f right, Vector3f up) {
        static View looking(Vec3 eye, Vector3f fwd) {
            Vector3f f = new Vector3f(fwd).normalize();
            Vector3f left = new Vector3f(0, 1, 0).cross(f).normalize();
            Vector3f up = new Vector3f(f).cross(left);
            return new View(eye, f, new Vector3f(left).negate(), up);
        }
    }

    @GameTest(template = "empty")
    public static void soulStarVapourLeavesLaterTexelsUncovered(GameTestHelper helper) {
        Vec3 victim = new Vec3(1.2, 65.6, 7.0);
        Vec3 eroder = new Vec3(0.5, 66.0, 0.5);
        View own = View.looking(new Vec3(0.5, 66.62, 0.5), new Vector3f(0.1F, -0.05F, 1.0F));
        View side = View.looking(new Vec3(-5.0, 66.4, 3.5), new Vector3f(1.0F, 0.0F, 0.1F));
        int cutOwn = 0;
        int cutSide = 0;
        for (View view : List.of(own, side)) {
            for (double t = 0.0; t <= 24.0; t += 0.5) {
                List<SoulStar.Draw> draws = SoulStar.draws(victim, eroder, t, 20.0, true, true, view.fwd(), view.right(),
                        view.up());
                for (int n = 0; n < draws.size(); n++) {
                    SoulStar.Draw square = draws.get(n);
                    if (square.texels() != null) {
                        continue;
                    }
                    List<double[]> pieces = SoulStar.uncovered(draws, n, view.eye(), view.fwd(), view.right(), view.up());
                    String where = (view == own ? "eroder" : "bystander") + " view, t " + t + ", square " + n;
                    double h = square.half();
                    double area = 0.0;
                    for (int a = 0; a < pieces.size(); a++) {
                        double[] p = pieces.get(a);
                        helper.assertTrue(p[0] >= -h && p[1] >= -h && p[2] <= h && p[3] <= h && p[0] < p[2] && p[1] < p[3],
                                "A vapour piece leaves its square or is empty: " + where);
                        area += (p[2] - p[0]) * (p[3] - p[1]);
                        for (int b = a + 1; b < pieces.size(); b++) {
                            double[] q = pieces.get(b);
                            helper.assertTrue(Math.min(p[2], q[2]) <= Math.max(p[0], q[0])
                                    || Math.min(p[3], q[3]) <= Math.max(p[1], q[1]), "Vapour pieces overlap: " + where);
                        }
                    }
                    if (area < 4.0 * h * h - 1e-12) {
                        if (view == own) cutOwn++;
                        else cutSide++;
                    }
                    for (int gx = 0; gx < GRID; gx++) {
                        for (int gy = 0; gy < GRID; gy++) {
                            double x = ((gx + 0.43) / GRID * 2.0 - 1.0) * h;
                            double y = ((gy + 0.61) / GRID * 2.0 - 1.0) * h;
                            int covered = covered(draws, n, view, x, y);
                            if (covered < 0) {
                                continue;
                            }
                            boolean drawn = false;
                            for (double[] p : pieces) {
                                drawn |= x > p[0] && x < p[2] && y > p[1] && y < p[3];
                            }
                            helper.assertTrue(drawn != (covered == 1), (drawn ? "Vapour drawn over a later texel"
                                    : "Vapour missing where nothing covers it") + ": " + where + " at " + x + ", " + y);
                        }
                    }
                }
            }
        }
        // the eroder's view of rc-a-340/341: the trail lies behind the star along the line of sight
        helper.assertTrue(cutOwn > 0, "The star never met its vapour in the eroder's view");
        helper.assertTrue(cutSide > 0, "The star never met its vapour in a bystander's view");
        helper.succeed();
    }

    /**
     * 1 if the ray from the eye through the square's point (x, y) meets a texel of a later texel draw on its plane, 0 if
     * not, -1 if it passes within a hair of a texel edge (either answer is right there).
     */
    private static int covered(List<SoulStar.Draw> draws, int n, View view, double x, double y) {
        Vector3f r = view.right();
        Vector3f u = view.up();
        Vec3 ray = draws.get(n).at().add(r.x() * x + u.x() * y, r.y() * x + u.y() * y, r.z() * x + u.z() * y)
                .subtract(view.eye());
        double depth = dot(ray, view.fwd());
        if (depth <= 0.0) {
            return 0;
        }
        int answer = 0;
        for (int m = n + 1; m < draws.size(); m++) {
            SoulStar.Draw d = draws.get(m);
            if (d.texels() == null) {
                continue;
            }
            double od = dot(d.at().subtract(view.eye()), view.fwd());
            if (od <= 0.0) {
                continue;
            }
            Vec3 local = view.eye().add(ray.scale(od / depth)).subtract(d.at());
            double a = dot(local, r) * 16.0;
            double b = dot(local, u) * 16.0;
            if (Math.abs(a - Math.rint(a)) < 1e-6 || Math.abs(b - Math.rint(b)) < 1e-6) {
                answer = -1;
            } else if (d.texels().containsKey(MarkCracks.pack((int) Math.floor(a), (int) Math.floor(b)))) {
                return 1;
            }
        }
        return answer;
    }

    private static double dot(Vec3 v, Vector3f a) {
        return v.x * a.x() + v.y * a.y() + v.z * a.z();
    }
}
