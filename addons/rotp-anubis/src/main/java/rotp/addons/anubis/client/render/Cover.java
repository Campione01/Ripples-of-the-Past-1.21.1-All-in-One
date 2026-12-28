package rotp.addons.anubis.client.render;

import java.util.Arrays;

import org.joml.Vector3f;

import net.minecraft.util.Mth;

/**
 * How much of a sword there is round any place of its flat side. It is laid into fine cells first and counted once, so that every later
 * question costs the same, however large the round is. All places in texels.
 */
final class Cover {
    static final int CELLS_PER_TEXEL = 8;
    /** To each side of a place: a tooth or notch that is shorter than this along the blade does not show in an even outline. */
    private static final float TOOTH_TEXELS = 2.5F;
    private static final float STEP_TEXELS = 1.5F;

    private final float fromX;
    private final float fromY;
    private final int wide;
    private final int high;
    private final boolean[] there;

    Cover(float fromX, float fromY, float texelsWide, float texelsHigh) {
        this.fromX = fromX;
        this.fromY = fromY;
        wide = Mth.ceil(texelsWide * CELLS_PER_TEXEL);
        high = Mth.ceil(texelsHigh * CELLS_PER_TEXEL);
        there = new boolean[wide * high];
    }

    void addRectangle(float left, float low, float right, float top) {
        for (int y = Math.max(0, cell(low - fromY)); y < Math.min(high, cell(top - fromY)); y++) {
            for (int x = Math.max(0, cell(left - fromX)); x < Math.min(wide, cell(right - fromX)); x++) {
                there[y * wide + x] = true;
            }
        }
    }

    private static int cell(float texels) {
        return Math.round(texels * CELLS_PER_TEXEL);
    }

    /**
     * Whatever a triangle covers, column by column, so that a bent blade can be laid down straight without losing its outline.
     *
     * @param bow of the blade, as {@link ShadeForm} has it
     * @param leftmost nothing of it counts before that
     */
    void addTriangle(Vector3f[] corners, Vector3f bow, float leftmost) {
        float left = Math.max(leftmost, Math.min(corners[0].x, Math.min(corners[1].x, corners[2].x)));
        float right = Math.max(corners[0].x, Math.max(corners[1].x, corners[2].x));
        int last = Math.min(wide - 1, Mth.floor((right - fromX) * CELLS_PER_TEXEL));
        for (int x = Math.max(0, Mth.floor((left - fromX) * CELLS_PER_TEXEL)); x <= last; x++) {
            float at = fromX + (x + 0.5F) / CELLS_PER_TEXEL;
            float low = Float.POSITIVE_INFINITY;
            float top = Float.NEGATIVE_INFINITY;
            for (int i = 0; i < 3 && at >= left; i++) {
                Vector3f from = corners[i];
                Vector3f to = corners[(i + 1) % 3];
                if (from.x != to.x && Math.min(from.x, to.x) <= at && at <= Math.max(from.x, to.x)) {
                    float side = Mth.lerp((at - from.x) / (to.x - from.x), from.y, to.y);
                    low = Math.min(low, side);
                    top = Math.max(top, side);
                }
            }
            if (low <= top) {
                float bent = ShadeForm.bowAt(bow, at) + fromY;
                // Every cell whose middle lies in between.
                int until = Math.min(high - 1, Mth.floor((top - bent) * CELLS_PER_TEXEL - 0.5F));
                for (int y = Math.max(0, Mth.ceil((low - bent) * CELLS_PER_TEXEL - 0.5F)); y <= until; y++) {
                    there[y * wide + x] = true;
                }
            }
        }
    }

    boolean isThere(float placeX, float placeY) {
        int x = Mth.floor((placeX - fromX) * CELLS_PER_TEXEL);
        int y = Mth.floor((placeY - fromY) * CELLS_PER_TEXEL);
        return x >= 0 && x < wide && y >= 0 && y < high && there[y * wide + x];
    }

