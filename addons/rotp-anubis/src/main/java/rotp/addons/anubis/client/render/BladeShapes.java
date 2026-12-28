package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import org.joml.Matrix3d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.floats.Float2ObjectFunction;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Reads a {@link BladeShape} off the model of whatever sword it is, ours or that of another mod, a flat picture or a solid
 * shape. Nobody has to describe a sword for it. Render thread only.
 */
final class BladeShapes {
    private static final float UNIT_BLOCKS = 1 / 16F;
    /** In the frame a hand holds things in (x to the right, y forward, z up along the arm): the middle of the fist. */
    private static final Vector3f FIST = new Vector3f(0, -2 * UNIT_BLOCKS, 1.5F * UNIT_BLOCKS);
    /** A finer picture is taken in coarser pieces. */
    private static final float SMALLEST_CELL_BLOCKS = 0.2F * UNIT_BLOCKS;
    private static final int MOST_CELLS = 4000;
    /** The texels of a finer blade are counted together, so that a light on its edge is no thinner than on others, nor on half of it. */
    private static final int MOST_ROWS = 50;
    private static final float LEAST_ROW_BLOCKS = 0.45F * UNIT_BLOCKS;
    private static final float SHORTEST_SWORD_BLOCKS = 5 * UNIT_BLOCKS;
    /** Whatever is nearer to the hand than this share of the length can be the guard. */
    private static final float GUARD_WITHIN_SHARE = 0.45F;
    private static final float GUARD_WIDER_THAN_BLADE = 1.3F;
    /** What is nearer to the guard than this may be one of its ends and says nothing about how wide the blade is. */
    static final float CLEAR_OF_THE_GUARD_SHARE = 0.1F;
    private static final float MUCH_BRIGHTER = 1.5F;
    private static final int MOST_KEPT = 256;
    private static final Direction[] SIDES = Arrays.copyOf(Direction.values(), Direction.values().length + 1);

    /** By identity: a model is one object until the resources are loaded anew. */
    private static final Map<BakedModel, Optional<BladeShape>> READ = new IdentityHashMap<>();

    private BladeShapes() {}

    static void forgetAll() {
        READ.clear();
    }

    /**
     * Null for whatever draws itself and for a thing without anything like a blade.
     *
     * @param model the item's model
     * @param shown the one it shows in the hand now, which may be another
     */
    @Nullable
    static BladeShape of(BakedModel model, BakedModel shown, ItemStack stack) {
        if (shown.isCustomRenderer()) {
            return null;
        }
        Optional<BladeShape> known = READ.get(shown);
        if (known == null) {
            if (READ.size() >= MOST_KEPT) {
                READ.clear();
            }
            known = Optional.ofNullable(read(model, shown, stack));
            READ.put(shown, known);
        }
        return known.orElse(null);
    }

    @Nullable
    private static BladeShape read(BakedModel model, BakedModel shown, ItemStack stack) {
        return read(model, OurModels.isPoint(stack), smallest -> cut(shown, stack, smallest));
    }

    /**
     * The same for a sword that draws itself, from the faces it has drawn. Not kept here.
     *
     * @param faces in the space of the model
     */
    @Nullable
    static BladeShape ofDrawn(BakedModel model, List<Face> faces) {
        return read(model, false, smallest -> {
            List<Cut> cuts = new ArrayList<>();
            faces.forEach(face -> cut(face, smallest, cuts));
            return cuts;
        });
    }

    @Nullable
    private static BladeShape read(BakedModel model, boolean withoutHilt, Float2ObjectFunction<List<Cut>> inPiecesOf) {
        PoseStack hold = new PoseStack();
        ClientHooks.handleCameraTransforms(hold, model, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false);
        hold.translate(-0.5F, -0.5F, -0.5F);
        float smallest = SMALLEST_CELL_BLOCKS;
        List<Cut> cuts = inPiecesOf.get(smallest);
        while (cuts.size() > MOST_CELLS && smallest < UNIT_BLOCKS) {
            smallest *= 2;
            cuts = inPiecesOf.get(smallest);
        }
        return cuts.isEmpty() || cuts.size() > MOST_CELLS ? null : new Measuring(cuts, hold.last().pose(), withoutHilt).shape();
    }

    // -- Cutting the faces into texels ------------------------------------------------------------------------------------------

    /**
     * A face with four corners.
     *
     * @param us one for each corner, in its skin
     * @param tintIndex -1 for none
     */
    record Face(Vector3f[] corners, float[] us, float[] vs, Skin skin, int tintIndex) {}

