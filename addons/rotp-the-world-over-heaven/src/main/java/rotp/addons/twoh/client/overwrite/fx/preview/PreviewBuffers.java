package rotp.addons.twoh.client.overwrite.fx.preview;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.IntBuffer;
import java.util.List;
import java.util.function.IntConsumer;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import org.lwjgl.BufferUtils;
import org.lwjgl.PointerBuffer;
import rotp.addons.twoh.client.overwrite.fx.preview.PreviewMesh.Part;

/**
 * A preview on the graphics card. It is filled over some frames if it is large, and drawn after that with one call for
 * each texture, whatever the number of its sections. Render thread, with the GL state saved around every call.
 */
final class PreviewBuffers {
    /** What a frame may spend on filling. */
    private static final int SLICE_BYTES = 2 * 1024 * 1024;
    private static final int VERTEX_BYTES = PreviewMesh.VERTEX_INTS * Integer.BYTES;
    private static final int QUAD_INDICES = 6;

    private final BlockPos centre;
    private final int atlas;
    private final List<Part> parts;
    private final int[] quads;
    private final int[] firstVertex;
    private final boolean[] visible;
    private final IntBuffer counts;
    private final IntBuffer firsts;
    private final PointerBuffer offsets;
    private int vertexArray;
    private int vertices;
    private int indices;
    private int filledParts;

    PreviewBuffers(PreviewMesh mesh) {
        centre = mesh.centre();
        atlas = mesh.atlas();
        parts = mesh.parts();
        quads = parts.stream().mapToInt(Part::quads).toArray();
        firstVertex = new int[quads.length];
        visible = new boolean[quads.length];
        counts = BufferUtils.createIntBuffer(quads.length);
        firsts = BufferUtils.createIntBuffer(quads.length);
        offsets = BufferUtils.createPointerBuffer(quads.length);
        int vertexCount = 0;
        int largest = 0;
        for (int index = 0; index < quads.length; index++) {
            firstVertex[index] = vertexCount;
            vertexCount += quads[index] * QuadRecorder.CORNERS;
            largest = Math.max(largest, quads[index]);
        }
        vertexArray = glGenVertexArrays();
        glBindVertexArray(vertexArray);
        vertices = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, vertices);
        glBufferData(GL_ARRAY_BUFFER, (long) vertexCount * VERTEX_BYTES, GL_STATIC_DRAW);
        attribute(0, 3, GL_FLOAT, false, 0);
        attribute(1, 2, GL_FLOAT, false, 3);
        attribute(2, 4, GL_UNSIGNED_BYTE, true, 5);
        attribute(3, 4, GL_UNSIGNED_BYTE, false, 6);
        indices = glGenBuffers();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, corners(largest), GL_STATIC_DRAW);
    }

    private static void attribute(int place, int count, int type, boolean isFraction, int fromInt) {
        glEnableVertexAttribArray(place);
        glVertexAttribPointer(place, count, type, isFraction, VERTEX_BYTES, (long) fromInt * Integer.BYTES);
    }

    /** The same two triangles for every quad; each part starts from its own first vertex. */
    private static int[] corners(int quads) {
        var corners = new int[quads * QUAD_INDICES];
        for (int quad = 0, index = 0; quad < quads; quad++) {
            int first = quad * QuadRecorder.CORNERS;
            corners[index++] = first;
            corners[index++] = first + 1;
            corners[index++] = first + 2;
            corners[index++] = first + 2;
            corners[index++] = first + 3;
            corners[index++] = first;
        }
        return corners;
    }

    BlockPos centre() {
        return centre;
    }

    int atlas() {
        return atlas;
    }

    /** @return whether everything is there */
    boolean fill() {
        glBindBuffer(GL_ARRAY_BUFFER, vertices);
        long filledBytes = 0;
        while (filledParts < parts.size() && filledBytes < SLICE_BYTES) {
            var data = parts.get(filledParts).give();
            glBufferSubData(GL_ARRAY_BUFFER, (long) firstVertex[filledParts] * VERTEX_BYTES, data);
            filledBytes += (long) data.length * Integer.BYTES;
            filledParts++;
        }
        return filledParts == parts.size();
    }

    /** Looks once a frame which sections are in sight. */
    boolean isInSight(Frustum frustum) {
        boolean any = false;
        for (int index = 0; index < visible.length; index++) {
            visible[index] = frustum.isVisible(parts.get(index).box);
            any |= visible[index];
        }
        return any;
    }

    /** Whether any of what is in sight comes back. */
    boolean hasComing() {
        for (int index = 0; index < visible.length; index++) {
            if (visible[index] && parts.get(index).comes) return true;
        }
        return false;
    }

    /** @param bindTexture is told of each texture before its faces are drawn */
    void draw(boolean comes, IntConsumer bindTexture) {
        glBindVertexArray(vertexArray);
        for (int index = 0; index < visible.length; ) {
            var first = parts.get(index);
            counts.clear();
            firsts.clear();
            offsets.clear();
            while (index < visible.length && parts.get(index).comes == first.comes && parts.get(index).texture == first.texture) {
                if (visible[index] && first.comes == comes) {
                    counts.put(quads[index] * QUAD_INDICES);
                    firsts.put(firstVertex[index]);
                    offsets.put(0L);
                }
                index++;
            }
            if (counts.position() == 0) continue;
            bindTexture.accept(first.texture);
            glMultiDrawElementsBaseVertex(GL_TRIANGLES, counts.flip(), GL_UNSIGNED_INT, offsets.flip(), firsts.flip());
        }
    }

    void delete() {
        glDeleteVertexArrays(vertexArray);
        glDeleteBuffers(vertices);
        glDeleteBuffers(indices);
        vertexArray = 0;
        vertices = 0;
        indices = 0;
    }
}
