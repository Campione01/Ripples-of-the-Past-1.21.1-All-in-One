package rotp.addons.softandwet.client.film;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import org.lwjgl.opengl.ARBInstancedArrays;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Raw GL for the film pass (GL 3.3 core, or the game's 3.2 core context with the 3.3 extensions): every step saves the state it touches and puts it back exactly, so Minecraft's
 * state cache, a shader pack and anything drawn after us find the GL as they left it; the programs, the R32F depth copies
 * and the frame copy, the instance buffer, and GPU timestamps read a few frames later (the pass never waits).
 */
final class FilmGl {
    private static final int UNITS = 3;

    private FilmGl() {}

    /** What a step finds, put back when it closes. */
    static final class Saved implements AutoCloseable {
        private final int drawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        private final int readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        private final int[] viewport = new int[4];
        private final boolean blend = glIsEnabled(GL_BLEND);
        private final boolean depthTest = glIsEnabled(GL_DEPTH_TEST);
        private final boolean cull = glIsEnabled(GL_CULL_FACE);
        private final boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        private final boolean stencil = glIsEnabled(GL_STENCIL_TEST);
        private final boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final boolean[] colorMask = new boolean[4];
        private final int[] blendFunc = {glGetInteger(GL_BLEND_SRC_RGB), glGetInteger(GL_BLEND_DST_RGB),
                glGetInteger(GL_BLEND_SRC_ALPHA), glGetInteger(GL_BLEND_DST_ALPHA)};
        private final int[] blendEquation = {glGetInteger(GL_BLEND_EQUATION_RGB), glGetInteger(GL_BLEND_EQUATION_ALPHA)};
        private final int program = glGetInteger(GL_CURRENT_PROGRAM);
        private final int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        private final int arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        private final int[][] units = new int[UNITS][2];

        Saved() {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var v = stack.mallocInt(4);
                glGetIntegerv(GL_VIEWPORT, v);
                v.get(viewport);
                ByteBuffer m = stack.malloc(4);
                glGetBooleanv(GL_COLOR_WRITEMASK, m);
                for (int i = 0; i < 4; i++) {
                    colorMask[i] = m.get(i) != 0;
                }
            }
            for (int u = 0; u < UNITS; u++) {
                glActiveTexture(GL_TEXTURE0 + u);
                units[u][0] = glGetInteger(GL_TEXTURE_BINDING_2D);
                units[u][1] = glGetInteger(GL_SAMPLER_BINDING);
            }
            glActiveTexture(activeTexture);
        }

        @Override
        public void close() {
            for (int u = 0; u < UNITS; u++) {
                glActiveTexture(GL_TEXTURE0 + u);
                glBindTexture(GL_TEXTURE_2D, units[u][0]);
                glBindSampler(u, units[u][1]);
            }
            glActiveTexture(activeTexture);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
            glUseProgram(program);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFbo);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            toggle(GL_SCISSOR_TEST, scissor);
            toggle(GL_BLEND, blend);
            glBlendFuncSeparate(blendFunc[0], blendFunc[1], blendFunc[2], blendFunc[3]);
            glBlendEquationSeparate(blendEquation[0], blendEquation[1]);
            toggle(GL_DEPTH_TEST, depthTest);
            toggle(GL_CULL_FACE, cull);
            toggle(GL_STENCIL_TEST, stencil);
            glDepthMask(depthMask);
            glColorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
        }
    }

    /**
     * What this context lacks for the pass, or null. Minecraft asks for a 3.2 core context, so the 3.3 pieces the pass
     * uses (instance divisors, sampler bindings, the second blend source) usually come as ARB extensions.
     */
    static String missing() {
        GLCapabilities caps = GL.getCapabilities();
        if (caps.OpenGL33) {
            return null;
        }
        if (!caps.GL_ARB_instanced_arrays) {
            return "ARB_instanced_arrays";
        }
        if (!caps.GL_ARB_sampler_objects) {
            return "ARB_sampler_objects";
        }
        if (!caps.GL_ARB_blend_func_extended) {
            return "ARB_blend_func_extended";
        }
        return null;
    }

    static void toggle(int cap, boolean on) {
        if (on) {
            glEnable(cap);
        } else {
            glDisable(cap);
        }
    }

    /** No depth, stencil, culling or scissor; every colour written; no sampler objects on our units. */
    static void plain() {
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glColorMask(true, true, true, true);
        for (int u = 0; u < UNITS; u++) {
            glBindSampler(u, 0);
        }
    }

    static int program(String vertex, String fragment) {
        int vs = shader(GL_VERTEX_SHADER, vertex);
        int fs;
        try {
            fs = shader(GL_FRAGMENT_SHADER, fragment);
        } catch (RuntimeException e) {
            glDeleteShader(vs);
            throw e;
        }
        int p = glCreateProgram();
        glAttachShader(p, vs);
        glAttachShader(p, fs);
        glLinkProgram(p);
        glDeleteShader(vs);
        glDeleteShader(fs);
        if (glGetProgrami(p, GL_LINK_STATUS) != GL_TRUE) {
            String log = glGetProgramInfoLog(p);
            glDeleteProgram(p);
            throw new IllegalStateException("film program: " + log);
        }
        return p;
    }

    private static int shader(int type, String source) {
        int s = glCreateShader(type);
        glShaderSource(s, source);
        glCompileShader(s);
        if (glGetShaderi(s, GL_COMPILE_STATUS) != GL_TRUE) {
            String log = glGetShaderInfoLog(s);
            glDeleteShader(s);
            throw new IllegalStateException("film shader: " + log);
        }
        return s;
    }

    /** A {@code width} x {@code height} colour texture, nearest or linear, clamped. */
    static int texture(int internal, int format, int type, int width, int height, boolean linear) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, id);
        glTexImage2D(GL_TEXTURE_2D, 0, internal, width, height, 0, format, type, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, linear ? GL_LINEAR : GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, linear ? GL_LINEAR : GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return id;
    }

    /** A framebuffer drawing into {@code texture}; throws when incomplete. */
    static int framebuffer(int texture) {
        int fbo = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) {
            glDeleteFramebuffers(fbo);
            throw new IllegalStateException("film target incomplete: " + status);
        }
        return fbo;
    }

    static void uniform(int program, String name, float x) {
        int at = glGetUniformLocation(program, name);
        if (at >= 0) {
            glUniform1f(at, x);
        }
    }

    static void uniform(int program, String name, float x, float y) {
        int at = glGetUniformLocation(program, name);
        if (at >= 0) {
            glUniform2f(at, x, y);
        }
    }

    static void uniform(int program, String name, float x, float y, float z) {
        int at = glGetUniformLocation(program, name);
        if (at >= 0) {
            glUniform3f(at, x, y, z);
        }
    }

    static void uniform(int program, String name, float x, float y, float z, float w) {
        int at = glGetUniformLocation(program, name);
        if (at >= 0) {
            glUniform4f(at, x, y, z, w);
        }
    }

    static void sampler(int program, String name, int unit) {
        int at = glGetUniformLocation(program, name);
        if (at >= 0) {
            glUniform1i(at, unit);
        }
    }

    static void matrix(int program, String name, float[] columnMajor) {
        int at = glGetUniformLocation(program, name);
        if (at >= 0) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                FloatBuffer b = stack.mallocFloat(16);
                b.put(columnMajor).flip();
                glUniformMatrix4fv(at, false, b);
            }
        }
    }

    /** The bubbles' instance stream: one vertex array, five vec4 per instance, re-filled each frame. */
    static final class Instances {
        private int vao;
        private int vbo;
        private FloatBuffer staging;

        void upload(float[] data, int count) {
            if (vao == 0) {
                vao = glGenVertexArrays();
                vbo = glGenBuffers();
            }
            int floats = count * FilmQueue.FLOATS;
            if (staging == null || staging.capacity() < floats) {
                if (staging != null) {
                    MemoryUtil.memFree(staging);
                }
                staging = MemoryUtil.memAllocFloat(Math.max(floats, 64 * FilmQueue.FLOATS));
            }
            staging.clear();
            staging.put(data, 0, floats).flip();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, (long) staging.capacity() * Float.BYTES, GL_STREAM_DRAW);
            glBufferSubData(GL_ARRAY_BUFFER, 0, staging);
        }

        /** Draws instances {@code first} .. {@code first + count - 1} as four-corner strips. */
        void draw(int first, int count) {
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            int stride = FilmQueue.FLOATS * Float.BYTES;
            for (int a = 0; a < 5; a++) {
                glEnableVertexAttribArray(a);
                glVertexAttribPointer(a, 4, GL_FLOAT, false, stride, (long) first * stride + a * 4L * Float.BYTES);
                if (GL.getCapabilities().OpenGL33) {
                    glVertexAttribDivisor(a, 1);
                } else {
                    // the game asks for a 3.2 context: the divisor then comes from ARB_instanced_arrays
                    ARBInstancedArrays.glVertexAttribDivisorARB(a, 1);
                }
            }
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
        }

        void close() {
            if (vao != 0) {
                glDeleteVertexArrays(vao);
                glDeleteBuffers(vbo);
                vao = 0;
                vbo = 0;
            }
            if (staging != null) {
                MemoryUtil.memFree(staging);
                staging = null;
            }
        }
    }

    /** GPU time of the pass, from timestamp pairs read four frames later (never waited on). */
    static final class Timer {
        private static final int RING = 4;
        private final int[] begin = new int[RING];
        private final int[] end = new int[RING];
        private final boolean[] pending = new boolean[RING];
        private int at;
        private int usable;

        /** Timestamps need 3.3 or ARB_timer_query; without them the pass is drawn untimed. */
        private boolean usable() {
            if (usable == 0) {
                GLCapabilities caps = GL.getCapabilities();
                usable = caps.OpenGL33 || caps.GL_ARB_timer_query ? 1 : -1;
            }
            return usable > 0;
        }

        void start() {
            if (!usable()) {
                return;
            }
            if (begin[0] == 0) {
                for (int i = 0; i < RING; i++) {
                    begin[i] = glGenQueries();
                    end[i] = glGenQueries();
                }
            }
            glQueryCounter(begin[at], GL_TIMESTAMP);
        }

        void stop() {
            if (!usable()) {
                return;
            }
            glQueryCounter(end[at], GL_TIMESTAMP);
            pending[at] = true;
            at = (at + 1) % RING;
        }

        /** The oldest finished measure in milliseconds, or -1 while none is ready. */
        double take() {
            int slot = at;
            if (usable <= 0 || !pending[slot] || glGetQueryObjecti(end[slot], GL_QUERY_RESULT_AVAILABLE) == GL_FALSE) {
                return -1;
            }
            pending[slot] = false;
            long t0 = glGetQueryObjecti64(begin[slot], GL_QUERY_RESULT);
            long t1 = glGetQueryObjecti64(end[slot], GL_QUERY_RESULT);
            return (t1 - t0) / 1.0E6;
        }

        void close() {
            if (begin[0] != 0) {
                for (int i = 0; i < RING; i++) {
                    glDeleteQueries(begin[i]);
                    glDeleteQueries(end[i]);
                    begin[i] = 0;
                    end[i] = 0;
                    pending[i] = false;
                }
            }
            usable = 0;
        }
    }
}