    /** A texel before anybody knows what it is part of. */
    private static final class Cut {
        final Vector3f[] corners = new Vector3f[4];
        final float[] us = new float[4];
        final float[] vs = new float[4];
        final Vector3f normal = new Vector3f();
        final Vector3f middle = new Vector3f();
        float area;
        int rgb;
        int tintIndex;

        /** From the fist along the blade, toward the edge and across, all in blocks. */
        float along;
        float edgeSide;
        float backSide;
        float thick;
        boolean flat;
        boolean steel;
    }

    private static List<Cut> cut(BakedModel model, ItemStack stack, float smallestBlocks) {
        List<Cut> cuts = new ArrayList<>();
        RandomSource random = RandomSource.create();
        for (BakedModel pass : model.getRenderPasses(stack, true)) {
            // The last one is null, for the faces that belong to no side.
            for (Direction side : SIDES) {
                random.setSeed(42);
                for (BakedQuad quad : pass.getQuads(null, side, random, ModelData.EMPTY, null)) {
                    cut(face(quad), smallestBlocks, cuts);
                }
            }
        }
        return cuts;
    }

    private static Face face(BakedQuad quad) {
        int[] data = quad.getVertices();
        int stride = data.length / 4;
        Vector3f[] at = new Vector3f[4];
        float[] u = new float[4];
        float[] v = new float[4];
        for (int i = 0; i < 4; i++) {
            int from = i * stride;
            at[i] = new Vector3f(Float.intBitsToFloat(data[from]), Float.intBitsToFloat(data[from + 1]), Float.intBitsToFloat(data[from + 2]));
            u[i] = Float.intBitsToFloat(data[from + 4]);
            v[i] = Float.intBitsToFloat(data[from + 5]);
        }
        return new Face(at, u, v, Skin.of(quad.getSprite()), quad.getTintIndex());
    }

    private static void cut(Face face, float smallestBlocks, List<Cut> into) {
        Vector3f[] at = face.corners;
        float[] u = face.us;
        float[] v = face.vs;
        Vector3f normal = new Vector3f(at[1]).sub(at[0]).cross(new Vector3f(at[3]).sub(at[0]));
        if (normal.lengthSquared() < 1e-12F) {
            return;
        }
        normal.normalize();
        int first = pieces(face, 0, 1, smallestBlocks);
        int second = pieces(face, 0, 3, smallestBlocks);
        for (int i = 0; i < first; i++) {
            for (int j = 0; j < second; j++) {
                float a0 = (float) i / first;
                float a1 = (float) (i + 1) / first;
                float b0 = (float) j / second;
                float b1 = (float) (j + 1) / second;
                int argb = colour(face.skin, between(u, a0, a1, b0, b1), between(v, a0, a1, b0, b1));
                if (argb == 0) {
                    continue;
                }
                Cut cut = new Cut();
                float[] as = {a0, a1, a1, a0};
                float[] bs = {b0, b0, b1, b1};
                for (int k = 0; k < 4; k++) {
                    cut.corners[k] = new Vector3f(at[1]).sub(at[0]).mul(as[k]).add(new Vector3f(at[3]).sub(at[0]).mul(bs[k])).add(at[0]);
                    cut.us[k] = on(u, as[k], bs[k]);
                    cut.vs[k] = on(v, as[k], bs[k]);
                    cut.middle.add(cut.corners[k]);
                }
                cut.middle.div(4);
                cut.area = new Vector3f(cut.corners[1]).sub(cut.corners[0]).cross(new Vector3f(cut.corners[3]).sub(cut.corners[0])).length();
                cut.normal.set(normal);
                cut.rgb = argb & 0xFFFFFF;
                cut.tintIndex = face.tintIndex;
                into.add(cut);
            }
        }
    }

    /** How many texels lie along one side of a face, or how many pieces of them when they are very small. */
    private static int pieces(Face face, int from, int to, float smallestBlocks) {
        int texels = Math.max(1, Math.round(face.skin.texels(face.us[to] - face.us[from], face.vs[to] - face.vs[from])));
        int together = Math.max(1,
                Mth.ceil(smallestBlocks * texels / Math.max(face.corners[from].distance(face.corners[to]), 1e-4F) - 1e-3F));
        return Math.max(1, Mth.ceil((float) texels / together));
    }

    private static float on(float[] values, float a, float b) {
        return values[0] + (values[1] - values[0]) * a + (values[3] - values[0]) * b;
    }

