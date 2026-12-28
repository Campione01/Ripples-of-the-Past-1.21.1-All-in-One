package rotp.addons.twoh.client.canonfx.real;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import rotp.addons.twoh.client.gl.GlUnpack;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Raw GL for the realistic FX (CANON-FX.md 12.3): every step saves the state it may touch and puts it back exactly, so
 * Minecraft's state cache, Iris and anything drawn after us see the GL as they left it; and the texture, framebuffer and
 * vertex helpers the pipeline needs, with nothing above GL 3.3 core. No Minecraft class is used here: the offline
 * harness runs these classes on its own context.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxGl {
    /** Texture units the pipeline may use; each one's bindings are saved. */
    public static final int UNITS = 16;

    private RealFxGl() {}

    /** What a step finds: framebuffers, viewport, tests, masks, blend, program, vertex state, texture units, unpacking. */
    public static final class Saved implements AutoCloseable {
        private final int drawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        private final int readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        private final int[] viewport = new int[4];
        private final int[] scissorBox = new int[4];
        private final boolean blend = glIsEnabled(GL_BLEND);
        private final boolean depthTest = glIsEnabled(GL_DEPTH_TEST);
        private final boolean cull = glIsEnabled(GL_CULL_FACE);
        private final boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        private final boolean stencil = glIsEnabled(GL_STENCIL_TEST);
        private final boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        private final int depthFunc = glGetInteger(GL_DEPTH_FUNC);
        private final boolean[] colorMask = new boolean[4];
        private final int[] blendFunc = {glGetInteger(GL_BLEND_SRC_RGB), glGetInteger(GL_BLEND_DST_RGB),
                glGetInteger(GL_BLEND_SRC_ALPHA), glGetInteger(GL_BLEND_DST_ALPHA)};
        private final int[] blendEquation = {glGetInteger(GL_BLEND_EQUATION_RGB), glGetInteger(GL_BLEND_EQUATION_ALPHA)};
        private final int program = glGetInteger(GL_CURRENT_PROGRAM);
        private final int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        private final int arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
        private final int[][] units = new int[UNITS][4];
        private final int[] unpack = {glGetInteger(GL_UNPACK_ALIGNMENT), glGetInteger(GL_UNPACK_ROW_LENGTH),
                glGetInteger(GL_UNPACK_SKIP_ROWS), glGetInteger(GL_UNPACK_SKIP_PIXELS), glGetInteger(GL_UNPACK_IMAGE_HEIGHT),
                glGetInteger(GL_UNPACK_SKIP_IMAGES)};
        private final int unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);

        public Saved() {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var v = stack.mallocInt(4);
                glGetIntegerv(GL_VIEWPORT, v);
                v.get(viewport);
                var s = stack.mallocInt(4);
                glGetIntegerv(GL_SCISSOR_BOX, s);
                s.get(scissorBox);
                ByteBuffer m = stack.malloc(4);
                glGetBooleanv(GL_COLOR_WRITEMASK, m);
                for (int i = 0; i < 4; i++) {
                    colorMask[i] = m.get(i) != 0;
                }
            }
            for (int u = 0; u < UNITS; u++) {
                glActiveTexture(GL_TEXTURE0 + u);
                units[u][0] = glGetInteger(GL_TEXTURE_BINDING_2D);
                units[u][1] = glGetInteger(GL_TEXTURE_BINDING_3D);
                units[u][2] = glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY);
                units[u][3] = glGetInteger(GL_SAMPLER_BINDING);
            }
            glActiveTexture(activeTexture);
        }

        @Override
        public void close() {
            for (int u = 0; u < UNITS; u++) {
                glActiveTexture(GL_TEXTURE0 + u);
                glBindTexture(GL_TEXTURE_2D, units[u][0]);
                glBindTexture(GL_TEXTURE_3D, units[u][1]);
                glBindTexture(GL_TEXTURE_2D_ARRAY, units[u][2]);
                glBindSampler(u, units[u][3]);
            }
            glActiveTexture(activeTexture);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
            glUseProgram(program);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFbo);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            glScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
            toggle(GL_SCISSOR_TEST, scissor);
            toggle(GL_BLEND, blend);
            glBlendFuncSeparate(blendFunc[0], blendFunc[1], blendFunc[2], blendFunc[3]);
            glBlendEquationSeparate(blendEquation[0], blendEquation[1]);
            toggle(GL_DEPTH_TEST, depthTest);
            toggle(GL_CULL_FACE, cull);
            toggle(GL_STENCIL_TEST, stencil);
            glDepthMask(depthMask);
            glDepthFunc(depthFunc);
            glColorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
            glPixelStorei(GL_UNPACK_ALIGNMENT, unpack[0]);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, unpack[1]);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, unpack[2]);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, unpack[3]);
            glPixelStorei(GL_UNPACK_IMAGE_HEIGHT, unpack[4]);
            glPixelStorei(GL_UNPACK_SKIP_IMAGES, unpack[5]);
        }
    }

    /** Runs a step with the GL state saved before and put back after, whatever happens. */
    public static void saving(Runnable step) {
        Saved saved = new Saved();
        try {
            step.run();
        } finally {
            saved.close();
        }
    }

    public static void toggle(int cap, boolean on) {
        if (on) glEnable(cap); else glDisable(cap);
    }

    /** The plain state every pass starts from: no depth, no stencil, no culling, no scissor, all colours written. */
    public static void plain() {
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glColorMask(true, true, true, true);
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
        glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
        glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
        glPixelStorei(GL_UNPACK_IMAGE_HEIGHT, 0);
        glPixelStorei(GL_UNPACK_SKIP_IMAGES, 0);
        for (int u = 0; u < UNITS; u++) {
            glBindSampler(u, 0);
        }
    }

    /** How a pass mixes into its target. */
    public enum Blend { NONE, ADD, OVER, MAX, MIN, MIX, SCREEN, LIT }

    public static void blend(Blend b) {
        switch (b) {
            case NONE -> glDisable(GL_BLEND);
            case ADD -> {
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                glBlendFunc(GL_ONE, GL_ONE);
            }
            case OVER -> {
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            }
            case MAX -> {
                glEnable(GL_BLEND);
                glBlendEquation(GL_MAX);
                glBlendFunc(GL_ONE, GL_ONE);
            }
            case MIN -> {
                glEnable(GL_BLEND);
                glBlendEquation(GL_MIN);
                glBlendFunc(GL_ONE, GL_ONE);
            }
            case MIX -> {
                // colour by its alpha over what is there; the target's alpha kept
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            }
            case SCREEN -> {
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_COLOR, GL_ZERO, GL_ONE);
            }
            case LIT -> {
                // what is there times twice the colour: a half leaves it, more lights it, less takes light away
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                glBlendFuncSeparate(GL_DST_COLOR, GL_SRC_COLOR, GL_ZERO, GL_ONE);
            }
        }
    }

    // ---- textures ----

    public static int texture2d(int internal, int format, int type, int w, int h, boolean linear, int levels) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, id);
        for (int l = 0; l < levels; l++) {
            glTexImage2D(GL_TEXTURE_2D, l, internal, Math.max(1, w >> l), Math.max(1, h >> l), 0, format, type,
                    (ByteBuffer) null);
        }
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, levels - 1);
        int min = levels > 1 ? GL_LINEAR_MIPMAP_LINEAR : (linear ? GL_LINEAR : GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, min);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, linear ? GL_LINEAR : GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return id;
    }

    public static int texture3d(int size, ShortBuffer r16) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, id);
        GlUnpack.texImage3D(GL_TEXTURE_3D, 0, GL_R16, size, size, size, GL_RED, GL_UNSIGNED_SHORT, r16, 1);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAX_LEVEL, 0);
        return id;
    }

    public static int textureArray(int w, int h, int layers, ShortBuffer r16) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D_ARRAY, id);
        GlUnpack.texImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_R16, w, h, layers, GL_RED, GL_UNSIGNED_SHORT, r16, 1);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_LEVEL, 0);
        return id;
    }

    public static int table(int w, FloatBuffer rgb) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, id);
        GlUnpack.texImage2D(GL_TEXTURE_2D, 0, GL_RGB16F, w, 1, GL_RGB, GL_FLOAT, rgb, 1);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);
        return id;
    }

    /** A framebuffer over colour textures (attachment i = texture i; 0 entries leave a slot empty). */
    public static int framebuffer(int... colours) {
        int id = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, id);
        int[] buffers = new int[colours.length];
        for (int i = 0; i < colours.length; i++) {
            if (colours[i] != 0) {
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D, colours[i], 0);
                buffers[i] = GL_COLOR_ATTACHMENT0 + i;
            } else {
                buffers[i] = GL_NONE;
            }
        }
        glDrawBuffers(buffers);
        int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("framebuffer incomplete: 0x" + Integer.toHexString(status));
        }
        return id;
    }

    public static void deleteTexture(int id) {
        if (id != 0) glDeleteTextures(id);
    }

    public static void deleteFramebuffer(int id) {
        if (id != 0) glDeleteFramebuffers(id);
    }

    /** Binds a texture to a unit with no sampler object over it. */
    public static void bind(int unit, int target, int texture) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(target, texture);
        glBindSampler(unit, 0);
    }

    /** A rectangle (x, y, w, h) in a target of size w x h, scaled from frame pixels; null when empty. */
    @Nullable
    public static int[] scaled(int[] box, int frameW, int frameH, int w, int h) {
        if (box == null) {
            return null;
        }
        int x0 = (int) Math.floor(box[0] * (double) w / frameW);
        int y0 = (int) Math.floor(box[1] * (double) h / frameH);
        int x1 = (int) Math.ceil(box[2] * (double) w / frameW);
        int y1 = (int) Math.ceil(box[3] * (double) h / frameH);
        x0 = Math.max(0, x0);
        y0 = Math.max(0, y0);
        x1 = Math.min(w, x1);
        y1 = Math.min(h, y1);
        return x1 <= x0 || y1 <= y0 ? null : new int[] {x0, y0, x1 - x0, y1 - y0};
    }

    public static void scissor(@Nullable int[] rect) {
        if (rect == null) {
            glDisable(GL_SCISSOR_TEST);
        } else {
            glEnable(GL_SCISSOR_TEST);
            glScissor(rect[0], rect[1], rect[2], rect[3]);
        }
    }
}
