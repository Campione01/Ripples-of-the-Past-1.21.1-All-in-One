package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.Arrays;

import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlare;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura;

/**
 * The part of the flame that lies before the body, so that it stands in it: a veil of tongues that are seen through and rise
 * over all of the body and nowhere else, and few solid ones out of its outline at the ankles, the hips and the shoulders. They
 * are the flame's own tongues, slot by slot, with their age, growth, width and sway; only their roots are on this side. Worker
 * thread only.
 */
final class PixelFront {
    private static final int POINTS = RefAura.SPINE;
    private static final int STRANDS = 3;
    private static final int MIDDLE = 1;
    /** Half the least width of a strand, in cells. */
    private static final double LEAST = 0.74;
    private static final double GONE = 0.9;
    /** What a player's body takes up as it is seen, in blocks: on a larger one the tongues are longer and wider by the same. */
    private static final double PLAYER_WIDE = 1.0;
    private static final double PLAYER_HIGH = 1.8;
    /** Of seven slots so many have a solid tongue before the body. */
    private static final int SOLID_OF_SEVEN = 4;
    /** Half the width of a solid tongue at most, as a share of its length: a wider one would be a ball. */
    private static final double WIDTH_OF_LENGTH = 0.26;
    /** Solid tongues break the outline: they lie over this much of the body's width at most, and never beyond the outer leg. */
    private static final double OUTER_PART = 0.34;
    private static final double OUTER_PART_RAGGED = 0.08;
    /** Where the veil begins that comes out of the breast, and how far it has to go; in shares of the height and in lengths. */
    private static final double BREAST = 0.62;
    private static final double FARTHEST = 1.35;
    private static final double RAGGED = 0.16;
    /** In halves of the face, from its middle: the head down to its chin and up to its crown, and the forehead over the eyes. */
    private static final double CHIN = 0.70;
    private static final double CROWN = 1.30;
    private static final double FOREHEAD = 0.90;

    /**
     * Where tongues root.
     *
     * @param high   in heights of the body from its lowest
     * @param across of the veil's: in half widths of that row; of the solid ones: how far inside the outline, in blocks on a
     *               player's body
     * @param lean   outwards, as a share of the length; {@code length} in blocks and {@code wide} in widths, on a player's body
     */
    private record Root(double high, double across, double lean, double length, double wide) {}

    /** Ankles, upper arms, hips. */
    private static final Root[] OUTLINE = {new Root(0.033, 0.09, 0.30, 0.70, 0.95), new Root(0.52, 0.06, 0.26, 0.62, 0.90),
            new Root(0.25, 0.10, 0.36, 0.66, 1.00)};
    private static final Root[] VEIL = {
            new Root(0.00, 0.52, 0.04, 0.78, 1.25),
            new Root(0.35, 0.72, 0.05, 0.66, 1.05),
            new Root(0.26, 0.48, 0.10, 0.80, 1.40),
            new Root(0.60, 0.74, 0.06, 0.56, 1.10),
            new Root(0.49, 0.30, 0.08, 0.74, 1.30),
            new Root(0.79, 0.60, 0.06, 0.80, 1.25),
            new Root(0.60, 0.10, 0.10, 0.60, 1.05),
            new Root(0.62, 0.84, 0.00, 0.50, 1.35)};

    /** A piece of fewer cells in a gap of the body belongs to nothing that is seen; a hole of more rows is no hole any more. */
    private static final int LOOSE = 14;
    private static final int HOLE = 7;

    private final PixelMask mask = new PixelMask();
    private final boolean[] known = new boolean[mask.width * mask.height];
    private final int[] piece = new int[mask.width * mask.height];
    private final double[] spine = new double[2 * POINTS];
    private final double[] sway = new double[POINTS];
    private final double[] own = new double[STRANDS];
    private final double[] reach = new double[STRANDS];

    private PixelShape shape;
    private AuraFlare flare;
    private double cell;
    /** How much larger than a player's body this one is seen. */
    private double size;
    private double longer;

    /**
     * For the calls that follow.
     *
     * @param longer times the tongues' length
     * @return false where nothing of the body is to be seen: then there is no front
     */
    boolean begin(PixelShape shape, AuraFlare flare, double longer, double cell) {
        this.shape = shape;
        this.flare = flare;
        this.longer = longer;
        this.cell = cell;
        mask.take(shape, cell);
        if (mask.empty()) {
            return false;
        }
        size = Math.sqrt((mask.last - mask.first) * cell * (mask.high - mask.low) * cell / (PLAYER_WIDE * PLAYER_HIGH));
        return true;
    }

