package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.util.Mth;

/**
 * The line round a sword, like the one the game draws round a block somebody looks at: along the outermost texels of both its flat
 * sides. Render thread only.
 */
final class Contour {
    private static final float ALPHA = 0.4F;
    /** A gap smaller than that is no end of the sword. */
    private static final float LOOKS_OUT_TEXELS = 0.5F;
    private static final float LOOKS_IN_TEXELS = 0.25F;
    private static final int MOST_KEPT = 64;

    /** By identity, for a shape is one object as long as it is kept. Two ends for each piece of the line. */
    private static final Map<BladeShape, List<Vector3f>> LINES = new IdentityHashMap<>();

    /** A texel of one side, as one sees it from there. */
    private record Flat(BladeCell cell, float[] along, float[] aside) {
        static Flat of(BladeCell cell, BladeShape shape) {
            float[] along = new float[4];
            float[] aside = new float[4];
            for (int i = 0; i < 4; i++) {
                Vector3f from = new Vector3f(cell.corners()[i]).sub(shape.grip());
                along[i] = from.dot(shape.toPoint());
                aside[i] = from.dot(shape.toEdge());
            }
            return new Flat(cell, along, aside);
        }

        boolean covers(float a, float b) {
            boolean left = false;
            boolean right = false;
            for (int i = 0; i < 4; i++) {
                int next = (i + 1) % 4;
                float turn = (along[next] - along[i]) * (b - aside[i]) - (aside[next] - aside[i]) * (a - along[i]);
                left |= turn > 0;
                right |= turn < 0;
            }
            return !(left && right);
        }
    }

    private Contour() {}

    static void forgetAll() {
        LINES.clear();
    }

    /** @param pose in the space of the model */
    static void draw(BladeShape shape, PoseStack.Pose pose, VertexConsumer lines) {
        List<Vector3f> ends = LINES.get(shape);
        if (ends == null) {
            if (LINES.size() >= MOST_KEPT) {
                LINES.clear();
            }
            ends = new ArrayList<>();
            addSide(shape, 1, ends);
            addSide(shape, -1, ends);
            LINES.put(shape, ends);
        }
        for (int i = 0; i < ends.size(); i += 2) {
            Vector3f way = new Vector3f(ends.get(i + 1)).sub(ends.get(i)).normalize();
            for (Vector3f end : ends.subList(i, i + 2)) {
                lines.addVertex(pose, end.x, end.y, end.z).setColor(0, 0, 0, ALPHA).setNormal(pose, way.x, way.y, way.z);
            }
        }
    }

    private static void addSide(BladeShape shape, int side, List<Vector3f> ends) {
        List<Flat> flats = shape.cells().stream().filter(cell -> cell.flat() && cell.normal().dot(shape.across()) * side > 0)
                .map(cell -> Flat.of(cell, shape)).toList();
        float texel = shape.texelBlocks();
        // By how many texels they are from the hand, or every one would have to be compared with every other.
        Int2ObjectMap<List<Flat>> slices = new Int2ObjectOpenHashMap<>();
        for (Flat flat : flats) {
            float nearest = Float.POSITIVE_INFINITY;
            float farthest = Float.NEGATIVE_INFINITY;
            for (float along : flat.along) {
                nearest = Math.min(nearest, along);
                farthest = Math.max(farthest, along);
            }
            for (int slice = Mth.floor(nearest / texel); slice <= Mth.floor(farthest / texel); slice++) {
                slices.computeIfAbsent(slice, any -> new ArrayList<>()).add(flat);
            }
        }
        for (Flat flat : flats) {
            for (int i = 0; i < 4; i++) {
                int next = (i + 1) % 4;
                float along = (flat.along[i] + flat.along[next]) / 2;
                float aside = (flat.aside[i] + flat.aside[next]) / 2;
                float outAlong = along - (flat.along[0] + flat.along[2]) / 2;
                float outAside = aside - (flat.aside[0] + flat.aside[2]) / 2;
                float texels = texel / Math.max(Mth.sqrt(outAlong * outAlong + outAside * outAside), 1e-6F);
                float out = LOOKS_OUT_TEXELS * texels;
                float in = Math.min(LOOKS_IN_TEXELS * texels, 0.5F);
                // Where two pieces of the sword overlap at its rim, only the first of them has the line.
                if (covering(slices, texel, along + out * outAlong, aside + out * outAside) == null
                        && covering(slices, texel, along - in * outAlong, aside - in * outAside) == flat) {
                    ends.add(flat.cell.corners()[i]);
                    ends.add(flat.cell.corners()[next]);
                }
            }
        }
    }

    /** The first texel that lies there, or null where there is nothing of the sword. */
    @Nullable
    private static Flat covering(Int2ObjectMap<List<Flat>> slices, float texel, float along, float aside) {
        for (Flat flat : slices.getOrDefault(Mth.floor(along / texel), List.of())) {
            if (flat.covers(along, aside)) {
                return flat;
            }
        }
        return null;
    }
}
