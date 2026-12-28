package rotp.addons.anubis.client.render;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import net.minecraft.util.Mth;
import rotp.addons.anubis.api.BladeCoat;

/**
 * The texels of a blade and the empty places of the same size right beside them, for whatever lies on the steel or stands out of its
 * outline. Beside a flat picture they are on the steps of the picture itself, on a sword of solid texels they follow its edge and its
 * back, and one that has no texels gets a net of its own. Made once for a sword. All lengths are in texels of this grid, all places in
 * the space of the model.
 */
final class CoatGrid {
    /** So far beside the steel there are places. */
    static final int REACH_TEXELS = 5;
    /** What is not known of a texel of a sword that draws itself. */
    static final int UNKNOWN = -1;
    /** The texels of a coarser sword are cut in halves: a vine or a flame is no thicker on it than on our own. */
    private static final float COARSE_FROM_BLOCKS = 0.7F / 16;
    /** A net has as many rows as our own sword, but a broad blade fewer and a needle more. */
    private static final int NET_ROWS = 45;
    private static final int NET_MOST_ROWS = 90;
    private static final int NET_MOST_TEXELS_ACROSS = 7;
    private static final int NET_LEAST_TEXELS_ACROSS = 2;
    /** Texels of a picture lie at whole steps from one another; so far off they may be. */
    private static final float OFF_STEP = 0.1F;
    private static final float ROW_WITHIN = 0.8F;
    private static final float ENDS_WITHIN_SHARE = 0.15F;

    /** A texel of the sword's own picture, or a quarter of one. */
    private record Piece(Vector3f[] corners, Vector3f normal, int rgb, boolean steel) {
        Vector3f middle() {
            return new Vector3f(corners[0]).add(corners[1]).add(corners[2]).add(corners[3]).div(4);
        }
    }

    /**
     * One of a flat side.
     *
     * @param rgb its colour, or {@link #UNKNOWN}
     * @param row from the root of the blade
     * @param fromEdge from the cutting edge to its middle
     * @param front which of the two sides
     * @param seed the same for the place behind it on the other side
     */
    record Steel(Vector3f[] corners, Vector3f normal, int rgb, float row, float fromEdge, boolean front, int seed) {}

    /** One of the narrow sides. @param atEdge on the cutting edge, not on the back */
    record Rim(Vector3f[] corners, Vector3f normal, int rgb, float row, boolean atEdge) {}

    enum Beside { EDGE, BACK, POINT }

    /**
     * An empty place.
     *
     * @param one half of its size, in the plane of the blade
     * @param other the same at a right angle to it
     * @param off from the nearest steel to its middle, half a texel for the places right beside it
     */
    record Air(Vector3f middle, Vector3f one, Vector3f other, float row, float fromEdge, float off, Beside beside, int seed) {}

    final List<Steel> steel = new ArrayList<>();
    final List<Rim> rims = new ArrayList<>();
    final List<Air> air = new ArrayList<>();
    /** What of the coats does not move, once it has been drawn on this sword. */
    final Map<BladeCoat.Kind, CoatRecord> still = new EnumMap<>(BladeCoat.Kind.class);
    /** Where the veins of the dinosaur virus run, once somebody has looked for them: texels, or quarters of them on a narrow blade. */
    @Nullable
    List<Steel> veins;
    final Vector3f toPoint;
    final Vector3f toEdge;
    final Vector3f across;
    /** Whether the sword is a flat picture and nothing else. */
    final boolean isPicture;
    final float texelBlocks;
    final float rows;
    /** Half the way from one flat side to the other. */
    final float halfThickBlocks;

    private final Vector3f zero;
    private final float rootBlocks;
    private final float middleBlocks;
    private final float[] edgeBlocks;
    private final float[] backBlocks;