    private static float[] between(float[] values, float a0, float a1, float b0, float b1) {
        float[] some = new float[5];
        some[0] = on(values, (a0 + a1) / 2, (b0 + b1) / 2);
        some[1] = on(values, Mth.lerp(0.2F, a0, a1), Mth.lerp(0.2F, b0, b1));
        some[2] = on(values, Mth.lerp(0.8F, a0, a1), Mth.lerp(0.2F, b0, b1));
        some[3] = on(values, Mth.lerp(0.8F, a0, a1), Mth.lerp(0.8F, b0, b1));
        some[4] = on(values, Mth.lerp(0.2F, a0, a1), Mth.lerp(0.8F, b0, b1));
        return some;
    }

    /** 0 when the picture is empty at most of these places, else the colour in the middle or the nearest there is. */
    private static int colour(Skin skin, float[] us, float[] vs) {
        int seen = 0;
        int colour = 0;
        for (int i = 0; i < us.length; i++) {
            int abgr = skin.abgr(us[i], vs[i]);
            if (Skin.isSeen(abgr)) {
                seen++;
                if (colour == 0) {
                    colour = 0xFF000000 | (abgr & 0xFF) << 16 | abgr & 0xFF00 | abgr >> 16 & 0xFF;
                }
            }
        }
        return seen * 2 > us.length ? colour : 0;
    }

    // -- What is what ----------------------------------------------------------------------------------------------------------

    /** Finds the blade among the texels: the fist is known from how the model is held, and the point is what lies farthest from it. */
    private static final class Measuring {
        private final List<Cut> cuts;
        private final Matrix4f toHand;
        private final boolean withoutHilt;
        private final Vector3f grip;
        private final Vector3f toPoint = new Vector3f();
        private final Vector3f toEdge = new Vector3f();
        private final Vector3f across = new Vector3f();
        /** Of the parabola: what goes with the square of the way to the point, with the way itself, and the rest. All 0 for a straight one. */
        private final Vector3d bow = new Vector3d();
        private float length;
        private float texel;
        private float root;

        Measuring(List<Cut> cuts, Matrix4f toHand, boolean withoutHilt) {
            this.cuts = cuts;
            this.toHand = toHand;
            this.withoutHilt = withoutHilt;
            grip = new Matrix4f(toHand).invert().transformPosition(new Vector3f(FIST));
        }

        @Nullable
        BladeShape shape() {
            findDirections();
            if (length < SHORTEST_SWORD_BLOCKS) {
                return null;
            }
            findRoot();
            straighten();
            float bladeLength = length - root;
            List<BladeCell> cells = new ArrayList<>(cuts.size());
            for (Cut cut : cuts) {
                float along = cut.steel ? Mth.clamp((cut.along - root) / bladeLength, 0, 1) : 0;
                cells.add(new BladeCell(cut.corners, cut.us, cut.vs, cut.normal, cut.rgb, cut.tintIndex, StoneTones.of(cut.rgb), cut.steel,
                        cut.flat, along, Math.max(0, (cut.along - root) / texel), cut.steel ? rows(edgeAt(cut.along) - cut.edgeSide) : 0,
                        cut.steel ? rows(cut.backSide - backAt(cut.along)) : 0));
            }
            int widest = cells.stream().filter(cell -> cell.steel() && cell.flat() && cell.along() > CLEAR_OF_THE_GUARD_SHARE)
                    .mapToInt(cell -> cell.fromEdge() + cell.fromBack()).max().orElse(0);
            return new BladeShape(List.copyOf(cells), grip, at(length, (edgeAt(length) + backAt(length)) / 2), toPoint, toEdge, across,
                    texel, bladeLength / texel, brightness(cells, 1) > brightness(cells, 0) * MUCH_BRIGHTER ? 1 : 0, (widest + 1) / 2,
                    cuttingLine(), (float) cuts.stream().mapToDouble(cut -> cut.thick).max().orElse(0), toHand.getScale(new Vector3f()).x);
        }

        private static float brightness(List<BladeCell> cells, int fromEdge) {
            return (float) cells.stream().filter(cell -> cell.steel() && cell.flat() && cell.fromEdge() == fromEdge)
                    .mapToInt(cell -> FastColor.ARGB32.green(cell.rgb())).average().orElse(0);
        }

        private int rows(float blocks) {
            return Math.max(0, Math.round(blocks / texel));
        }