    /**
     * Leaves of a blade laid down straight only its outline, and that whole: of one with openings or a frame round it not each bar counts.
     * Whatever lies between the two sides is filled, and where there is nothing from side to side they go straight on.
     *
     * @param evenly whether the two sides are to run without teeth and notches as well
     */
    void close(boolean evenly) {
        float[] low = new float[wide];
        float[] top = new float[wide];
        int first = -1;
        int last = -1;
        for (int x = 0; x < wide; x++) {
            int from = 0;
            while (from < high && !there[from * wide + x]) {
                from++;
            }
            if (from == high) {
                continue;
            }
            int to = high;
            while (!there[(to - 1) * wide + x]) {
                to--;
            }
            low[x] = from;
            top[x] = to;
            for (int gap = last + 1; first >= 0 && gap < x; gap++) {
                float way = (float) (gap - last) / (x - last);
                low[gap] = Mth.lerp(way, low[last], from);
                top[gap] = Mth.lerp(way, top[last], to);
            }
            first = first < 0 ? x : first;
            last = x;
        }
        if (first < 0) {
            return;
        }
        low = Arrays.copyOfRange(low, first, last + 1);
        top = Arrays.copyOfRange(top, first, last + 1);
        if (evenly) {
            low = evened(low);
            top = evened(top);
        }
        for (int x = first; x <= last; x++) {
            int from = Math.round(low[x - first]);
            int to = Math.round(top[x - first]);
            for (int y = 0; y < high; y++) {
                there[y * wide + x] = y >= from && y < to;
            }
        }
    }

    /** First what most of the places round each one say, so that a tooth is gone and not only flat, then the mean, for the steps. */
    private static float[] evened(float[] side) {
        float[] steady = new float[side.length];
        for (int i = 0; i < side.length; i++) {
            float[] round = round(side, i, TOOTH_TEXELS);
            Arrays.sort(round);
            steady[i] = round[round.length / 2];
        }
        float[] even = new float[side.length];
        for (int i = 0; i < side.length; i++) {
            float[] round = round(steady, i, STEP_TEXELS);
            float sum = 0;
            for (float place : round) {
                sum += place;
            }
            even[i] = sum / round.length;
        }
        return even;
    }

    /** As many to the one side as to the other, so that a slanting side stays as it is up to its very end. */
    private static float[] round(float[] side, int middle, float texels) {
        int reach = Math.min((int) (texels * CELLS_PER_TEXEL), Math.min(middle, side.length - 1 - middle));
        return Arrays.copyOfRange(side, middle - reach, middle + reach + 1);
    }

    Counted count() {
        int row = wide + 1;
        double[] sums = new double[row * (high + 1)];
        for (int y = 1; y <= high; y++) {
            for (int x = 1; x <= wide; x++) {
                sums[y * row + x] = sums[(y - 1) * row + x] + sums[y * row + x - 1] - sums[(y - 1) * row + x - 1]
                        + (there[(y - 1) * wide + x - 1] ? 1 : 0);
            }
        }
        return new Counted(fromX, fromY, wide, high, sums);
    }

    /** @param sums for each corner of the cells, how much lies to the left of it and below */
    record Counted(float fromX, float fromY, int wide, int high, double[] sums) {
        /** Of the square that reaches {@code radius} to each side of a place. */
        double share(float x, float y, float radius) {
            double cells = sum(x + radius, y + radius) - sum(x - radius, y + radius) - sum(x + radius, y - radius)
                    + sum(x - radius, y - radius);
            float across = 2 * radius * CELLS_PER_TEXEL;
            return cells / (across * across);
        }

        private double sum(float x, float y) {
            float cellX = Mth.clamp((x - fromX) * CELLS_PER_TEXEL, 0, wide);
            float cellY = Mth.clamp((y - fromY) * CELLS_PER_TEXEL, 0, high);
            int left = Math.min((int) cellX, wide - 1);
            int low = Math.min((int) cellY, high - 1);
            int at = low * (wide + 1) + left;
            return Mth.lerp2(cellX - left, cellY - low, sums[at], sums[at + 1], sums[at + wide + 1], sums[at + wide + 2]);
        }
    }
}
