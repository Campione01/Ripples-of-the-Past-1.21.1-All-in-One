package rotp.addons.twoh.client.canonfx.bend;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.refvideo.RefSeeds;

/**
 * The crack and the arcs of one first mark, grown from the event's own seed: the same on every client, no two events alike. It
 * is one thin crack through the point struck, longer to one side than to the other, with one or two short shoots. Each of its
 * parts is a half sheet that stands on the axis of the blow; where that cuts the body's surface it runs along it, over edges
 * and round sides, whatever the body's model. Not client-only, so that the game-test server can check it.
 */
public final class MarkPaths {
    public static final int MOST_PARTS = 4;
    /** Corners of one part at the most. */
    public static final int MOST_POINTS = 44;
    /** Each arc is rolled anew every tick; the last of them is a single one. */
    public static final int ARC_TICKS = 3;
    public static final int ARCS = 2;
    public static final int ARC_POINTS = 8;

    private static final float LONG_SIZES = 0.56F;
    private static final float SHORT_SIZES = 0.38F;
    private static final float SHOOT = 0.30F;
    private static final float LONG_THICKNESS = 1.0F;
    private static final float SHORT_THICKNESS = 0.85F;
    private static final float SHOOT_THICKNESS = 0.55F;
    /** The half sheet holds for so much of a turn to both sides. */
    static final float SHEET_WIDTH_RADIANS = 1.35F;
    /** How far the fist's middle is taken to lie from the point struck, on the screen. */
    private static final double FIST_BLOCKS = 0.24;

    /**
     * One part of the crack.
     *
     * @param angle     of its half sheet round the blow's axis, in radians
     * @param begin     where it leaves its host, along that, in blocks; 0 at the point struck
     * @param length    in blocks
     * @param thickness 1 for the thickest
     * @param host      the length of the part it leaves, its own for one that leaves the point struck
     * @param along     its corners, in blocks from its beginning, rising from 0 to its length or a little more
     * @param aside     how far each lies beside the straight line, in blocks
     */
    public record Part(float angle, float begin, float length, float thickness, float host, float[] along, float[] aside) {
        /** At {@code at} blocks from its beginning. */
        float asideAt(float at) {
            for (int k = 1; k < along.length; k++) {
                if (at < along[k]) {
                    return aside[k - 1] + (aside[k] - aside[k - 1]) * (at - along[k - 1]) / (along[k] - along[k - 1]);
                }
            }
            return aside[along.length - 1];
        }

        float widest() {
            float widest = 0.0F;
            for (float off : aside) {
                widest = Math.max(widest, Math.abs(off));
            }
            return widest;
        }
    }

    /** One arc of one tick: its corners in blocks from the point struck, x towards the fist, y to the left of that. */
    public record Arc(float[] x, float[] y) {}

    private MarkPaths() {}

    public static List<Part> crack(long seed, float size) {
        CanonRandom random = RefSeeds.random(seed);
        double turn = random.f() * 2.0 * Math.PI;
        Part first = part(random, turn, 0.0F, LONG_SIZES * size * between(random, 0.92, 1.08), LONG_THICKNESS, size, 0.0, null);
        Part second = part(random, turn + Math.PI * between(random, 0.62, 1.38), 0.0F,
                SHORT_SIZES * size * between(random, 0.9, 1.1), SHORT_THICKNESS, size, 0.0, null);
        List<Part> parts = new ArrayList<>(List.of(first, second, shoot(random, first, size)));
        if (random.f() < 0.5F) {
            parts.add(shoot(random, second, size));
        }
        return List.copyOf(parts);
    }

    private static Part shoot(CanonRandom random, Part host, float size) {
        float begin = host.length() * between(random, 0.42, 0.58);
        double leans = side(random) * between(random, 0.7, 1.0);
        return part(random, host.angle(), begin, host.length() * SHOOT, SHOOT_THICKNESS, size, leans, host);
    }

    /** Straight pieces of uneven length with plain corners, as a pane breaks: mostly nearly straight, now and then a sharp short step. */
    private static Part part(CanonRandom random, double angle, float begin, float length, float thickness, float size, double leans,
            @Nullable Part host) {
        float scale = size / MarkShow.SHEET_SIZE;
        float from = host != null ? host.asideAt(begin) : 0.0F;
        float[] along = new float[MOST_POINTS];
        float[] aside = new float[MOST_POINTS];
        aside[0] = from;
        float off = 0.0F;
        int points = 1;
        int side = side(random);
        while (along[points - 1] < length && points < MOST_POINTS) {
            boolean sharp = random.f() < 0.28F;
            float step = scale * (sharp ? between(random, 0.012, 0.03) : between(random, 0.03, 0.12));
            off = off * 0.94F + step * (side * (sharp ? between(random, 0.9, 1.7) : between(random, 0.02, 0.38)) + (float) leans);
            along[points] = along[points - 1] + step;
            aside[points++] = from + off;
            side = random.f() < 0.55F ? -side : side;
        }
        return new Part((float) Math.IEEEremainder(angle, 2.0 * Math.PI), begin, length, thickness,
                host != null ? host.length() : length, java.util.Arrays.copyOf(along, points), java.util.Arrays.copyOf(aside, points));
    }

    static int arcCount(int tick) {
        return tick < ARC_TICKS - 1 ? ARCS : 1;
    }