        private void findDirections() {
            Vector3f farthest = grip;
            for (Cut cut : cuts) {
                if (cut.middle.distanceSquared(grip) > farthest.distanceSquared(grip)) {
                    farthest = cut.middle;
                }
            }
            length = farthest.distance(grip);
            if (length < SHORTEST_SWORD_BLOCKS) {
                return;
            }
            toPoint.set(farthest).sub(grip).normalize();
            // The blade is wider than thick: of all directions across it, the one in which its outer part spreads most.
            Vector3f one = new Vector3f(toPoint).cross(Math.abs(toPoint.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0)).normalize();
            Vector3f other = new Vector3f(toPoint).cross(one);
            float weight = 0;
            float x = 0;
            float y = 0;
            float xx = 0;
            float xy = 0;
            float yy = 0;
            for (Cut cut : cuts) {
                Vector3f from = new Vector3f(cut.middle).sub(grip);
                if (from.dot(toPoint) > 0.35F * length) {
                    float a = from.dot(one);
                    float b = from.dot(other);
                    weight += cut.area;
                    x += cut.area * a;
                    y += cut.area * b;
                    xx += cut.area * a * a;
                    xy += cut.area * a * b;
                    yy += cut.area * b * b;
                }
            }
            x /= weight;
            y /= weight;
            float turn = 0.5F * (float) Math.atan2(2 * (xy / weight - x * y), xx / weight - x * x - (yy / weight - y * y));
            toEdge.set(one).mul(Mth.cos(turn)).add(new Vector3f(other).mul(Mth.sin(turn)));
            across.set(toPoint).cross(toEdge).normalize();
            // The point must not lie on one of the two flat sides, or the whole blade would stand aslant.
            toPoint.sub(new Vector3f(across).mul(new Vector3f(farthest).sub(grip).dot(across) / length)).normalize();
            toEdge.set(across).cross(toPoint).normalize();
            if (toHand.transformDirection(new Vector3f(toEdge)).z > 0) {
                toEdge.negate();
                across.negate();
            }
            length = 0;
            List<Float> sizes = new ArrayList<>();
            for (Cut cut : cuts) {
                cut.along = new Vector3f(cut.middle).sub(grip).dot(toPoint);
                cut.edgeSide = Float.NEGATIVE_INFINITY;
                cut.backSide = Float.POSITIVE_INFINITY;
                for (Vector3f corner : cut.corners) {
                    Vector3f from = new Vector3f(corner).sub(grip);
                    float side = from.dot(toEdge);
                    cut.edgeSide = Math.max(cut.edgeSide, side);
                    cut.backSide = Math.min(cut.backSide, side);
                    cut.thick = Math.max(cut.thick, Math.abs(from.dot(across)));
                    length = Math.max(length, from.dot(toPoint));
                }
                cut.flat = Math.abs(cut.normal.dot(across)) > 0.7F;
                if (cut.flat) {
                    sizes.add(Mth.sqrt(cut.area));
                }
            }
            sizes.sort(null);
            texel = Math.max(sizes.isEmpty() ? UNIT_BLOCKS : Math.max(sizes.get(sizes.size() / 2), LEAST_ROW_BLOCKS), length / MOST_ROWS);
        }

        /** The widest place near the hand is the guard, and the blade begins where it gets narrow again. */
        private void findRoot() {
            if (withoutHilt) {
                for (Cut cut : cuts) {
                    cut.steel = true;
                    root = Math.min(root, cut.along - texel / 2);
                }
                return;
            }
            int slices = Math.max(1, Mth.ceil(length / texel));
            float[] wide = new float[slices];
            for (int i = 0; i < slices; i++) {
                float edge = Float.NEGATIVE_INFINITY;
                float back = Float.POSITIVE_INFINITY;
                for (Cut cut : cuts) {
                    if (Mth.floor(cut.along / texel) == i) {
                        edge = Math.max(edge, cut.edgeSide);
                        back = Math.min(back, cut.backSide);
                    }
                }
                wide[i] = Math.max(0, edge - back);
            }
            float[] outer = Arrays.copyOfRange(wide, slices / 2, Math.max(slices / 2 + 1, slices * 9 / 10));
            Arrays.sort(outer);
            float blade = outer[outer.length / 2];
            int guard = 0;
            for (int i = 1; i <= GUARD_WITHIN_SHARE * slices && i < slices; i++) {
                if (wide[i] > wide[guard]) {
                    guard = i;
                }
            }
            int begin = guard;
            if (wide[guard] > GUARD_WIDER_THAN_BLADE * blade) {
                while (begin < slices - 1 && wide[begin] > blade + 0.4F * (wide[guard] - blade)) {
                    begin++;
                }
            }
            root = begin * texel;
            for (Cut cut : cuts) {
                cut.steel = cut.along >= root;
            }
            if (begin > guard) {
                takeInWhatStandsInTheGuard(guard * texel);
            }
        }

