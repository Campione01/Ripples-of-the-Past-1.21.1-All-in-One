package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.List;

/** The keys of the classic pictures' texel maps (TexelPlane draws them), and a line of texels. Not client-only: GameTests ask it. */
public final class Texels {
    private Texels() {}

    /** The texel i to the right and j up of the picture's origin. */
    public static long pack(int i, int j) {
        return (long) i << 32 | (j & 0xFFFFFFFFL);
    }

    public static int unpackI(long key) {
        return (int) (key >> 32);
    }

    public static int unpackJ(long key) {
        return (int) key;
    }

    /** The texels {i, j} of a straight line, both ends in it. */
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
}