    /** Those of the {@code tick}-th tick. */
    public static List<Arc> arcs(long seed, int tick) {
        CanonRandom random = RefSeeds.random(seed, 1 + tick);
        List<Arc> arcs = new ArrayList<>(ARCS);
        for (int k = 0; k < arcCount(tick); k++) {
            float[] x = new float[ARC_POINTS];
            float[] y = new float[ARC_POINTS];
            x[0] = (float) (FIST_BLOCKS * between(random, 0.15, 0.40) + between(random, -0.03, 0.03));
            y[0] = between(random, -0.03, 0.03);
            double heading = between(random, 0.5, 1.1) * (k == 0 ? 1 : -1);
            for (int corner = 1; corner < ARC_POINTS; corner++) {
                heading += between(random, -0.75, 0.75);
                double step = between(random, 0.018, 0.034);
                x[corner] = x[corner - 1] + (float) (StrictMath.cos(heading) * step);
                y[corner] = y[corner - 1] + (float) (StrictMath.sin(heading) * step);
            }
            arcs.add(new Arc(x, y));
        }
        return arcs;
    }

    private static int side(CanonRandom random) {
        return random.f() < 0.5F ? -1 : 1;
    }

    private static float between(CanonRandom random, double low, double high) {
        return (float) (low + (high - low) * random.f());
    }

    /**
     * How the crack darkens one place of the body's surface; the shader (bend_mark.fsh) reckons the same for each pixel.
     *
     * @param along  blocks from the point struck, along the surface
     * @param across blocks from the blow's axis
     * @param angle  round that axis, in radians
     * @param soft   half the width of its soft edge, in blocks
     * @return what is left of the surface's own light, 0 to 1
     */
    static float light(List<Part> parts, long seed, float along, float across, float angle, float t, float soft) {
        float reach = MarkShow.reach(t);
        float opened = MarkShow.opened(t);
        float dark = 0.0F;
        float shade = 0.0F;
        for (Part part : parts) {
            float at = along - part.begin();
            float end = part.length() * reach;
            double turn = Math.IEEEremainder(angle - part.angle(), 2.0 * Math.PI);
            if (at < 0.0F || at >= end || part.begin() > part.host() * reach || Math.abs(turn) >= SHEET_WIDTH_RADIANS) {
                continue;
            }
            float off = Math.abs((float) (across * Math.sin(turn)) - part.asideAt(at));
            float taper = 1.0F - at / end;
            float half = halfWidth(part.thickness(), taper, gape(part, seed, at), opened);
            dark = Math.max(dark, (1.0F - MarkShow.smooth(half - soft, half + soft, off)) * Math.min(taper * 10.0F, 1.0F));
            float near = off / (half * 2.0F + 0.005F);
            shade = Math.max(shade, (float) (Math.exp(-near * near) * Math.sqrt(taper)));
        }
        float fade = Math.min(opened * 1.5F, 1.0F);
        return (1.0F - SHADE * shade * fade) * (1.0F - dark * fade);
    }

    /** How much light the crack takes from the surface right beside it. */
    static final float SHADE = 0.30F;

    private static float halfWidth(float thickness, float taper, float gape, float opened) {
        return (0.0016F + 0.0056F * thickness * (float) Math.pow(taper, 0.8) * gape) * (0.45F + 0.55F * opened);
    }

    /** Not one thickness: a crack gapes here and is nearly shut there. */
    private static float gape(Part part, long seed, float at) {
        return 0.75F + 0.7F * BendNoise.at(at * 9.0F + part.angle() * 3.0F, 0.5F, (int) seed);
    }

    /** Numbers for the shader's picture of the paths: values of -LIMIT to LIMIT, two to a texel, each in two bytes. */
    static final class Sheet {
        static final int WIDTH = 48;
        /** Two rows for each part, its head and corners and then how it gapes; one for the arcs of each tick. */
        static final int HEIGHT = 2 * MOST_PARTS + ARC_TICKS;
        static final int FIRST_POINT = 4;
        /** At so many places along a part it is written how it gapes. */
        static final int GAPES = 32;
        private static final float LIMIT = 8.0F;
        /** 0xAABBGGRR, as the game's pictures are written. */
        final int[] texels = new int[WIDTH * HEIGHT];

        Sheet(long seed, List<Part> parts) {
            for (int row = 0; row < parts.size(); row++) {
                Part part = parts.get(row);
                put(2 * row, 0, part.angle(), part.begin());
                put(2 * row, 1, part.length(), part.thickness());
                put(2 * row, 2, part.host(), part.widest());
                put(2 * row, 3, part.along().length / LIMIT, 0.0F);
                for (int k = 0; k < part.along().length; k++) {
                    put(2 * row, FIRST_POINT + k, part.along()[k], part.aside()[k]);
                }
                for (int k = 0; k < GAPES; k++) {
                    put(2 * row + 1, k, gape(part, seed, part.length() * k / (GAPES - 1)), 0.0F);
                }
            }
            for (int tick = 0; tick < ARC_TICKS; tick++) {
                List<Arc> arcs = arcs(seed, tick);
                for (int k = 0; k < arcs.size(); k++) {
                    for (int corner = 0; corner < ARC_POINTS; corner++) {
                        put(2 * MOST_PARTS + tick, k * ARC_POINTS + corner, arcs.get(k).x()[corner], arcs.get(k).y()[corner]);
                    }
                }
            }
        }

        private void put(int row, int column, float first, float second) {
            int a = whole(first);
            int b = whole(second);
            texels[row * WIDTH + column] = a >> 8 | (a & 0xFF) << 8 | (b >> 8) << 16 | (b & 0xFF) << 24;
        }

        private static int whole(float value) {
            return Math.round((Math.clamp(value, -LIMIT, LIMIT) / LIMIT * 0.5F + 0.5F) * 65535.0F);
        }

        /** What the shader reads back. */
        static float value(int high, int low) {
            return ((high * 256 + low) / 65535.0F * 2.0F - 1.0F) * LIMIT;
        }
    }
}
