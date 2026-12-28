package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealPlace;

/**
 * The edge of a place as a line of cells on the ground, two of them wide and here and there a third. Far off its cells are
 * two, four or eight times as large, so that none is smaller than a pixel of the screen; and where the ground is seen flat
 * they are longer across the line, so that it does not break up into dashes.
 */
@OnlyIn(Dist.CLIENT)
final class PixelBorders {
    private static final float CELL = 1.0F / 32.0F;
    /** A cell is at least so many pixels of the screen. */
    private static final float PIXELS = 1.8F;
    /** And as it is seen, foreshortened, so many across the line; but no longer than this, in blocks. */
    private static final float PIXELS_ACROSS = 1.2F;
    private static final float LONGEST_ACROSS = 2.0F;
    /** A stretch is laid in pieces, each at most this share of its distance long and at least so many blocks. */
    private static final float PIECE_OF_DISTANCE = 0.35F;
    private static final float SHORTEST_PIECE = 2.0F;
    /** The rows to one side of the line. */
    private static final int ROWS_INSIDE = 1;
    /** From this size of cell on the third row, which has gaps, is left out. */
    private static final int WITHOUT_GAPS_FROM = 2;

    private PixelBorders() {}

    static void render(PixelFrame frame, PixelStill still) {
        // painted before it is needed: the line is there from the press on
        if (!RealPlace.INSTANCE.active() || !still.ready(frame)) {
            return;
        }
        VertexConsumer out = PixelSheet.buffer(frame.ctx().buffers());
        PixelSheet.Place place = still.place(PixelStill.LINE);
        PixelPicture line = still.picture(PixelStill.LINE);
        RealPlace.INSTANCE.trace((x0, y0, z0, x1, y1, z1, along, across, much) -> stretch(frame, place, line, out,
                new Vector3f(frame.ctx().rx(x0), frame.ctx().ry(y0 + RealPlace.LIFT), frame.ctx().rz(z0)),
                new Vector3f(frame.ctx().rx(x1), frame.ctx().ry(y1 + RealPlace.LIFT), frame.ctx().rz(z1)), along, across, much));
    }

    private static void stretch(PixelFrame frame, PixelSheet.Place place, PixelPicture line, VertexConsumer out, Vector3f from, Vector3f to,
                                float along, Direction.Axis across, float much) {
        Vector3f way = new Vector3f(to).sub(from);
        float length = way.length();
        if (length < 1.0E-4F) {
            return;
        }
        way.div(length);
        Vector3f side = across == Direction.Axis.X ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 0.0F, 1.0F);
        for (float begin = 0.0F; begin < length - 1.0E-4F;) {
            Vector3f start = new Vector3f(from).fma(begin, way);
            float piece = Math.min(Math.max(PIECE_OF_DISTANCE * start.length(), SHORTEST_PIECE), length - begin);
            piece(frame, place, line, out, start, way, side, piece, along + begin, much);
            begin += piece;
        }
    }

    /** How long a cell must be across the line to be seen as {@link #PIXELS_ACROSS} high at this point, camera-relative. */
    private static float across(PixelFrame frame, Vector3f at, Vector3f way, Vector3f side) {
        float distance = at.length();
        Vector3f onScreen = new Vector3f(at).cross(way);
        float seen = onScreen.lengthSquared() < 1.0E-6F ? 1.0F : Math.abs(side.dot(onScreen.normalize()));
        return Math.min(PIXELS_ACROSS * distance * frame.pixelAngle() / Math.max(seen, 1.0E-3F), LONGEST_ACROSS);
    }

    private static void piece(PixelFrame frame, PixelSheet.Place place, PixelPicture line, VertexConsumer out, Vector3f from, Vector3f way,
                              Vector3f side, float length, float along, float much) {
        // the nearest point of it counts, or a long one would be too coarse at its near end
        float nearest = Math.clamp(-from.dot(way), 0.0F, length);
        float distance = new Vector3f(from).fma(nearest, way).length();
        int size = 0;
        float cell = CELL;
        while (size < PixelStill.LINE_SIZES - 1 && cell < PIXELS * distance * frame.pixelAngle()) {
            size++;
            cell *= 2.0F;
        }
        float wide = Math.max(cell, Math.max(across(frame, from, way, side), across(frame, new Vector3f(from).fma(length, way), way, side)));
        // the beam's type draws one side of a face only: that towards the eye
        boolean turned = new Vector3f(way).cross(side).dot(from) > 0.0F;
        int shade = 255 << 24 | Math.round(255.0F * much) * 0x010101;
        int rows = size < WITHOUT_GAPS_FROM ? PixelStill.LINE_ROWS : PixelStill.LINE_ROWS - 1;
        for (int row = 0; row < rows; row++) {
            int v = size * PixelStill.LINE_ROWS + row;
            float at = 0.0F;
            while (at < length - 1.0E-4F) {
                float u = (along + at) / cell % line.width;
                float end = Math.min(length, at + (line.width - u) * cell);
                if (row == PixelStill.LINE_ROWS - 1) {
                    end = Math.min(end, at + ((float) Math.floor(u) + 1.0F - u) * cell);
                    if (line.colours[v * line.width + (int) u] == PixelPicture.EMPTY) {
                        at = Math.max(end, at + 0.01F * cell);
                        continue;
                    }
                }
                quad(frame, out, from, way, side, at, end, (row - ROWS_INSIDE) * wide, wide, turned, place.u() + u,
                        place.u() + u + (end - at) / cell, place.v() + v, shade);
                at = Math.max(end, at + 0.01F * cell);
            }
        }
    }

    private static void quad(PixelFrame frame, VertexConsumer out, Vector3f from, Vector3f way, Vector3f side, float a, float b, float inner,
                             float cell, boolean turned, float u0, float u1, int v, int shade) {
        float s0 = turned ? inner + cell : inner;
        float s1 = turned ? inner : inner + cell;
        float v0 = turned ? v + 1 : v;
        float v1 = turned ? v : v + 1;
        corner(frame, out, from, way, a, side, s0, u0, v0, shade);
        corner(frame, out, from, way, b, side, s0, u1, v0, shade);
        corner(frame, out, from, way, b, side, s1, u1, v1, shade);
        corner(frame, out, from, way, a, side, s1, u0, v1, shade);
    }

    private static void corner(PixelFrame frame, VertexConsumer out, Vector3f from, Vector3f way, float along, Vector3f side, float across, float u,
                               float v, int shade) {
        PixelSheet.corner(out, frame.ctx().pose(), from.x + way.x * along + side.x * across, from.y + way.y * along + side.y * across,
                from.z + way.z * along + side.z * across, u, v, shade);
    }
}