    /** Of a sword of texels. */
    static CoatGrid of(BladeShape shape) {
        int parts = shape.texelBlocks() > COARSE_FROM_BLOCKS ? 2 : 1;
        List<Piece> flats = new ArrayList<>();
        List<Piece> sides = new ArrayList<>();
        shape.cells().forEach(cell -> cut(cell, parts, cell.flat() ? flats : sides));
        float root = new Vector3f(shape.cuttingLine().getFirst()).sub(shape.grip()).dot(shape.toPoint());
        return new CoatGrid(shape.grip(), shape.toPoint(), shape.toEdge(), shape.across(), root, shape.texelBlocks() / parts, shape.rows() * parts,
                flats, sides, false);
    }

    /**
     * Of a sword that draws itself: a net over its steel, on both sides. How fine it is goes by the blade alone, for before one's own eyes
     * the same model is held smaller than in the world.
     */
    static CoatGrid of(SolidSword sword) {
        float length = sword.point() - sword.root();
        float wide = seenFromTheSide(sword) / length;
        float texel = Math.max(Math.min(Math.max(length / NET_ROWS, wide / NET_MOST_TEXELS_ACROSS), wide / NET_LEAST_TEXELS_ACROSS),
                length / NET_MOST_ROWS);
        return new CoatGrid(sword.zero(), sword.toPoint(), sword.toEdge(), sword.across(), sword.root(), texel, length / texel, net(sword, texel),
                List.of(), true);
    }

    private CoatGrid(Vector3f zero, Vector3f toPoint, Vector3f toEdge, Vector3f across, float rootBlocks, float texelBlocks, float rows,
            List<Piece> flats, List<Piece> sides, boolean isNet) {
        this.zero = zero;
        this.toPoint = toPoint;
        this.toEdge = toEdge;
        this.across = across;
        this.rootBlocks = rootBlocks;
        this.texelBlocks = texelBlocks;
        this.rows = rows;
        List<Piece> blade = flats.stream().filter(Piece::steel).toList();
        float near = (float) blade.stream().mapToDouble(piece -> across(piece.middle())).min().orElse(0);
        float far = (float) blade.stream().mapToDouble(piece -> across(piece.middle())).max().orElse(0);
        middleBlocks = (near + far) / 2;
        halfThickBlocks = Math.max((far - near) / 2, 0.1F * texelBlocks);
        edgeBlocks = new float[Math.max(1, Mth.ceil(rows))];
        backBlocks = new float[edgeBlocks.length];
        measure(blade);
        for (Piece piece : blade) {
            Vector3f middle = piece.middle();
            steel.add(new Steel(piece.corners, piece.normal, piece.rgb, row(middle), fromEdge(middle), piece.normal.dot(across) > 0, seed(middle)));
        }
        for (Piece piece : sides) {
            if (piece.steel) {
                Vector3f middle = piece.middle();
                rims.add(new Rim(piece.corners, piece.normal, piece.rgb, row(middle), fromEdge(middle) < width(row(middle)) / 2));
            }
        }
        boolean onSteps = !blade.isEmpty() && besideSteps(flats);
        if (!blade.isEmpty() && !onSteps) {
            besideLine();
        }
        isPicture = onSteps && !isNet && flats.stream().allMatch(piece -> isOneOf(across(piece.middle()), near, far));
    }

    /** A picture has a front and a back and nothing between them; a model of blocks can lie on the same steps. */
    private boolean isOneOf(float deep, float near, float far) {
        return Math.min(Math.abs(deep - near), Math.abs(deep - far)) < OFF_STEP * texelBlocks;
    }

    private static void cut(BladeCell cell, int parts, List<Piece> into) {
        Vector3f from = cell.corners()[0];
        Vector3f one = new Vector3f(cell.corners()[1]).sub(from).div(parts);
        Vector3f other = new Vector3f(cell.corners()[3]).sub(from).div(parts);
        for (int i = 0; i < parts; i++) {
            for (int j = 0; j < parts; j++) {
                Vector3f at = new Vector3f(one).mul(i).add(new Vector3f(other).mul(j)).add(from);
                into.add(new Piece(new Vector3f[] {at, new Vector3f(at).add(one), new Vector3f(at).add(one).add(other), new Vector3f(at).add(other)},
                        cell.normal(), cell.rgb(), cell.steel()));
            }
        }
    }

