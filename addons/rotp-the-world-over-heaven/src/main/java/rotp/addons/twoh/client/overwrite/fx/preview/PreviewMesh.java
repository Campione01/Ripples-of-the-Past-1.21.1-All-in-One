package rotp.addons.twoh.client.overwrite.fx.preview;

import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/**
 * The faces of a preview, ready for the graphics card.
 *
 * @param centre the vertices count from this block's lower north-west corner
 * @param atlas  the texture of all block models, the one that is made smaller with the distance
 * @param parts  what goes and what becomes another block first, then what comes back; within that by texture
 */
record PreviewMesh(BlockPos centre, int atlas, List<Part> parts) {
    /** Three floats of the position, two of the texture, four bytes of colour, and block light, sky light and look. */
    static final int VERTEX_INTS = 7;
    static final int QUAD_INTS = QuadRecorder.CORNERS * VERTEX_INTS;

    /** What a face is to look like; the numbers of {@code area_preview.vsh} and {@code .fsh}. */
    static final int COMES = 0;
    static final int COMES_TURF = 1;
    static final int GOES = 2;
    static final int GOES_TOP = 3;
    static final int BECOMES = 4;
    /** Added to one of the others for a face that is glass, ice or a liquid. */
    static final int CLEAR = 8;

    /** The faces of one section of 16 blocks that share a texture. */
    static final class Part {
        final boolean comes;
        final int texture;
        final AABB box;
        private int[] vertices = new int[QUAD_INTS * 32];
        private int size;

        Part(boolean comes, int texture, AABB box) {
            this.comes = comes;
            this.texture = texture;
            this.box = box;
        }

        void add(int look, QuadRecorder quad, float fromX, float fromY, float fromZ) {
            if (size == vertices.length) vertices = Arrays.copyOf(vertices, size * 2);
            for (int corner = 0; corner < QuadRecorder.CORNERS; corner++) {
                vertices[size++] = Float.floatToRawIntBits(fromX + quad.x[corner]);
                vertices[size++] = Float.floatToRawIntBits(fromY + quad.y[corner]);
                vertices[size++] = Float.floatToRawIntBits(fromZ + quad.z[corner]);
                vertices[size++] = Float.floatToRawIntBits(quad.u[corner]);
                vertices[size++] = Float.floatToRawIntBits(quad.v[corner]);
                vertices[size++] = quad.colour[corner];
                vertices[size++] = quad.light[corner] & 0xFF | (quad.light[corner] >> 16 & 0xFF) << 8 | look << 16;
            }
        }

        int quads() {
            return size / QUAD_INTS;
        }

        /** Turns the order of the last quads round, so that a layer that lies on another is drawn before it. */
        void turnRound(int fromQuad) {
            var quad = new int[QUAD_INTS];
            for (int low = fromQuad * QUAD_INTS, high = size - QUAD_INTS; low < high; low += QUAD_INTS, high -= QUAD_INTS) {
                System.arraycopy(vertices, low, quad, 0, QUAD_INTS);
                System.arraycopy(vertices, high, vertices, low, QUAD_INTS);
                System.arraycopy(quad, 0, vertices, high, QUAD_INTS);
            }
        }

        /** Once, when no face comes any more. */
        void finish() {
            vertices = Arrays.copyOf(vertices, size);
        }

        /** Hands the vertices over and keeps none of them. */
        int[] give() {
            var given = vertices;
            vertices = new int[0];
            return given;
        }
    }

    int quads() {
        return parts.stream().mapToInt(Part::quads).sum();
    }
}
