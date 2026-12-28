package rotp.addons.twoh.client.canonfx.overwrite.pixel;

/**
 * One tongue of the aura in cells: up to three slim strands that part towards the tip, each with a light core that thins out
 * along it, and ink on the side that looks to the body. Every cell is whole and has one of the few hues. Worker thread; it
 * keeps nothing but its own scratch numbers.
 */
final class PixelTongue {
    private static final int STRANDS = 3;
    private static final int MIDDLE = 1;
    /** Of the side strands this share is left out, or a flame of many tongues would be a hedge of quills. */
    private static final double SIDE_LEFT_OUT = 0.34;
    /** Narrower than this, in cells of half its width, a tongue is one strand, and narrower than the second none at all. */
    private static final double THIN = 2.2;
    private static final double GONE = 0.9;
    /** Half the least width of a strand, in cells: its cells still hang together on a slant. */
    private static final double LEAST = 0.74;
    /** Closer to the middle than this, in blocks, a tongue has no inner side. */
    private static final double NO_SIDE = 0.20;
    /** So far a tongue reaches back over its root behind a body, in half widths; and the half circle a root ends in that is seen. */
    private static final double BEHIND_ROOT = 0.60;
    private static final double ROUND = 0.92;

    private final double[] own = new double[STRANDS];
    private final double[] reach = new double[STRANDS];

    /**
     * @param spine  x and y of its points from the root to the tip, in blocks from the picture's middle, from {@code at} on
     * @param points how many
     * @param wide   half its width at the root, in blocks
     * @param keep   0 to 1: how much of it there is; it narrows and shortens
     * @param number its own
     * @param sided  the side towards the picture's middle is shaded, and a body stands before the root; else the root is round
     * @param cell   in blocks
     */
    void draw(PixelPicture picture, PixelHues hues, float[] spine, int at, int points, double wide, double keep, double number, boolean sided,
              double cell) {
        double width = wide * keep;
        if (width < GONE * cell) {
            return;
        }
        boolean thin = width < THIN * cell;
        for (int k = 0; k < STRANDS; k++) {
            own[k] = chance(number, k + 0.5);
            boolean there = k == MIDDLE || !thin && own[k] >= SIDE_LEFT_OUT;
            reach[k] = !there ? 0.0 : keep * (k == MIDDLE ? 1.0 : 0.50 + 0.36 * own[k]);
        }
        double far = 1.4 * width + cell;
        double x0 = Double.MAX_VALUE;
        double y0 = Double.MAX_VALUE;
        double x1 = -Double.MAX_VALUE;
        double y1 = -Double.MAX_VALUE;
        for (int p = at; p < at + 2 * points; p += 2) {
            x0 = Math.min(x0, spine[p]);
            x1 = Math.max(x1, spine[p]);
            y0 = Math.min(y0, spine[p + 1]);
            y1 = Math.max(y1, spine[p + 1]);
        }
        int i0 = Math.max((int) Math.floor((x0 - far) / cell), -picture.left);
        int i1 = Math.min((int) Math.floor((x1 + far) / cell), picture.width - picture.left - 1);
        int j0 = Math.max((int) Math.floor((y0 - far) / cell), -picture.below);
        int j1 = Math.min((int) Math.floor((y1 + far) / cell), picture.height - picture.below - 1);
        double inner = !sided || Math.abs(spine[at]) < NO_SIDE ? 0.0 : Math.signum(spine[at]);
        for (int j = j0; j <= j1; j++) {
            for (int i = i0; i <= i1; i++) {
                int colour = colour(hues, spine, at, points, (i + 0.5) * cell, (j + 0.5) * cell, wide, keep, number, inner, !sided, far,
                        cell);
                if (colour != PixelPicture.EMPTY) {
                    picture.set(i, j, colour);
                }
            }
        }
    }

    private int colour(PixelHues hues, float[] spine, int at, int points, double x, double y, double wide, double keep, double number,
                       double inner, boolean roundRoot, double far, double cell) {
        double nearest = Double.MAX_VALUE;
        double along = 0.0;
        double side = 0.0;
        double up = 0.0;
        double beforeRoot = 0.0;
        int pieces = points - 1;
        for (int g = 0; g < pieces; g++) {
            int o = at + 2 * g;
            double ax = x - spine[o];
            double ay = y - spine[o + 1];
            double ux = spine[o + 2] - spine[o];
            double uy = spine[o + 3] - spine[o + 1];
            double square = Math.max(ux * ux + uy * uy, 1.0E-12);
            double on = (ax * ux + ay * uy) / square;
            double q = on < 0.0 ? 0.0 : on > 1.0 ? 1.0 : on;
            double dx = ax - ux * q;
            double dy = ay - uy * q;
            double d = dx * dx + dy * dy;
            if (d < nearest) {
                nearest = d;
                along = (g + q) / pieces;
                side = ux * ay - uy * ax;
                up = uy;
                beforeRoot = g == 0 ? on * Math.sqrt(square) : 0.0;
            }
        }
        // behind the root's end a cell is no longer beside the spine
        if (nearest > far * far || !roundRoot && beforeRoot < -BEHIND_ROOT * wide) {
            return PixelPicture.EMPTY;
        }
        if (roundRoot && beforeRoot < 0.0) {
            if (nearest > ROUND * ROUND * wide * wide * keep * keep) {
                return PixelPicture.EMPTY;
            }
            nearest = Math.max(nearest - beforeRoot * beforeRoot, 0.0);
        }
        side = Math.copySign(Math.sqrt(nearest), side);
        double toBody = up >= 0.0 ? inner : -inner;
        int colour = PixelPicture.EMPTY;
        for (int k = 0; k < STRANDS; k++) {
            if (along >= reach[k]) {
                continue;
            }
            double t = along / reach[k];
            // they leave one another towards the tip, and each has a bend of its own
            double middle = wide * keep * ((k - MIDDLE) * (0.46 + 0.42 * t) + 0.38 * t * Math.sin(6.5 * t + 6.28 * own[k] + 2.1 * number));
            double half = wide * keep * (k == MIDDLE ? 0.66 : 0.44) * (1.0 - 0.40 * t) * (1.0 - 0.72 * smooth(2.0 * t - 1.0));
            half = Math.max(half, LEAST * cell);
            double off = (side - middle) / half;
            if (Math.abs(off) >= 1.0) {
                continue;
            }
            if (toBody * off > 0.62 && t < 0.42 && half > 1.6 * cell) {
                colour = hues.ink;
            } else {
                // the core lies a little to the outer side and is as light as the strand is young
                colour = hues.of((1.24 - Math.abs(off + 0.18 * toBody)) * (1.0 - 0.90 * Math.pow(t, 0.95)));
            }
        }
        return colour;
    }

    /** 0 to 1, the same for the same numbers: px_fine's, so that the pictures are those of the sketch. */
    static double chance(double a, double b) {
        double v = Math.sin(a * 12.9898 + b * 78.233) * 43758.5453;
        return v - Math.floor(v);
    }

    static double smooth(double x) {
        double k = Math.min(Math.max(x, 0.0), 1.0);
        return k * k * (3.0 - 2.0 * k);
    }
}