    // -- A net over a sword without texels ---------------------------------------------------------------------------------------

    /** Where the steel begins and ends across the blade at one knot of the net. */
    private static final class Deep {
        float near = Float.POSITIVE_INFINITY;
        float far = Float.NEGATIVE_INFINITY;
    }

    /** How large the picture of its steel is from there, in the square of the lengths of its model. */
    private static float seenFromTheSide(SolidSword sword) {
        float both = 0;
        for (SolidSword.Face face : sword.faces()) {
            if (face.steel()) {
                Vector3f[] corners = face.corners();
                both += Math.abs(new Vector3f(corners[1]).sub(corners[0]).cross(new Vector3f(corners[2]).sub(corners[0])).dot(sword.across())) / 2;
            }
        }
        return both / 2;
    }

    private static List<Piece> net(SolidSword sword, float texel) {
        Map<Step, Deep> knots = new HashMap<>();
        for (SolidSword.Face face : sword.faces()) {
            if (face.steel()) {
                float[][] flat = new float[3][];
                for (int i = 0; i < 3; i++) {
                    Vector3f from = new Vector3f(face.corners()[i]).sub(sword.zero());
                    flat[i] = new float[] {(from.dot(sword.toPoint()) - sword.root()) / texel, from.dot(sword.toEdge()) / texel, from.dot(sword.across())};
                }
                lay(flat, knots);
            }
        }
        List<Piece> pieces = new ArrayList<>(2 * knots.size());
        Vector3f one = new Vector3f(sword.toPoint()).mul(texel);
        Vector3f other = new Vector3f(sword.toEdge()).mul(texel);
        knots.forEach((knot, deep) -> {
            Vector3f at = new Vector3f(sword.toPoint()).mul(sword.root() + knot.one * texel).add(new Vector3f(sword.toEdge()).mul(knot.other * texel))
                    .add(sword.zero());
            pieces.add(piece(new Vector3f(sword.across()).mul(deep.far).add(at), one, other, new Vector3f(sword.across())));
            pieces.add(piece(new Vector3f(sword.across()).mul(deep.near).add(at), one, other, new Vector3f(sword.across()).negate()));
        });
        return pieces;
    }

    private static Piece piece(Vector3f at, Vector3f one, Vector3f other, Vector3f normal) {
        return new Piece(new Vector3f[] {at, new Vector3f(at).add(one), new Vector3f(at).add(one).add(other), new Vector3f(at).add(other)}, normal,
                UNKNOWN, true);
    }

    /** Every knot whose middle lies on the triangle, seen from the side. @param flat for each corner along, toward the edge, across */
    private static void lay(float[][] flat, Map<Step, Deep> knots) {
        float area = (flat[1][0] - flat[0][0]) * (flat[2][1] - flat[0][1]) - (flat[1][1] - flat[0][1]) * (flat[2][0] - flat[0][0]);
        if (Math.abs(area) < 1e-6F) {
            return;
        }
        int lastRow = Mth.floor(Math.max(flat[0][0], Math.max(flat[1][0], flat[2][0])));
        int lastSide = Mth.floor(Math.max(flat[0][1], Math.max(flat[1][1], flat[2][1])));
        for (int row = Math.max(0, Mth.floor(Math.min(flat[0][0], Math.min(flat[1][0], flat[2][0])))); row <= lastRow; row++) {
            for (int side = Mth.floor(Math.min(flat[0][1], Math.min(flat[1][1], flat[2][1]))); side <= lastSide; side++) {
                float x = row + 0.5F;
                float y = side + 0.5F;
                float a = ((flat[1][0] - x) * (flat[2][1] - y) - (flat[1][1] - y) * (flat[2][0] - x)) / area;
                float b = ((flat[2][0] - x) * (flat[0][1] - y) - (flat[2][1] - y) * (flat[0][0] - x)) / area;
                float c = 1 - a - b;
                if (a >= 0 && b >= 0 && c >= 0) {
                    float deep = a * flat[0][2] + b * flat[1][2] + c * flat[2][2];
                    Deep knot = knots.computeIfAbsent(new Step(row, side), unused -> new Deep());
                    knot.near = Math.min(knot.near, deep);
                    knot.far = Math.max(knot.far, deep);
                }
            }
        }
    }