    /**
     * The flame behind the body where it is seen through a gap in it, as between an animal's legs: as flame, so without the ink
     * of the tongues' inner sides, which a body covers, and without pieces that hang together with nothing.
     */
    void gaps(PixelPicture behind, PixelHues hues) {
        Arrays.fill(known, false);
        for (int y = mask.low; y < mask.high; y++) {
            for (int x = mask.first; x < mask.last; x++) {
                if (known[y * mask.width + x] || !inGap(behind, x, y)) {
                    continue;
                }
                int count = 0;
                int end = 0;
                piece[end++] = y * mask.width + x;
                known[y * mask.width + x] = true;
                while (count < end) {
                    int o = piece[count++];
                    int px = o % mask.width;
                    int py = o / mask.width;
                    behind.put(px, py, hues.withoutInk(behind.colours[o]));
                    for (int side = 0; side < 4; side++) {
                        int nx = px + (side == 0 ? 1 : side == 1 ? -1 : 0);
                        int ny = py + (side == 2 ? 1 : side == 3 ? -1 : 0);
                        if (nx >= mask.first && nx < mask.last && ny >= mask.low && ny < mask.high && !known[ny * mask.width + nx]
                                && inGap(behind, nx, ny)) {
                            known[ny * mask.width + nx] = true;
                            piece[end++] = ny * mask.width + nx;
                        }
                    }
                }
                for (int n = 0; count < LOOSE && n < count; n++) {
                    behind.colours[piece[n]] = PixelPicture.EMPTY;
                }
            }
        }
    }

    /** A cell of the flame with the body to both sides of it, but none before it. */
    private boolean inGap(PixelPicture behind, int x, int y) {
        int i = x - mask.left;
        int j = y - mask.below;
        return behind.colours[y * mask.width + x] != PixelPicture.EMPTY && i >= mask.start(j) && i < mask.end(j) && !mask.on(i, j);
    }

    /** While a write tears off upwards it leaves no hole over the head: a small one is closed down to the body, a large one is its end. */
    void downToTheBody(PixelPicture behind) {
        for (int x = mask.first; x < mask.last; x++) {
            int top = mask.high - 1;
            while (top >= mask.low && !mask.on(x - mask.left, top - mask.below)) {
                top--;
            }
            if (top < mask.low) {
                continue;
            }
            for (int y = top + 1; y <= top + HOLE && y < behind.height; y++) {
                int colour = behind.colours[y * behind.width + x];
                if (colour != PixelPicture.EMPTY) {
                    for (int under = top + 1; under < y; under++) {
                        behind.put(x, under, colour);
                    }
                    break;
                }
            }
        }
    }

    /** The solid tongues; the head stays free of them. */
    void outline(PixelPicture picture, PixelHues hues) {
        // the newest first, and what one has filled is no longer asked for: the same picture as the later over the earlier
        for (int n = flare.count() - 1; n >= 0; n--) {
            int k = flare.slot(n);
            if (k < 0 || k % 7 >= SOLID_OF_SEVEN) {
                continue;
            }
            double born = born(k);
            Root root = OUTLINE[k / 2 % OUTLINE.length];
            double side = k % 2 == 0 ? 1.0 : -1.0;
            int j = mask.row(root.high + 0.14 * PixelTongue.chance(born, 3.1) - 0.03);
            double x = side > 0.0 ? mask.end(j) * cell - root.across * size : mask.start(j) * cell + root.across * size;
            double length = root.length * (0.55 + 0.85 * PixelTongue.chance(born, 1.3)) * size * longer * grown(n);
            double lean = side * root.lean * (0.5 + 1.3 * PixelTongue.chance(born, 2.2));
            swayOf(n);
            for (int i = 0; i < POINTS; i++) {
                double q = i / (POINTS - 1.0);
                // up along the body first, then out of its outline
                spine[2 * i] = x + lean * length * q * (0.35 + 0.95 * q) + 0.7 * sway[i];
                spine[2 * i + 1] = (j + 0.5) * cell + length * q;
            }
            draw(picture, null, hues, Math.min(0.80 * root.wide * halfWide(n), WIDTH_OF_LENGTH * length), keep(n), k);
        }
    }