        /** Of a solid sword the blade shows between the arms of the guard as well; it is thinner than everything round it. */
        private void takeInWhatStandsInTheGuard(float guardAlong) {
            float hiltThick = 0;
            float bladeThick = 0;
            for (Cut cut : cuts) {
                if (cut.steel) {
                    bladeThick = Math.max(bladeThick, cut.thick);
                } else {
                    hiltThick = Math.max(hiltThick, cut.thick);
                }
            }
            if (bladeThick > 0.8F * hiltThick) {
                return;
            }
            // The blade runs a little aslant to the line from the hand to the point.
            float edge = edgeAt(root + texel / 2) + 0.2F * texel;
            float back = backAt(root + texel / 2) - 0.2F * texel;
            float lowest = root;
            for (Cut cut : cuts) {
                if (!cut.steel && cut.along > guardAlong && cut.edgeSide <= edge && cut.backSide >= back && cut.thick <= bladeThick * 1.05F) {
                    cut.steel = true;
                    lowest = Math.min(lowest, cut.along);
                }
            }
            root = Math.min(root, lowest - texel / 2);
        }

        /**
         * From here on the sides of the steel count from the line that runs along the middle of the blade, and at right angles to it:
         * a sword may be bent like a sickle. A parabola is near enough to any such line.
         */
        private void straighten() {
            Matrix3d sums = new Matrix3d().zero();
            Vector3d sides = new Vector3d();
            for (Cut cut : cuts) {
                if (cut.steel && cut.flat) {
                    double x = cut.along / length;
                    Vector3d powers = new Vector3d(x * x, x, 1);
                    double side = new Vector3f(cut.middle).sub(grip).dot(toEdge);
                    sums.add(new Matrix3d(new Vector3d(powers).mul(cut.area * x * x), new Vector3d(powers).mul(cut.area * x),
                            new Vector3d(powers).mul(cut.area)));
                    sides.add(powers.mul(cut.area * side));
                }
            }
            if (Math.abs(sums.determinant()) < 1e-12) {
                return;
            }
            sums.invert().transform(sides, bow);
            for (Cut cut : cuts) {
                cut.edgeSide = Float.NEGATIVE_INFINITY;
                cut.backSide = Float.POSITIVE_INFINITY;
                for (Vector3f corner : cut.corners) {
                    Vector3f from = new Vector3f(corner).sub(grip);
                    float along = from.dot(toPoint);
                    float side = (from.dot(toEdge) - middleAt(along)) / stretchAt(along);
                    cut.edgeSide = Math.max(cut.edgeSide, side);
                    cut.backSide = Math.min(cut.backSide, side);
                }
            }
        }

        /** Where the middle of the blade is, on the way from the fist straight to the point. */
        private float middleAt(float along) {
            double x = along / length;
            return (float) (bow.x * x * x + bow.y * x + bow.z);
        }

        /** How much longer a way at right angles to that straight line is than one across the blade. */
        private float stretchAt(float along) {
            double slope = (2 * bow.x * along / length + bow.y) / length;
            return (float) Math.sqrt(1 + slope * slope);
        }

        /** The outermost of the blade near this place. A picture's edge goes in steps, so the rows beside it count as well. */
        private float edgeAt(float along) {
            float edge = Float.NEGATIVE_INFINITY;
            for (Cut cut : cuts) {
                if (cut.steel && Math.abs(cut.along - along) <= 0.8F * texel) {
                    edge = Math.max(edge, cut.edgeSide);
                }
            }
            return edge == Float.NEGATIVE_INFINITY ? 0 : edge;
        }

        private float backAt(float along) {
            float back = Float.POSITIVE_INFINITY;
            for (Cut cut : cuts) {
                if (cut.steel && Math.abs(cut.along - along) <= 0.8F * texel) {
                    back = Math.min(back, cut.backSide);
                }
            }
            return back == Float.POSITIVE_INFINITY ? 0 : back;
        }

        private Vector3f at(float along, float side) {
            return new Vector3f(toPoint).mul(along).add(new Vector3f(toEdge).mul(middleAt(along) + side * stretchAt(along))).add(grip);
        }

        private List<Vector3f> cuttingLine() {
            List<Vector3f> line = new ArrayList<>();
            for (int i = 0; i < BladeShape.LINE_POINTS; i++) {
                float along = Mth.lerp((float) i / (BladeShape.LINE_POINTS - 1), root, length);
                // A look at the last whole texel: at the very end there is hardly anything left of it.
                line.add(at(along, edgeAt(Mth.clamp(along, root + texel / 2, length - texel / 2))));
            }
            return List.copyOf(line);
        }
    }
}