    // -- Measures ----------------------------------------------------------------------------------------------------------------

    private void measure(List<Piece> blade) {
        for (int i = 0; i < edgeBlocks.length; i++) {
            float edge = Float.NEGATIVE_INFINITY;
            float back = Float.POSITIVE_INFINITY;
            for (Piece piece : blade) {
                Vector3f middle = piece.middle();
                if (Math.abs(row(middle) - i - 0.5F) <= ROW_WITHIN) {
                    edge = Math.max(edge, side(middle) + texelBlocks / 2);
                    back = Math.min(back, side(middle) - texelBlocks / 2);
                }
            }
            boolean gap = edge < back;
            edgeBlocks[i] = gap ? edgeBlocks[Math.max(0, i - 1)] : edge;
            backBlocks[i] = gap ? backBlocks[Math.max(0, i - 1)] : back;
        }
    }

    /** How wide the blade is there. */
    float width(float row) {
        return (at(edgeBlocks, row) - at(backBlocks, row)) / texelBlocks;
    }

    /**
     * A place on the blade or beside it.
     *
     * @param fromEdge from the cutting edge toward the back; less than 0 out of the edge
     * @param acrossBlocks from the middle of the steel to one of its flat sides
     */
    Vector3f place(float row, float fromEdge, float acrossBlocks) {
        return place(row, at(edgeBlocks, row) - fromEdge * texelBlocks).add(new Vector3f(across).mul(acrossBlocks));
    }

    /**
     * Whether what stands at this place is there while only a part of the blade is whole. It does not end in a line: the nearer to the end,
     * the fewer places are left.
     *
     * @param wholeUntil share of the blade from its root, 1 for all of it
     */
    boolean isThere(Vector3f place, float wholeUntil) {
        return wholeUntil >= 1 || row(place) / rows < wholeUntil - ENDS_WITHIN_SHARE * Coats.part(seed(place), 61);
    }

    private static float at(float[] line, float row) {
        float place = Mth.clamp(row - 0.5F, 0, line.length - 1);
        int before = (int) place;
        return Mth.lerp(place - before, line[before], line[Math.min(before + 1, line.length - 1)]);
    }

    private float side(Vector3f place) {
        return new Vector3f(place).sub(zero).dot(toEdge);
    }

    private float across(Vector3f place) {
        return new Vector3f(place).sub(zero).dot(across);
    }

    private float row(Vector3f place) {
        return (new Vector3f(place).sub(zero).dot(toPoint) - rootBlocks) / texelBlocks;
    }

    private float fromEdge(Vector3f place) {
        return (at(edgeBlocks, row(place)) - side(place)) / texelBlocks;
    }

    private int seed(Vector3f place) {
        return Math.round(row(place) * 2) * 0x1F1F1F1F ^ Math.round(side(place) / texelBlocks * 2) * 0x5BD1E995;
    }

    // -- The places beside the steel ---------------------------------------------------------------------------------------------

    private void add(Vector3f middle, Vector3f one, Vector3f other) {
        float row = row(middle);
        if (row < 0) {
            return;
        }
        float fromEdge = fromEdge(middle);
        float overBack = fromEdge - width(row);
        float overPoint = row - rows;
        Beside beside = overPoint > Math.max(-fromEdge, overBack) ? Beside.POINT : -fromEdge > overBack ? Beside.EDGE : Beside.BACK;
        float nearest = Float.POSITIVE_INFINITY;
        for (Steel texel : steel) {
            nearest = Math.min(nearest, Mth.square(texel.row - row) + Mth.square(texel.fromEdge - fromEdge));
        }
        air.add(new Air(middle, one, other, row, fromEdge, Math.max(Mth.sqrt(nearest) - 0.5F, 0), beside, seed(middle)));
    }

