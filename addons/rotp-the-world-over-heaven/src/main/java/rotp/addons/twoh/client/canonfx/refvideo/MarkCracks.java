package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * The cracks of a first mark (ADDENDUM-55 sections 2, 9; reference "mark"): pure. Four clusters, one every 2 ticks, the
 * first at the touched point and the rest within 0.55 block; each a jagged path one texel wide that crawls out in 2
 * ticks, stays 3 and breaks up from its end in 3 (ordered dither), with one or two forks; a violet sheen texel below
 * and right of each crack texel, and a white spark at the touch for the first 2 ticks. Texels are 1/16 block on a
 * plane turned to the viewer. Same seed, same cracks on every client (refvideo_proto.crack_clusters).
 */
@OnlyIn(Dist.CLIENT)
public final class MarkCracks {
    public static final int CRACK = 0x0A0612;
    public static final int CRACK_SHEEN = 0x7E66CC;
    public static final int SPARK = 0xFFFFFF;
    public static final int SPARK_EDGE = 0xC9BCFF;
    public static final int CLUSTERS = 4;
    public static final float GAP = 2.0F;
    public static final float GROW = 2.0F;
    public static final float HOLD = 3.0F;
    public static final float FADE = 3.0F;
    public static final float LIFE = GROW + HOLD + FADE;
    public static final double RADIUS = 0.55;
    /** The cracks' plane lies this far in front of the touched point, toward the viewer: they crack the air. */
    public static final float FRONT = 0.3F;
    public static final float TICKS = (CLUSTERS - 1) * GAP + LIFE;
    static final double PX = 1.0 / 16.0;

    /** One texel of a crack and how far along its path it lies (texels). */
    public record Texel(int i, int j, double along) {}

    /** One cluster: its start (ticks after the touch), its origin (blocks on the plane) and its texels in path order. */
    public record Crack(float start, double ox, double oy, List<Texel> texels, double total) {}

    private record Node(int i, int j, double along, double angle) {}

    private MarkCracks() {}

    public static long pack(int i, int j) {
        return (long) i << 32 | (j & 0xFFFFFFFFL);
    }

    public static int unpackI(long key) {
        return (int) (key >> 32);
    }

    public static int unpackJ(long key) {
        return (int) key;
    }

    /** The clusters of one touch (the prototype's crack_clusters, call for call on the same splitmix64 stream). */
    public static List<Crack> clusters(long seed, int clusters, float gap, double radius) {
        List<Crack> out = new ArrayList<>(clusters);
        for (int c = 0; c < clusters; c++) {
            CanonRandom r = RefSeeds.random(seed, 4, c);
            double ox = 0.0;
            double oy = 0.0;
            if (c != 0) {
                double a = r.f() * 2.0 * Math.PI;
                double d = radius * (0.35 + 0.65 * r.f());
                ox = Math.cos(a) * d;
                oy = Math.sin(a) * d * 1.2;
            }
            int si = (int) Math.floor(ox * 16.0);
            int sj = (int) Math.floor(oy * 16.0);
            int segs = 5 + (int) (r.f() * 4);
            double dir0 = r.f() * 2.0 * Math.PI;
            List<Node> nodes = new ArrayList<>();
            List<Texel> texels = new ArrayList<>(path(r, si, sj, segs, 2, 3, dir0, 0.0, nodes));
            int forks = 1 + (int) (r.f() * 2);
            for (int b = 0; b < forks; b++) {
                Node n = nodes.get(2 + (int) (r.f() * Math.max(1, nodes.size() - 3)));
                double turn = 0.6 + 0.5 * r.f();
                turn *= r.f() < 0.5 ? 1 : -1;
                List<Texel> fork = path(r, n.i(), n.j(), 3, 2, 2, n.angle() + turn, n.along(), new ArrayList<>());
                texels.addAll(fork.subList(1, fork.size()));
            }
            double total = 0.0;
            for (Texel t : texels) {
                total = Math.max(total, t.along());
            }
            out.add(new Crack(c * gap, ox, oy, List.copyOf(texels), total));
        }
        return out;
    }

    public static List<Crack> clusters(long seed) {
        return clusters(seed, CLUSTERS, GAP, RADIUS);
    }

    /** A jagged path on the texel grid from (i, j): its texels with their distance along, the first one included. */
    private static List<Texel> path(CanonRandom r, int i, int j, int segs, int lenMin, int lenMax, double dir0,
                                    double along0, List<Node> nodes) {
        List<Texel> out = new ArrayList<>();
        double ang = dir0;
        double along = 0.0;
        out.add(new Texel(i, j, along0));
        double sign = r.f() < 0.5 ? 1.0 : -1.0;
        nodes.add(new Node(i, j, along0, ang));
        for (int s = 0; s < segs; s++) {
            ang += sign * (0.3 + 0.6 * r.f());
            if (r.f() < 0.75) {
                sign = -sign;
            }
            int len = lenMin + (int) (r.f() * (lenMax - lenMin + 1));
            // the prototype rounds half to even (Python's round)
            int i1 = i + (int) Math.rint(Math.cos(ang) * len);
            int j1 = j + (int) Math.rint(Math.sin(ang) * len);
            List<int[]> line = bresenham(i, j, i1, j1);
            for (int k = 1; k < line.size(); k++) {
                along += 1.0;
                out.add(new Texel(line.get(k)[0], line.get(k)[1], along0 + along));
            }
            i = i1;
            j = j1;
            nodes.add(new Node(i, j, along0 + along, ang));
        }
        return out;
    }