    /** The veil; not where a solid tongue lies over it. */
    void veil(PixelPicture picture, PixelPicture solid, PixelHues hues) {
        for (int n = flare.count() - 1; n >= 0; n--) {
            int k = flare.slot(n);
            if (k < 0) {
                continue;
            }
            // half of the slots have two: with all of them there would be no gap left between the tongues
            for (int e = k % 4 < 2 ? 0 : 1; e >= 0; e--) {
                int number = k + 15 * e;
                double born = born(k) + 0.31 * e;
                Root root = VEIL[number / 2 % VEIL.length];
                double side = number % 2 == 0 ? 1.0 : -1.0;
                int j = mask.row(root.high + 0.09 * PixelTongue.chance(born, 3.1) - 0.03);
                double middle = 0.5 * (mask.start(j) + mask.end(j)) * cell;
                double half = 0.5 * (mask.end(j) - mask.start(j)) * cell;
                double x = middle + side * root.across * half + 0.12 * size * (PixelTongue.chance(born, 4.7) - 0.5);
                double length = root.length * (0.75 + 0.5 * PixelTongue.chance(born, 1.3)) * size * longer * grown(n);
                double lean = side * root.lean * (3.0 * PixelTongue.chance(born, 2.2) - 0.6);
                swayOf(n);
                for (int i = 0; i < POINTS; i++) {
                    double q = i / (POINTS - 1.0);
                    spine[2 * i] = x + lean * length * q + 0.9 * sway[i];
                    spine[2 * i + 1] = (j + 0.5) * cell + length * q;
                }
                draw(picture, solid, hues, 0.72 * root.wide * halfWide(n), keep(n), k + 0.37 * e);
            }
        }
    }

    /** Where there is light under the veil its cells have the light's colour, seen through as they are. */
    void lighten(PixelPicture veil, PixelPicture light, PixelPicture solid, PixelHues hues) {
        for (int y = mask.low; y < mask.high; y++) {
            for (int x = mask.first; x < mask.last; x++) {
                int i = x - veil.left;
                int j = y - veil.below;
                int colour = light.get(i, j);
                if (colour != PixelPicture.EMPTY && mask.on(i, j) && solid.get(i, j) == PixelPicture.EMPTY) {
                    veil.set(i, j, hues.shining(colour));
                }
            }
        }
    }

    // ---- a slot of the flame

    /** A number for the tongue a slot has now, the same as long as it lives. */
    private double born(int k) {
        return k + 0.013 * Math.floorMod(RefAura.tongueCount(k, flare.clock()), 71L);
    }

    private double grown(int n) {
        return flare.packed()[n * AuraFlare.STRIDE + 2 * RefAura.SPINE + 1];
    }

    private double keep(int n) {
        return Math.sqrt(Math.min(flare.packed()[n * AuraFlare.STRIDE + 2 * RefAura.SPINE + 2], 1.0F));
    }

    private double halfWide(int n) {
        return 0.5 * flare.packed()[n * AuraFlare.STRIDE + 2 * RefAura.SPINE] * RefAura.PX * size / flare.size();
    }

    /** How far each point of its spine lies beside the straight line from its root to its tip. */
    private void swayOf(int n) {
        float[] p = flare.packed();
        int o = n * AuraFlare.STRIDE;
        double dx = p[o + 2 * POINTS - 2] - p[o];
        double dy = p[o + 2 * POINTS - 1] - p[o + 1];
        double long1 = Math.max(Math.hypot(dx, dy), 1.0E-6);
        for (int i = 0; i < POINTS; i++) {
            sway[i] = ((p[o + 2 * i] - p[o]) * dy - (p[o + 2 * i + 1] - p[o + 1]) * dx) / long1 * size / flare.size();
        }
    }

    // ---- to cells

    /** @param solid null for a solid tongue; for one of the veil what lies over it */
    private void draw(PixelPicture picture, PixelPicture solid, PixelHues hues, double wide, double keep, double number) {
        double width = wide * keep;
        if (width < GONE * cell) {
            return;
        }
        for (int k = 0; k < STRANDS; k++) {
            own[k] = PixelTongue.chance(number, k + 0.5);
            reach[k] = k == MIDDLE ? keep : own[k] < 0.62 ? 0.0 : keep * (0.40 + 0.36 * own[k]);
        }
        double far = 1.4 * width + cell;
        double x0 = Double.MAX_VALUE;
        double y0 = Double.MAX_VALUE;
        double x1 = -Double.MAX_VALUE;
        double y1 = -Double.MAX_VALUE;
        for (int i = 0; i < 2 * POINTS; i += 2) {
            x0 = Math.min(x0, spine[i]);
            x1 = Math.max(x1, spine[i]);
            y0 = Math.min(y0, spine[i + 1]);
            y1 = Math.max(y1, spine[i + 1]);
        }
        boolean veil = solid != null;
        int i0 = Math.max((int) Math.floor((x0 - far) / cell), (veil ? mask.first : 0) - picture.left);
        int i1 = Math.min((int) Math.floor((x1 + far) / cell), (veil ? mask.last : picture.width) - picture.left - 1);
        int j0 = Math.max((int) Math.floor((y0 - far) / cell), (veil ? mask.low : 0) - picture.below);
        int j1 = Math.min((int) Math.floor((y1 + far) / cell), (veil ? mask.high : picture.height) - picture.below - 1);
        for (int j = j0; j <= j1; j++) {
            for (int i = i0; i <= i1; i++) {
                if (picture.get(i, j) != PixelPicture.EMPTY || veil && (!mask.on(i, j) || solid.get(i, j) != PixelPicture.EMPTY)) {
                    continue;
                }
                double x = (i + 0.5) * cell;
                double y = (j + 0.5) * cell;
                double beside = Math.abs(x - shape.faceX);
                double over = y - shape.faceY;
                if (!veil && beside < shape.faceHalf && over > -CHIN * shape.faceHalf && over < CROWN * shape.faceHalf
                        || !veil && tooFarIn(i, j) || !comeOut(i, j, x, y)) {
                    continue;
                }
                double value = value(x, y, width, far, number);
                if (value < 0.0) {
                    continue;
                }
                if (!veil) {
                    picture.set(i, j, hues.of(value));
                    continue;
                }
                double half = 0.5 * (mask.end(j) - mask.start(j));
                double edge = PixelTongue.smooth(Math.abs(i + 0.5 - mask.start(j) - half) / half);
                boolean face = shape.faceSeen && beside < shape.faceHalf && over > -CHIN * shape.faceHalf && over < FOREHEAD * shape.faceHalf;
                picture.set(i, j, hues.veil(0.42 * Math.min(value, 0.85) + 0.14 * edge, face));
            }
        }
    }

