package rotp.addons.kingcrimson.client.gl;

import org.lwjgl.opengl.ARBInstancedArrays;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * King Crimson's only way to make a vertex attribute advance once per instance. The game asks for a GL 3.2 context and
 * NVIDIA gives exactly that: LWJGL then leaves the core 3.3 entry point unloaded and calling it aborts the JVM, while
 * the ARB_instanced_arrays extension's own entry point is loaded. A source contract keeps every divisor call in here.
 */
@OnlyIn(Dist.CLIENT)
public final class GlInstancing {
    private GlInstancing() {}

    /** What this class asks of GL, so a contract can run it without a context. */
    interface Backend {
        boolean core33();

        boolean arbInstancedArrays();

        void coreDivisor(int index, int divisor);

        void arbDivisor(int index, int divisor);
    }

    /** Whether the current context can draw per-instance attributes at all. */
    public static boolean available() {
        return available(Lwjgl.INSTANCE);
    }

    /** The attribute at index advances once per instance. */
    public static void perInstance(int index) {
        perInstance(Lwjgl.INSTANCE, index);
    }

    static boolean available(Backend gl) {
        return gl.core33() || gl.arbInstancedArrays();
    }

    static void perInstance(Backend gl, int index) {
        if (gl.core33()) {
            gl.coreDivisor(index, 1);
        } else if (gl.arbInstancedArrays()) {
            gl.arbDivisor(index, 1);
        } else {
            throw new IllegalStateException("Per-instance attributes need OpenGL 3.3 or ARB_instanced_arrays");
        }
    }

    /** The real calls on the current context. */
    private static final class Lwjgl implements Backend {
        static final Lwjgl INSTANCE = new Lwjgl();

        @Override
        public boolean core33() {
            return GL.getCapabilities().OpenGL33;
        }

        @Override
        public boolean arbInstancedArrays() {
            return GL.getCapabilities().GL_ARB_instanced_arrays;
        }

        @Override
        public void coreDivisor(int index, int divisor) {
            GL33.glVertexAttribDivisor(index, divisor);
        }

        @Override
        public void arbDivisor(int index, int divisor) {
            ARBInstancedArrays.glVertexAttribDivisorARB(index, divisor);
        }
    }
}