    public static List<int[]> bresenham(int i0, int j0, int i1, int j1) {
        List<int[]> pts = new ArrayList<>();
        int di = Math.abs(i1 - i0);
        int dj = -Math.abs(j1 - j0);
        int si = i0 < i1 ? 1 : -1;
        int sj = j0 < j1 ? 1 : -1;
        int err = di + dj;
        int i = i0;
        int j = j0;
        while (true) {
            pts.add(new int[] {i, j});
            if (i == i1 && j == j1) {
                break;
            }
            int e2 = 2 * err;
            if (e2 >= dj) {
                err += dj;
                i += si;
            }
            if (e2 <= di) {
                err += di;
                j += sj;
            }
        }
        return pts;
    }

    /** 0 while crawling or holding, rising to 1 over the break-up. */
    public static double breakUp(double age) {
        return Math.max(0.0, Math.min(1.0, (age - GROW - HOLD) / FADE));
    }

    /** How far along (texels) a cluster has crawled at its age. */
    public static double reveal(Crack c, double age) {
        return c.total() * Math.min(1.0, age / GROW) + 0.5;
    }

    /** The texels (packed i, j -> colour) of all clusters t ticks after the touch (crack_texels). */
    public static Long2IntLinkedOpenHashMap texels(List<Crack> cracks, double t, double density, boolean sheen) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        for (Crack c : cracks) {
            double a = t - c.start();
            if (a < 0 || a >= LIFE) {
                continue;
            }
            double reveal = reveal(c, a);
            double v = breakUp(a);
            LongLinkedOpenHashSet own = new LongLinkedOpenHashSet();
            for (Texel x : c.texels()) {
                if (x.along() > reveal) {
                    continue;
                }
                double q = v * (0.6 + 0.8 * x.along() / Math.max(c.total(), 1.0));
                if (RefSeeds.kept(x.i(), x.j(), density * (1.0 - q))) {
                    own.add(pack(x.i(), x.j()));
                }
            }
            if (sheen) {
                for (long k : own) {
                    long s = pack(unpackI(k) + 1, unpackJ(k) - 1);
                    if (!own.contains(s) && !out.containsKey(s)) {
                        out.put(s, CRACK_SHEEN);
                    }
                }
            }
            for (long k : own) {
                out.put(k, CRACK);
            }
        }
        return out;
    }

    /** The touch's spark for the first 2 ticks (added light). */
    public static Long2IntLinkedOpenHashMap spark(double t) {
        Long2IntLinkedOpenHashMap out = new Long2IntLinkedOpenHashMap();
        if (t < 0 || t >= 2) {
            return out;
        }
        out.put(pack(0, 0), SPARK);
        out.put(pack(1, 0), SPARK);
        out.put(pack(0, 1), SPARK);
        out.put(pack(1, 1), SPARK);
        if (t < 1) {
            out.put(pack(-1, 0), SPARK_EDGE);
            out.put(pack(2, 1), SPARK_EDGE);
            out.put(pack(0, 2), SPARK_EDGE);
            out.put(pack(1, -1), SPARK_EDGE);
        }
        return out;
    }

    /**
     * The visible segments of the cracks for the realistic version (blocks on the plane): consecutive texels of a path
     * that touch, each with the cluster's fade (1 - break-up).
     */
    public static List<double[]> segments(List<Crack> cracks, double t) {
        List<double[]> out = new ArrayList<>();
        for (Crack c : cracks) {
            double a = t - c.start();
            if (a < 0 || a >= LIFE) {
                continue;
            }
            double reveal = reveal(c, a);
            double fade = 1.0 - breakUp(a);
            if (fade <= 0.01) {
                continue;
            }
            Texel prev = null;
            for (Texel x : c.texels()) {
                if (x.along() > reveal) {
                    continue;
                }
                if (prev != null && Math.abs(x.along() - prev.along()) <= 1.5
                        && Math.hypot(x.i() - prev.i(), x.j() - prev.j()) <= 2.5) {
                    out.add(new double[] {(prev.i() + 0.5) * PX, (prev.j() + 0.5) * PX, (x.i() + 0.5) * PX,
                            (x.j() + 0.5) * PX, fade});
                }
                prev = x;
            }
        }
        return out;
    }
}