    /** Breast and belly are free of solid tongues, and so is what lies between two legs. */
    private boolean tooFarIn(int i, int j) {
        int start = mask.start(j);
        int end = mask.end(j);
        if (i < start || i >= end) {
            return false;
        }
        double part = OUTER_PART + OUTER_PART_RAGGED * (PixelTongue.chance(Math.floorDiv(j, 2), i < 0 ? 1.7 : 4.3) - 0.5);
        int in = Math.min(i - start, end - 1 - i);
        return in >= part * (end - start) || in >= mask.outer(j, i - start < end - 1 - i);
    }

    /** What grows out of the breast has not come everywhere yet. */
    private boolean comeOut(int i, int j, double x, double y) {
        if (shape.shown >= 1.0F) {
            return true;
        }
        double middle = (0.5 * (mask.first + mask.last) - mask.left) * cell;
        double breast = (mask.low + BREAST * (mask.high - mask.low) - mask.below) * cell;
        double ragged = RAGGED * PixelTongue.chance(Math.floorDiv(i, 2), Math.floorDiv(j, 2));
        return Math.hypot(x - middle, y - breast) / size + ragged < FARTHEST * shape.shown;
    }

    /** 0 the deepest to 1 the lightest, -1 beside it. It is pointed at both ends: no body hides its root. */
    private double value(double x, double y, double width, double far, double number) {
        double nearest = Double.MAX_VALUE;
        double along = 0.0;
        double side = 0.0;
        for (int g = 0; g < POINTS - 1; g++) {
            double ax = x - spine[2 * g];
            double ay = y - spine[2 * g + 1];
            double ux = spine[2 * g + 2] - spine[2 * g];
            double uy = spine[2 * g + 3] - spine[2 * g + 1];
            double on = (ax * ux + ay * uy) / Math.max(ux * ux + uy * uy, 1.0E-12);
            double q = on < 0.0 ? 0.0 : on > 1.0 ? 1.0 : on;
            double dx = ax - ux * q;
            double dy = ay - uy * q;
            double d = dx * dx + dy * dy;
            if (d < nearest) {
                nearest = d;
                along = (g + q) / (POINTS - 1);
                side = ux * ay - uy * ax;
            }
        }
        if (nearest > far * far || along <= 0.0 && nearest > cell * cell) {
            return -1.0;
        }
        double away = Math.copySign(Math.sqrt(nearest), side);
        double best = -1.0;
        for (int k = 0; k < STRANDS; k++) {
            if (along >= reach[k]) {
                continue;
            }
            double t = along / reach[k];
            double middle = width * ((k - MIDDLE) * (0.46 * Math.min(4.0 * t, 1.0) + 0.42 * t)
                    + 0.24 * t * Math.sin(4.5 * t + 6.28 * own[k] + 2.1 * number));
            double half = width * (k == MIDDLE ? 0.66 : 0.44) * (0.30 + 0.70 * PixelTongue.smooth(t / 0.28)) * (1.0 - 0.40 * t)
                    * (1.0 - 0.72 * PixelTongue.smooth(2.0 * t - 1.0));
            double off = Math.abs(away - middle) / Math.max(half, LEAST * cell);
            if (off < 1.0) {
                best = Math.max((1.24 - off) * (1.0 - 0.90 * Math.pow(t, 0.95)) * (0.55 + 0.45 * PixelTongue.smooth(t / 0.2)), 0.0);
            }
        }
        return best;
    }
}
