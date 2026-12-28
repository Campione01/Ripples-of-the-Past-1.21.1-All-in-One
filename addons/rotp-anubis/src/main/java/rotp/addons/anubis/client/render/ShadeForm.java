package rotp.addons.anubis.client.render;

import static org.lwjgl.opengl.GL33C.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Matrix3d;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;

import net.minecraft.util.Mth;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;

/**
 * What the second blade has to know of a sword: where its blade lies, and how much sword there is round any place of its flat side.
 * Everything in texels. Those of a flat picture are the picture's own, of 16 by 16, however fine the real one is. The numbers of the
 * shader were found on the game's iron sword, and a blade that is longer, broader or elsewhere is told to it as a change from that one.
 * Every other sword is laid on a plane of its own through the middle of its steel, in texels that make its blade as broad as the iron one.
 * Holds GL objects; render thread only.
 */
final class ShadeForm {
    /** A sword as somebody has read it. One object stands for it as long as it is kept, and its form goes by that. */
    sealed interface Sword permits BladeShape, SolidSword {}

    /**
     * How a blade lies in the texels of its form.
     *
     * @param toModel from these texels to the space of the model
     * @param middle a place on the line through the middle of the blade, or for a bent one on the line its bow counts from
     * @param root way along from there to where the blade begins
     * @param point and to where it ends
     * @param rootOnIron the place on the iron sword that the root counts as
     * @param bow as {@link #bowAt}, toward the edge
     * @param outBy how much farther than on the iron sword the second blade stands out, as a share
     * @param glassBehindTexels how far behind the middle of the steel the glass lies, seen from either side
     */
    private record Lie(Matrix4f toModel, Vector2f along, Vector2f toEdge, Vector2f middle, float root, float point, float rootOnIron,
            float halfWide, Vector3f bow, float outBy, float glassBehindTexels) {}

    private static final float TEXELS = 16;
    /** Everything lies round this depth: the middle of an item's picture. */
    static final float MIDDLE_DEEP = TEXELS / 2;
    /** On the iron sword, from the middle of the picture along its diagonal. */
    private static final float IRON_ROOT = -1.1525F;
    private static final float IRON_POINT = 11.3137F;
    private static final float IRON_HALF_WIDE = 2.1213F;
    private static final float WIDTH_FROM_SHARE = 0.58F;
    private static final float WIDTH_TO_SHARE = 0.75F;

    /** An item's picture is this deep in the middle of its model. */
    private static final float NEAR_SIDE = 7.4F;
    private static final float FAR_SIDE = 8.6F;
    private static final float STRAIGHT = 0.99F;
    /** The line from the fist to the point runs a little beside the diagonal the blade is painted on. */
    private static final float NEARLY_DIAGONAL = Mth.cos(12 * Mth.DEG_TO_RAD);

    private static final float SHEET_FROM = -2;
    private static final float SHEET_TEXELS = 20;
    private static final int SHEET_PIXELS = 128;
    private static final float[] KEEN_RADII = {0.42F, 1.55F, 1.15F, 1.5F};
    private static final float[] NEAR_RADII = {1, 0.45F};
    /** The steps of a slanting blade come again after 1.414 texels: two looks half of that apart give a straight edge. */
    private static final float HALF_A_STEP = 0.35355F;

    /** How far what is drawn reaches beyond the steel. */
    private static final float BELOW_ROOT = 4;
    private static final float BEYOND_POINT = 3.5F;
    private static final float BEFORE_EDGE = 1;
    private static final float BEYOND_BACK = 6.5F;