    private record Step(int one, int other) {}

    /** @return false when the texels do not all lie on the same steps: nothing has been added then */
    private boolean besideSteps(List<Piece> flats) {
        Piece first = flats.stream().filter(Piece::steel).findFirst().orElseThrow();
        Vector3f one = new Vector3f(first.corners[1]).sub(first.corners[0]);
        Vector3f other = new Vector3f(first.corners[3]).sub(first.corners[0]);
        Vector3f from = first.middle();
        Map<Step, Integer> far = new HashMap<>();
        Deque<Step> next = new ArrayDeque<>();
        for (Piece piece : flats) {
            Step step = step(piece, from, one, other);
            if (step == null && piece.steel) {
                return false;
            }
            if (step != null && far.put(step, 0) == null && piece.steel) {
                next.add(step);
            }
        }
        from.add(new Vector3f(across).mul(middleBlocks - across(from)));
        while (!next.isEmpty()) {
            Step at = next.remove();
            int steps = far.get(at) + 1;
            for (int i = 0; i < 4 && steps <= REACH_TEXELS; i++) {
                Step to = new Step(at.one + (i == 0 ? 1 : i == 1 ? -1 : 0), at.other + (i == 2 ? 1 : i == 3 ? -1 : 0));
                if (far.putIfAbsent(to, steps) == null) {
                    next.add(to);
                    add(new Vector3f(one).mul(to.one).add(new Vector3f(other).mul(to.other)).add(from), new Vector3f(one).div(2),
                            new Vector3f(other).div(2));
                }
            }
        }
        return true;
    }

    /** Null when it does not lie on the same steps, or is of another size. */
    @Nullable
    private static Step step(Piece piece, Vector3f from, Vector3f one, Vector3f other) {
        float size = new Vector3f(piece.corners[1]).sub(piece.corners[0]).cross(new Vector3f(piece.corners[3]).sub(piece.corners[0])).length();
        float same = new Vector3f(one).cross(other).length();
        Vector3f way = piece.middle().sub(from);
        float a = way.dot(one) / one.lengthSquared();
        float b = way.dot(other) / other.lengthSquared();
        boolean fits = Math.abs(a - Math.round(a)) < OFF_STEP && Math.abs(b - Math.round(b)) < OFF_STEP && Math.abs(size / same - 1) < OFF_STEP;
        return fits ? new Step(Math.round(a), Math.round(b)) : null;
    }

    private void besideLine() {
        Vector3f one = new Vector3f(toPoint).mul(texelBlocks / 2);
        Vector3f other = new Vector3f(toEdge).mul(texelBlocks / 2);
        for (int i = 0; i < rows; i++) {
            for (int k = 0; k < REACH_TEXELS; k++) {
                add(place(i + 0.5F, at(edgeBlocks, i + 0.5F) + (k + 0.5F) * texelBlocks), one, other);
                add(place(i + 0.5F, at(backBlocks, i + 0.5F) - (k + 0.5F) * texelBlocks), one, other);
            }
        }
        float middle = (at(edgeBlocks, rows) + at(backBlocks, rows)) / 2;
        for (int k = 0; k < REACH_TEXELS; k++) {
            add(place(rows + k + 0.5F, middle), one, other);
        }
    }

    private Vector3f place(float row, float sideBlocks) {
        return new Vector3f(toPoint).mul(rootBlocks + row * texelBlocks).add(new Vector3f(toEdge).mul(sideBlocks))
                .add(new Vector3f(across).mul(middleBlocks)).add(zero);
    }
}
