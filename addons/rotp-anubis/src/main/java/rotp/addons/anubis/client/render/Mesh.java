package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import com.mojang.blaze3d.vertex.VertexConsumer;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * The faces of a model as it is posed now, kept so that they can be drawn several times and in slices. A slice goes by where a face is
 * on the model at rest, so it stays where it is on the figure while that moves.
 */
final class Mesh implements VertexConsumer {
    private static final int CORNERS = 4;
    /** x, y, z, u, v, normal x, y, z. */
    private static final int NUMBERS = 8;

    private record Point(float[] numbers, float height) {
        static Point between(Point a, Point b, float height) {
            float share = (height - a.height) / (b.height - a.height);
            float[] mixed = new float[NUMBERS];
            for (int i = 0; i < NUMBERS; i++) {
                mixed[i] = a.numbers[i] + (b.numbers[i] - a.numbers[i]) * share;
            }
            return new Point(mixed, height);
        }
    }

    private final FloatArrayList numbers = new FloatArrayList();

    // -- What the model gives ------------------------------------------------------------------------------------------------------

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        return keep(x, y, z);
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        numbers.add(u);
        numbers.add(v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        return keep(x, y, z);
    }

    // Colour and light are given when it is drawn.

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    private Mesh keep(float x, float y, float z) {
        numbers.add(x);
        numbers.add(y);
        numbers.add(z);
        return this;
    }

    // -- What is drawn -------------------------------------------------------------------------------------------------------------

    /** The y of every corner, in the order in which the model gave them. */
    float[] ys() {
        float[] ys = new float[numbers.size() / NUMBERS];
        for (int i = 0; i < ys.length; i++) {
            ys[i] = numbers.getFloat(i * NUMBERS + 1);
        }
        return ys;
    }

    /**
     * @param heights of the corners on the figure at rest, in the same order
     * @param argb for how much of the figure is to be seen at a height, 0 to 1; what gets 0 is left out
     */
    void draw(float[] heights, Edge edge, ToIntFunction<Float> argb, VertexConsumer to, int light) {
        for (int first = 0; first + CORNERS <= heights.length; first += CORNERS) {
            List<Point> face = new ArrayList<>(CORNERS);
            for (int i = first; i < first + CORNERS; i++) {
                float[] corner = new float[NUMBERS];
                numbers.getElements(i * NUMBERS, corner, 0, NUMBERS);
                face.add(new Point(corner, heights[i]));
            }
            float below = Float.NEGATIVE_INFINITY;
            for (float step : edge.steps()) {
                draw(slice(face, below, step), edge, argb, to, light);
                below = step;
            }
            draw(slice(face, below, Float.POSITIVE_INFINITY), edge, argb, to, light);
        }
    }

    private static List<Point> slice(List<Point> face, float from, float to) {
        return cut(cut(face, from, 1), to, -1);
    }

    /** What of a face lies above a height, or with -1 below it. */
    private static List<Point> cut(List<Point> face, float height, int above) {
        if (Float.isInfinite(height)) {
            return face;
        }
        List<Point> left = new ArrayList<>(face.size() + 1);
        for (int i = 0; i < face.size(); i++) {
            Point point = face.get(i);
            Point next = face.get((i + 1) % face.size());
            boolean stays = (point.height - height) * above >= 0;
            if (stays) {
                left.add(point);
            }
            if (stays != (next.height - height) * above >= 0) {
                left.add(Point.between(point, next, height));
            }
        }
        return left;
    }

    private static void draw(List<Point> slice, Edge edge, ToIntFunction<Float> argb, VertexConsumer to, int light) {
        int size = slice.size();
        if (size < 3) {
            return;
        }
        float middle = 0;
        for (Point point : slice) {
            middle += point.height / size;
        }
        int colour = argb.applyAsInt(edge.at(middle));
        if (colour == 0) {
            return;
        }
        for (int i = 1; i + 1 < size; i += 2) {
            put(slice.get(0), colour, to, light);
            put(slice.get(i), colour, to, light);
            put(slice.get(i + 1), colour, to, light);
            put(slice.get(Math.min(i + 2, size - 1)), colour, to, light);
        }
    }

    private static void put(Point point, int argb, VertexConsumer to, int light) {
        float[] n = point.numbers;
        to.addVertex(n[0], n[1], n[2]).setColor(argb).setUv(n[3], n[4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(n[5], n[6], n[7]);
    }
}