    /**
     * Of a sword on a plane of its own. Behind a flat picture the glass goes on behind the guard and fades there; here it ends with the
     * blade, so its root counts as that place on the iron sword at which the glass has only just begun.
     */
    private static final float GLASS_BEGINS = -3.3F;
    /** What of the hilt can hide the glass, and the empty rim round it all that the glass melts into. */
    private static final float HILT_TEXELS = 5;
    private static final float BESIDE_BLADE_TEXELS = 4;
    private static final float RIM_TEXELS = 2;
    private static final int PIXELS_PER_TEXEL = 5;
    private static final int MOST_PIXELS = 1024;
    /** A blade nearly a hundred times as long as wide: nobody would see glass behind a needle, and its sheets would have no end. */
    private static final float LONGEST_TEXELS = 400;
    private static final int SECTIONS = 64;
    /** The strip behind a bent blade. One that is bent less than this is drawn as a straight one. */
    private static final int BENT_PIECES = 16;
    private static final float LEAST_BENT_TEXELS = 0.1F;
    /** A slender blade hides more of the glass than it shows, so that stands out farther; any more, and air would show between the two. */
    private static final float MOST_OUT_BY = 1.4F;
    /** A part of a model may be a mere plane through its middle: in the very same place the glass would show through it in stripes. */
    private static final float BEHIND_A_PLANE_TEXELS = 0.05F;
    /** What draws itself and is not at least so many times longer than its blade is wide is no sword. */
    private static final float LONGER_THAN_WIDE = 3;
    /** Nearer to the middle than this, a face says by its direction to which side it belongs. */
    private static final float IN_THE_MIDDLE_TEXELS = 0.05F;
    private static final float FLAT_SIDE = 0.7F;

    private final Lie lie;
    private final Vector2f sheetFrom;
    private final Vector2f sheetTexels;
    private final int keenSheet;
    private final int nearSheet;
    @Nullable
    private final Steel steel;

    /**
     * @param blade the steel the glass has its outline from
     * @param sword all that can hide it
     * @param steel null when nothing is to be drawn on it
     */
    private ShadeForm(Lie lie, Vector2f sheetFrom, Vector2f sheetTexels, int pixelsWide, int pixelsHigh, Cover.Counted blade,
            Cover.Counted sword, @Nullable Steel steel) {
        this.lie = lie;
        this.sheetFrom = sheetFrom;
        this.sheetTexels = sheetTexels;
        this.steel = steel;
        float stepX = lie.along.x * HALF_A_STEP;
        float stepY = lie.along.y * HALF_A_STEP;
        keenSheet = sheet(GL_RGBA16F, GL_RGBA, KEEN_RADII, pixelsWide, pixelsHigh,
                (x, y, r) -> (blade.share(x - stepX, y - stepY, r) + blade.share(x + stepX, y + stepY, r)) / 2);
        nearSheet = sheet(GL_RG16F, GL_RG, NEAR_RADII, pixelsWide, pixelsHigh, sword::share);
    }

    /** Null for a sword without a blade to speak of. Call it with the GL state saved. */
    @Nullable
    static ShadeForm of(Sword sword) {
        return switch (sword) {
            case BladeShape shape when shape.rows() <= 0 -> null;
            case BladeShape shape when shape.cells().stream().allMatch(ShadeForm::isInPicture) && !hasOpenings(shape) -> ofPicture(shape);
            case BladeShape shape -> ofSolid(SolidSword.of(shape, false));
            case SolidSword solid -> ofSolid(solid);
        };
    }

    // -- A flat picture ------------------------------------------------------------------------------------------------------------

    private static boolean isInPicture(BladeCell cell) {
        for (Vector3f corner : cell.corners()) {
            if (corner.z * TEXELS < NEAR_SIDE || corner.z * TEXELS > FAR_SIDE) {
                return false;
            }
        }
        return true;
    }

    /** The front of a flat picture, texel by texel. */
    private static boolean isFront(BladeCell cell) {
        return cell.normal().z > STRAIGHT;
    }

