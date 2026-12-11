package rotp.addons.twoh.client.canonfx.real;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import java.util.Arrays;

import org.lwjgl.opengl.ARBInstancedArrays;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * A growing list of instances of one primitive and its vertex array (CANON-FX.md 12.3): each instance is a few float
 * attributes (one per program attribute, in location order), drawn as a four-corner strip per instance. The vertex
 * array is made on the first draw and filled again each frame.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxInstances {
    private final int[] sizes;
    private final int stride;
    private float[] data = new float[0];
    private int count;
    private int vao;
    private int vbo;
    private FloatBuffer upload;

    /** {@code sizes}: the float count of each attribute, in location order. */
    public RealFxInstances(int... sizes) {
        this.sizes = sizes.clone();
        int s = 0;
        for (int n : sizes) {
            s += n;
        }
        stride = s;
    }

    public int stride() {
        return stride;
    }

    public int count() {
        return count;
    }

    public boolean isEmpty() {
        return count == 0;
    }

    /** The vertex array exists (made by the first {@link #upload}). */
    public boolean ready() {
        return vao != 0;
    }

    public void clear() {
        count = 0;
    }

    /** One instance: exactly {@link #stride()} floats. */
    public void add(float... values) {
        if (values.length != stride) {
            throw new IllegalArgumentException("an instance has " + stride + " floats, not " + values.length);
        }
        ensure(count + 1);
        System.arraycopy(values, 0, data, count * stride, stride);
        count++;
    }

    private void ensure(int instances) {
        if (data.length < instances * stride) {
            data = Arrays.copyOf(data, Math.max(instances * stride, Math.max(64 * stride, data.length * 2)));
        }
    }

    /** The float at attribute slot {@code offset} of instance {@code i}. */
    public float get(int i, int offset) {
        return data[i * stride + offset];
    }

    /** Reorders the instances by {@code order} (instance indices). */
    public void reorder(int[] order) {
        float[] out = new float[Math.max(data.length, count * stride)];
        for (int k = 0; k < count; k++) {
            System.arraycopy(data, order[k] * stride, out, k * stride, stride);
        }
        data = out;
    }

    /** Sends the instances to the GPU (render thread). */
    public void upload() {
        if (vao == 0) {
            GLCapabilities caps = GL.getCapabilities();
            if (!caps.OpenGL33 && !caps.GL_ARB_instanced_arrays) {
                // the caller's guard then turns the realistic route off: the classic effects are drawn
                throw new IllegalStateException("instanced attributes need GL 3.3 or ARB_instanced_arrays");
            }
            vao = glGenVertexArrays();
            vbo = glGenBuffers();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            int offset = 0;
            for (int i = 0; i < sizes.length; i++) {
                glEnableVertexAttribArray(i);
                glVertexAttribPointer(i, sizes[i], GL_FLOAT, false, stride * 4, offset * 4L);
                divisor(i);
                offset += sizes[i];
            }
        }
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        int n = count * stride;
        if (upload == null || upload.capacity() < n) {
            if (upload != null) MemoryUtil.memFree(upload);
            upload = MemoryUtil.memAllocFloat(Math.max(n, 1024));
        }
        upload.clear();
        upload.put(data, 0, n).flip();
        glBufferData(GL_ARRAY_BUFFER, (long) upload.capacity() * 4, GL_STREAM_DRAW);
        glBufferSubData(GL_ARRAY_BUFFER, 0, upload);
    }

    /**
     * One attribute per instance. The game asks for a GL 3.2 context and NVIDIA gives exactly that, so LWJGL leaves the
     * core 3.3 entry point unloaded and calling it aborts the JVM; the extension's own entry point is loaded there.
     */
    private static void divisor(int index) {
        if (GL.getCapabilities().OpenGL33) {
            glVertexAttribDivisor(index, 1);
        } else {
            ARBInstancedArrays.glVertexAttribDivisorARB(index, 1);
        }
    }

    /** Draws instances [first, first + n) of what {@link #upload} sent, with the program in use. */
    public void draw(int first, int n) {
        if (n <= 0) {
            return;
        }
        glBindVertexArray(vao);
        if (first == 0) {
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, n);
        } else {
            // the attributes start at this instance (base instance is not in GL 3.3)
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            int offset = 0;
            for (int i = 0; i < sizes.length; i++) {
                glVertexAttribPointer(i, sizes[i], GL_FLOAT, false, stride * 4, ((long) first * stride + offset) * 4L);
                offset += sizes[i];
            }
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, n);
            offset = 0;
            for (int i = 0; i < sizes.length; i++) {
                glVertexAttribPointer(i, sizes[i], GL_FLOAT, false, stride * 4, offset * 4L);
                offset += sizes[i];
            }
        }
    }

    public void close() {
        if (vao != 0) glDeleteVertexArrays(vao);
        if (vbo != 0) glDeleteBuffers(vbo);
        if (upload != null) MemoryUtil.memFree(upload);
        vao = 0;
        vbo = 0;
        upload = null;
    }
}
