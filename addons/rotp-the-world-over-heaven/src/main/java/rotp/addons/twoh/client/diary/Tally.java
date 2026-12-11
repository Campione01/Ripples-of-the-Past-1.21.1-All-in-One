package rotp.addons.twoh.client.diary;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Souls counted by hand on the diary's pages, the way the page's language counts (coordinator, 2026-12-03, G6; the
 * diary v3 plan agreed on 2026-11-27: the souls in strokes of 正): the Chinese pages write 正 a stroke a soul, five to a
 * character (36 is seven 正 and the first stroke of the eighth); other pages draw four bars and a fifth across them.
 * Pure: a tally is a list of one-pixel-wide boxes {x0, y0, x1, y1} from the top left of its place, at most
 * {@link #HEIGHT} high, the same pen marks each time for the same seed.
 */
enum Tally {
    /** Four bars and a fifth across them, 19 apart: the strokes of the first diary, unchanged. */
    BARS,
    /** 正: the top 一, the middle 丨, the short 一 on its right, the short 丨 on its left, the long 一 under them. */
    ZHENG;

    /** How tall a tally may be: eight rows, and one more where a 正 sits a pixel low. */
    static final int HEIGHT = 9;
    static final int BAR_STEP = 19;
    static final int ZHENG_W = 9;
    static final int ZHENG_STEP = 12;

    /** The count the page's language writes: 正 for the two Chinese pages, the bars for every other one. */
    static Tally of(String languageCode) {
        return "zh_cn".equals(languageCode) || "zh_tw".equals(languageCode) ? ZHENG : BARS;
    }

    /** The inked width of {@code n} souls. */
    int width(int n) {
        if (n <= 0) {
            return 0;
        }
        int full = n / 5;
        int rest = n % 5;
        if (this == ZHENG) {
            return (full + (rest > 0 ? 1 : 0) - 1) * ZHENG_STEP + ZHENG_W;
        }
        return rest == 0 ? (full - 1) * BAR_STEP + 14 : full * BAR_STEP + (rest - 1) * 3 + 2;
    }

    /** The pen marks of {@code n} souls. */
    List<int[]> strokes(int n, long seed) {
        List<int[]> out = new ArrayList<>();
        Random rng = new Random(seed);
        if (this == ZHENG) {
            // the first draw of a Random barely moves between nearby seeds (the pieces' places): 正 starts on the second
            rng.nextInt();
        }
        for (int group = 0; group * 5 < n; group++) {
            int k = Math.min(5, n - group * 5);
            if (this == ZHENG) {
                zheng(out, group * ZHENG_STEP, k, rng);
            }
            else {
                bars(out, group * BAR_STEP, k, rng);
            }
        }
        return out;
    }

    private static void bars(List<int[]> out, int gx, int k, Random rng) {
        for (int i = 0; i < Math.min(4, k); i++) {
            int lean = rng.nextInt(3) == 0 ? 1 : 0;
            out.add(new int[] {gx + i * 3 + lean, 0, gx + i * 3 + lean + 1, 3});
            out.add(new int[] {gx + i * 3, 3, gx + i * 3 + 1, 8});
        }
        if (k == 5) {
            for (int i = 0; i < 14; i++) {
                int y = 6 - (i * 5) / 13;
                out.add(new int[] {gx - 1 + i, y, gx + i, y + 1});
            }
        }
    }

    /**
     * One 正 of {@code k} strokes in a 9 by 8 cell, in the order it is written. By hand: now and then the top stroke
     * ends a pixel short, the short 一 sits a pixel lower or reaches a pixel further, the short 丨 stands a pixel nearer,
     * and the whole character sits a pixel low; its strokes still meet where 正's do.
     */
    private static void zheng(List<int[]> out, int gx, int k, Random rng) {
        int dy = rng.nextInt(4) == 0 ? 1 : 0;
        int topEnd = rng.nextInt(3) == 0 ? 7 : 8;
        int armY = rng.nextInt(4) == 0 ? 4 : 3;
        int armEnd = rng.nextInt(2) == 0 ? 7 : 8;
        int legX = rng.nextInt(4) == 0 ? 2 : 1;
        // 一, 丨, the short 一, the short 丨, the long 一
        int[][] strokes = {
                {gx + 1, 0, gx + topEnd, 1},
                {gx + 4, 1, gx + 5, 7},
                {gx + 5, armY, gx + armEnd, armY + 1},
                {gx + legX, 4, gx + legX + 1, 7},
                {gx, 7, gx + ZHENG_W, 8},
        };
        for (int s = 0; s < k; s++) {
            int[] b = strokes[s];
            out.add(new int[] {b[0], b[1] + dy, b[2], b[3] + dy});
        }
    }
}