    /**
     * Whether a texel of a flat picture is empty between steel toward the edge and steel toward the back. Such a blade gets a closed
     * outline like a solid one; the steps of any other are the ones the glass was painted for.
     */
    private static boolean hasOpenings(BladeShape shape) {
        List<BladeCell> front = shape.cells().stream()
                .filter(cell -> cell.steel() && cell.along() > BladeShapes.CLEAR_OF_THE_GUARD_SHARE && isFront(cell)).toList();
        if (front.isEmpty()) {
            return false;
        }
        Cover steel = new Cover(0, 0, TEXELS, TEXELS);
        for (BladeCell cell : front) {
            Vector2f[] ends = ends(cell);
            steel.addRectangle(ends[0].x, ends[0].y, ends[1].x, ends[1].y);
        }
        Vector2f[] one = ends(front.getFirst());
        float texel = one[1].x - one[0].x;
        // From the middle of a texel to that of the next: one whole texel along the side that has more of the way.
        Vector2f toEdge = lines(shape)[1];
        Vector2f step = new Vector2f(toEdge).mul(texel / Math.max(Math.abs(toEdge.x), Math.abs(toEdge.y)));
        for (float y = texel / 2; y < TEXELS; y += texel) {
            for (float x = texel / 2; x < TEXELS; x += texel) {
                if (!steel.isThere(x, y) && meets(steel, x, y, step.x, step.y) && meets(steel, x, y, -step.x, -step.y)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean meets(Cover steel, float x, float y, float stepX, float stepY) {
        for (float toX = x, toY = y; toX >= 0 && toX <= TEXELS && toY >= 0 && toY <= TEXELS; toX += stepX, toY += stepY) {
            if (steel.isThere(toX, toY)) {
                return true;
            }
        }
        return false;
    }

    /** The lower left corner of a texel and the upper right one, in texels of the picture. */
    private static Vector2f[] ends(BladeCell cell) {
        Vector2f low = new Vector2f(Float.POSITIVE_INFINITY);
        Vector2f top = new Vector2f(Float.NEGATIVE_INFINITY);
        for (Vector3f corner : cell.corners()) {
            Vector2f place = new Vector2f(corner.x, corner.y).mul(TEXELS);
            low.min(place);
            top.max(place);
        }
        return new Vector2f[] {low, top};
    }

    /** Along the blade of a flat picture, and toward its edge. */
    private static Vector2f[] lines(BladeShape shape) {
        Vector2f line = new Vector2f(shape.toPoint().x, shape.toPoint().y).normalize();
        Vector2f diagonal = new Vector2f(Math.signum(line.x), Math.signum(line.y)).mul(Mth.SQRT_OF_TWO / 2);
        Vector2f along = line.dot(diagonal) > NEARLY_DIAGONAL ? diagonal : line;
        Vector2f toEdge = new Vector2f(-along.y, along.x);
        if (toEdge.x * shape.toEdge().x + toEdge.y * shape.toEdge().y < 0) {
            toEdge.negate();
        }
        return new Vector2f[] {along, toEdge};
    }

    private static boolean tellsWidth(BladeCell cell) {
        return cell.steel() && cell.flat() && cell.along() >= WIDTH_FROM_SHARE && cell.along() <= WIDTH_TO_SHARE;
    }

    @Nullable
    private static ShadeForm ofPicture(BladeShape shape) {
        if (shape.cells().stream().noneMatch(ShadeForm::tellsWidth)) {
            return null;
        }
        Vector2f along = lines(shape)[0];
        Vector2f toEdge = lines(shape)[1];
        Vector2f centre = new Vector2f(TEXELS / 2);
        float farthest = Float.NEGATIVE_INFINITY;
        float edge = Float.NEGATIVE_INFINITY;
        float back = Float.POSITIVE_INFINITY;
        Cover cover = new Cover(0, 0, TEXELS, TEXELS);
        for (BladeCell cell : shape.cells()) {
            boolean counts = tellsWidth(cell);
            float left = Float.POSITIVE_INFINITY;
            float low = Float.POSITIVE_INFINITY;
            float right = Float.NEGATIVE_INFINITY;
            float top = Float.NEGATIVE_INFINITY;
            for (Vector3f corner : cell.corners()) {
                Vector2f place = new Vector2f(corner.x, corner.y).mul(TEXELS);
                left = Math.min(left, place.x);
                right = Math.max(right, place.x);
                low = Math.min(low, place.y);
                top = Math.max(top, place.y);
                place.sub(centre);
                farthest = Math.max(farthest, place.dot(along));
                if (counts) {
                    edge = Math.max(edge, place.dot(toEdge));
                    back = Math.min(back, place.dot(toEdge));
                }
            }
            if (isFront(cell)) {
                cover.addRectangle(left, low, right, top);
            }
        }
        Vector2f middle = new Vector2f(toEdge).mul((edge + back) / 2).add(centre);
        Lie lie = new Lie(new Matrix4f().scaling(1 / TEXELS), along, toEdge, middle, farthest - shape.rows() * shape.texelBlocks() * TEXELS,
                farthest, IRON_ROOT, (edge - back) / 2, new Vector3f(), 1, 0);
        Cover.Counted there = cover.count();
        return new ShadeForm(lie, new Vector2f(SHEET_FROM), new Vector2f(SHEET_TEXELS), SHEET_PIXELS, SHEET_PIXELS, there, there,
                new Steel(List.of(), corners(shape.cells()), List.of()));
    }

    /** Two triangles for every texel. */
    private static List<Vector3f[]> corners(List<BladeCell> cells) {
        List<Vector3f[]> corners = new ArrayList<>(2 * cells.size());
        for (BladeCell cell : cells) {
            for (int[] three : new int[][] {{0, 1, 2}, {0, 2, 3}}) {
                Vector3f[] triangle = new Vector3f[3];
                for (int i = 0; i < 3; i++) {
                    triangle[i] = new Vector3f(cell.corners()[three[i]]).mul(TEXELS);
                }
                corners.add(triangle);
            }
        }
        return corners;
    }

    // -- Any other sword -----------------------------------------------------------------------------------------------------------

    @Nullable
    private static ShadeForm ofSolid(SolidSword sword) {
        Sections sections = new Sections(sword.root(), sword.point());
        // The way along, toward the edge and across, in the lengths of the model.
        List<Vector3f[]> blade = new ArrayList<>();
        List<Vector3f[]> hilt = new ArrayList<>();
        for (SolidSword.Face face : sword.faces()) {
            Vector3f[] laid = new Vector3f[3];
            for (int i = 0; i < 3; i++) {
                Vector3f from = new Vector3f(face.corners()[i]).sub(sword.zero());
                laid[i] = new Vector3f(from.dot(sword.toPoint()), from.dot(sword.toEdge()), from.dot(sword.across()));
            }
            if (face.steel()) {
                sections.add(laid);
            }
            (face.steel() ? blade : hilt).add(laid);
        }
        float halfWide = sections.halfWide();
        if (!(sword.point() > sword.root()) || !(halfWide > 0)
                || sword.drawsItself() && sword.point() < LONGER_THAN_WIDE * 2 * halfWide) {
            return null;
        }
        float scale = IRON_HALF_WIDE / halfWide;
        if ((sword.point() - sword.root()) * scale > LONGEST_TEXELS) {
            return null;
        }
        float middle = sections.middleAcross();
        for (List<Vector3f[]> part : List.of(blade, hilt)) {
            for (Vector3f[] triangle : part) {
                for (Vector3f corner : triangle) {
                    corner.sub(0, 0, middle).mul(scale).add(0, 0, MIDDLE_DEEP);
                }
            }
        }
        float root = sword.root() * scale;
        float point = sword.point() * scale;
        Vector3f bow = sections.bow(scale);
        Vector3f origin = new Vector3f(sword.across()).mul(middle - MIDDLE_DEEP / scale).add(sword.zero());
        Matrix4f toModel = new Matrix4f(new Vector4f(new Vector3f(sword.toPoint()).div(scale), 0),
                new Vector4f(new Vector3f(sword.toEdge()).div(scale), 0), new Vector4f(new Vector3f(sword.across()).div(scale), 0),
                new Vector4f(origin, 1));
        Lie lie = new Lie(toModel, new Vector2f(1, 0), new Vector2f(0, 1), new Vector2f(), root, point, GLASS_BEGINS, IRON_HALF_WIDE, bow,
                Mth.clamp((point - root) / (IRON_POINT - IRON_ROOT), 1, MOST_OUT_BY), BEHIND_A_PLANE_TEXELS);

        float beside = IRON_HALF_WIDE + BESIDE_BLADE_TEXELS;
        Cover ofBlade = new Cover(root - HILT_TEXELS, -beside, point - root + HILT_TEXELS, 2 * beside);
        Cover ofSword = new Cover(root - HILT_TEXELS, -beside, point - root + HILT_TEXELS, 2 * beside);
        for (Vector3f[] triangle : blade) {
            ofBlade.addTriangle(triangle, bow, root);
            ofSword.addTriangle(triangle, bow, Float.NEGATIVE_INFINITY);
        }
        for (Vector3f[] triangle : hilt) {
            ofSword.addTriangle(triangle, bow, Float.NEGATIVE_INFINITY);
        }
        ofBlade.close(true);
        // What hides the glass has to end where the sword does, tooth by tooth.
        ofSword.close(false);
        Vector2f sheetFrom = new Vector2f(root - HILT_TEXELS, -beside - RIM_TEXELS);
        Vector2f sheetTexels = new Vector2f(point - root + HILT_TEXELS + RIM_TEXELS, 2 * (beside + RIM_TEXELS));
        return new ShadeForm(lie, sheetFrom, sheetTexels, Math.min(MOST_PIXELS, Mth.ceil(sheetTexels.x * PIXELS_PER_TEXEL)),
                Mth.ceil(sheetTexels.y * PIXELS_PER_TEXEL), ofBlade.count(), ofSword.count(), sword.drawsItself() ? null : steel(blade, bow));
    }

    /** By the side they are seen from: through a thin blade the far one would be drawn on as well. */
    private static Steel steel(List<Vector3f[]> blade, Vector3f bow) {
        List<Vector3f[]> above = new ArrayList<>();
        List<Vector3f[]> both = new ArrayList<>();
        List<Vector3f[]> below = new ArrayList<>();
        for (Vector3f[] triangle : blade) {
            float deep = (triangle[0].z + triangle[1].z + triangle[2].z) / 3 - MIDDLE_DEEP;
            float side = Math.abs(deep) > IN_THE_MIDDLE_TEXELS ? deep
                    : new Vector3f(triangle[1]).sub(triangle[0]).cross(new Vector3f(triangle[2]).sub(triangle[0])).normalize().z;
            boolean isAside = Math.abs(deep) > IN_THE_MIDDLE_TEXELS || Math.abs(side) > FLAT_SIDE;
            (!isAside ? both : side > 0 ? above : below).add(triangle);
        }
        return new Steel(above, both, below, bow);
    }

    /** What one meets when a blade is cut across at equal distances, in the lengths of its model. */
    private static final class Sections {
        private final float root;
        private final float length;
        private final float[] low = new float[SECTIONS];
        private final float[] top = new float[SECTIONS];
        private float nearest = Float.POSITIVE_INFINITY;
        private float farthest = Float.NEGATIVE_INFINITY;

        Sections(float root, float point) {
            this.root = root;
            length = point - root;
            Arrays.fill(low, Float.POSITIVE_INFINITY);
            Arrays.fill(top, Float.NEGATIVE_INFINITY);
        }

        void add(Vector3f[] triangle) {
            for (int i = 0; i < SECTIONS; i++) {
                float at = root + share(i) * length;
                for (int k = 0; k < 3; k++) {
                    Vector3f from = triangle[k];
                    Vector3f to = triangle[(k + 1) % 3];
                    if (from.x != to.x && Math.min(from.x, to.x) <= at && at <= Math.max(from.x, to.x)) {
                        float way = (at - from.x) / (to.x - from.x);
                        low[i] = Math.min(low[i], Mth.lerp(way, from.y, to.y));
                        top[i] = Math.max(top[i], Mth.lerp(way, from.y, to.y));
                        if (tellsWidth(i)) {
                            nearest = Math.min(nearest, Mth.lerp(way, from.z, to.z));
                            farthest = Math.max(farthest, Mth.lerp(way, from.z, to.z));
                        }
                    }
                }
            }
        }

        private static float share(int section) {
            return (section + 0.5F) / SECTIONS;
        }

        private static boolean tellsWidth(int section) {
            return share(section) >= WIDTH_FROM_SHARE && share(section) <= WIDTH_TO_SHARE;
        }

        /** Of most of them, for teeth and holes say nothing about it. 0 when there is no steel where it is looked for. */
        float halfWide() {
            List<Float> wide = new ArrayList<>();
            for (int i = 0; i < SECTIONS; i++) {
                if (tellsWidth(i)) {
                    wide.add(Math.max(0, top[i] - low[i]));
                }
            }
            wide.sort(null);
            return wide.get(wide.size() / 2) / 2;
        }

        float middleAcross() {
            return (nearest + farthest) / 2;
        }

        /** The parabola that is nearest to the middle of the blade; the broader a section, the more it counts. */
        Vector3f bow(float scale) {
            Matrix3d sums = new Matrix3d().zero();
            Vector3d sides = new Vector3d();
            for (int i = 0; i < SECTIONS; i++) {
                double wide = top[i] - low[i];
                if (wide > 0) {
                    double way = share(i);
                    Vector3d powers = new Vector3d(way * way, way, 1);
                    sums.add(new Matrix3d(new Vector3d(powers).mul(wide * way * way), new Vector3d(powers).mul(wide * way),
                            new Vector3d(powers).mul(wide)));
                    sides.add(powers.mul(wide * (top[i] + low[i]) / 2));
                }
            }
            if (Math.abs(sums.determinant()) < 1e-12) {
                return new Vector3f();
            }
            sums.invert().transform(sides);
            if (Math.abs(sides.x) / 4 * scale < LEAST_BENT_TEXELS) {
                sides.set(0, sides.x + sides.y, sides.z);
            }
            // From shares of the blade to texels along it.
            double from = root * scale;
            double all = length * scale;
            return new Vector3f((float) (sides.x * scale / (all * all)), (float) (scale * (sides.y / all - 2 * sides.x * from / (all * all))),
                    (float) (scale * (sides.z - sides.y * from / all + sides.x * from * from / (all * all))));
        }
    }

    // -- What the shader gets of it -----------------------------------------------------------------------------------------------

    @FunctionalInterface
    private interface Share {
        double at(float x, float y, float radius);
    }

    private int sheet(int internal, int format, float[] radii, int wide, int high, Share share) {
        float[] pixels = new float[wide * high * radii.length];
        for (int i = 0; i < pixels.length; i++) {
            int pixel = i / radii.length;
            float x = sheetFrom.x + (pixel % wide + 0.5F) / wide * sheetTexels.x;
            float y = sheetFrom.y + (pixel / wide + 0.5F) / high * sheetTexels.y;
            pixels[i] = (float) share.at(x, y, radii[i % radii.length]);
        }
        int sheet = PostFxGl.texture2d(internal, format, GL_FLOAT, wide, high, true, 1);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, wide, high, format, GL_FLOAT, pixels);
        return sheet;
    }

    /** The faces the shadow of the second blade falls on, each corner with its place on the blade laid out straight. */
    private static final class Steel {
        private static final int FLOATS_PER_CORNER = 5;

        private final int corners = glGenVertexArrays();
        private final int buffer = glGenBuffers();
        private final int above;
        private final int both;
        private final int below;

        Steel(List<Vector3f[]> above, List<Vector3f[]> both, List<Vector3f[]> below) {
            this(above, both, below, new Vector3f());
        }

        Steel(List<Vector3f[]> above, List<Vector3f[]> both, List<Vector3f[]> below, Vector3f bow) {
            this.above = 3 * above.size();
            this.both = 3 * both.size();
            this.below = 3 * below.size();
            float[] data = new float[FLOATS_PER_CORNER * (this.above + this.both + this.below)];
            int next = 0;
            for (List<Vector3f[]> part : List.of(above, both, below)) {
                for (Vector3f[] triangle : part) {
                    for (Vector3f corner : triangle) {
                        data[next++] = corner.x;
                        data[next++] = corner.y;
                        data[next++] = corner.z;
                        data[next++] = corner.x;
                        data[next++] = corner.y - bowAt(bow, corner.x);
                    }
                }
            }
            glBindVertexArray(corners);
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, data, GL_STATIC_DRAW);
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(0, 3, GL_FLOAT, false, FLOATS_PER_CORNER * Float.BYTES, 0);
            glEnableVertexAttribArray(1);
            glVertexAttribPointer(1, 2, GL_FLOAT, false, FLOATS_PER_CORNER * Float.BYTES, 3 * Float.BYTES);
        }

        void draw(boolean fromAbove) {
            glBindVertexArray(corners);
            glDrawArrays(GL_TRIANGLES, fromAbove ? 0 : above, both + (fromAbove ? above : below));
        }

        void delete() {
            glDeleteVertexArrays(corners);
            glDeleteBuffers(buffer);
        }
    }

    /**
     * How far the middle of a bent blade lies to the side of the line its way along is counted on.
     *
     * @param bow what goes with the square of the way, with the way itself, and the rest; all 0 for a flat picture
     */
    static float bowAt(Vector3f bow, float along) {
        return (bow.x * along + bow.y) * along + bow.z;
    }

    Matrix4f toModel() {
        return lie.toModel;
    }

    /** How far the second blade stands out behind this sword where it stands out so far behind the iron one. */
    float outTexels(float onIronTexels) {
        return onIronTexels * lie.outBy;
    }

    float glassBehindTexels() {
        return lie.glassBehindTexels;
    }

    /** Of the strip a slice of glass is drawn in. */
    int pieces() {
        return lie.bow.x == 0 ? 1 : BENT_PIECES;
    }

    /** Out of the blade to the side on which the glass stands. */
    private Vector2f outward(boolean toEdgeSide) {
        return toEdgeSide ? new Vector2f(lie.toEdge) : new Vector2f(lie.toEdge).negate();
    }

    /** To the side of the glass, from the middle: farther where that stands out farther. */
    private float outerBound() {
        return lie.halfWide + BEYOND_BACK + (lie.outBy - 1) * ShadePainter.MOST_OUT_TEXELS;
    }

    /**
     * @param toEdgeSide whether it stands over the edge and not over the back
     * @param shiftTexels how far it has come out
     * @param until as {@link LooseSteel#wholeUntil}
     */
    void tell(PostFxProgram program, boolean toEdgeSide, float shiftTexels, float until) {
        Vector2f across = outward(toEdgeSide);
        float side = toEdgeSide ? 1 : -1;
        float asIron = (IRON_POINT - lie.rootOnIron) / (lie.point - lie.root);
        program.set("Along", lie.along.x, lie.along.y).set("Across", across.x, across.y).set("Middle", lie.middle.x, lie.middle.y)
                .set("AsIron", lie.rootOnIron - lie.root * asIron, asIron)
                .set("Wider", lie.halfWide - IRON_HALF_WIDE)
                // The whole one has no end of its own: what comes loose goes on beyond the point.
                .set("Until", until >= 1 ? 2 * IRON_POINT : Mth.lerp(until, lie.rootOnIron, IRON_POINT))
                .set("Shift", across.x * shiftTexels, across.y * shiftTexels)
                .set("Bounds", lie.root - BELOW_ROOT, lie.point + BEYOND_POINT, -lie.halfWide - BEFORE_EDGE, outerBound())
                .set("Bow", side * lie.bow.x, side * lie.bow.y, side * lie.bow.z)
                .set("Pieces", pieces())
                .set("Sheet", sheetFrom.x, sheetFrom.y, sheetTexels.x, sheetTexels.y)
                .sampler("Keen", 0, GL_TEXTURE_2D, keenSheet)
                .sampler("Near", 1, GL_TEXTURE_2D, nearSheet);
    }

    /** The corners of the rectangle all slices lie in, in texels, and for a bent blade those halfway along as well. */
    List<Vector3f> corners(boolean toEdgeSide) {
        Vector2f across = outward(toEdgeSide);
        float from = lie.root - BELOW_ROOT;
        float to = lie.point + BEYOND_POINT;
        List<Vector3f> corners = new ArrayList<>();
        for (float way : pieces() == 1 ? new float[] {from, to} : new float[] {from, (from + to) / 2, to}) {
            float bent = bowAt(lie.bow, way) * (toEdgeSide ? 1 : -1);
            for (float aside : new float[] {bent - lie.halfWide - BEFORE_EDGE, bent + outerBound()}) {
                corners.add(new Vector3f(lie.middle.x + lie.along.x * way + across.x * aside,
                        lie.middle.y + lie.along.y * way + across.y * aside, MIDDLE_DEEP));
            }
        }
        return corners;
    }

    /** Not for a sword that may be seen through: the shadow would hang in the air. */
    boolean hasSteel() {
        return steel != null;
    }

    /** @param fromAbove whether it is seen from the side the depth grows to */
    void drawSteel(boolean fromAbove) {
        if (steel != null) {
            steel.draw(fromAbove);
        }
    }

    void delete() {
        PostFxGl.deleteTexture(keenSheet);
        PostFxGl.deleteTexture(nearSheet);
        if (steel != null) {
            steel.delete();
        }
    }
}
