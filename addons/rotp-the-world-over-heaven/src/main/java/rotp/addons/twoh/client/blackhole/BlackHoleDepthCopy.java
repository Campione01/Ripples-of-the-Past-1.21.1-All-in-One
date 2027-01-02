package rotp.addons.twoh.client.blackhole;

import static org.lwjgl.opengl.GL33C.*;

import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The depth copies, taken in the middle of the frame (after the opaque scene, before a pack's composites) with a GL
 * program of our own and raw GL state, saved and put back exactly: a ShaderInstance drawn while Iris renders the world
 * is sent to Iris's own framebuffer at its apply, and Minecraft's state cache must not see what this step does. Copies
 * the raw window depth into an R32F texture (any depth format the pack chose reads the same), with nothing but GL 3.3.
 * The rifts of the canon FX use it too (client/canonfx/rift).
 */
@OnlyIn(Dist.CLIENT)
public final class BlackHoleDepthCopy {
    private static final String VERTEX = "#version 330 core\n"
            + "void main() {\n"
            + "    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));\n"
            + "    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n"
            + "}\n";
    private static final String FRAGMENT = "#version 330 core\n"
            + "uniform sampler2D Src;\n"
            + "out vec4 fragColor;\n"
            + "void main() {\n"
            + "    fragColor = vec4(texelFetch(Src, ivec2(gl_FragCoord.xy), 0).r, 0.0, 0.0, 1.0);\n"
            + "}\n";

    private static int program;
    private static int vao;

    private BlackHoleDepthCopy() {}

    /** Copies {@code depthTexture} into the R32F colour target of {@code fbo} ({@code width} x {@code height}). */
    public static void copy(int depthTexture, int fbo, int width, int height) {
        copy(new int[] {depthTexture}, fbo, width, height);
    }

    /**
     * The same for a frame that is finished but for the hand, no shader pack in it: the depth of everything it shows, into a
     * target of the main one's size. With "Fabulous!" graphics the main target no longer has it: the game has put its layers
     * together by a picture over the whole screen, whose own depth lies there now, before everything. The layers still have
     * theirs, the translucent one on top of the opaque scene's; the nearest of them is what the main target holds with
     * "Fancy" graphics, where the weather leaves no depth either.
     */
    public static void copyFinished(RenderTarget main, int fbo) {
        copy(finished(main), fbo, main.width, main.height);
    }

    /**
     * {@link #copy(int, int, int, int)} for a step that has saved the GL state itself and puts it back afterwards: nothing is
     * asked of the driver here, and the state is left as the copy needs it. Render thread.
     */
    public static void copyUnsaved(int depthTexture, int fbo, int width, int height) {
        draw(new int[] {depthTexture}, fbo, width, height, null);
    }

    /**
     * {@link #copyFinished} in the same way as {@link #copyUnsaved}.
     *
     * @param part (x, y, w, h) in pixels from below: what lies outside of it keeps what an earlier copy has left there; null
     *             for all of it
     */
    public static void copyFinishedUnsaved(RenderTarget main, int fbo, @Nullable int[] part) {
        draw(finished(main), fbo, main.width, main.height, part);
    }

    private static int[] finished(RenderTarget main) {
        Minecraft mc = Minecraft.getInstance();
        LevelRenderer level = mc.levelRenderer;
        RenderTarget translucent = level.getTranslucentTarget();
        if (!Minecraft.useShaderTransparency() || !fits(translucent, main)) {
            return new int[] {main.getDepthTextureId()};
        }
        // without clouds the game leaves an old picture of them in their layer
        RenderTarget clouds = mc.options.getCloudsType() == CloudStatus.OFF ? null : level.getCloudsTarget();
        return Stream.of(translucent, level.getItemEntityTarget(), level.getParticlesTarget(), clouds)
                .filter(layer -> fits(layer, main)).mapToInt(RenderTarget::getDepthTextureId).toArray();
    }

    private static boolean fits(@Nullable RenderTarget layer, RenderTarget main) {
        return layer != null && layer.width == main.width && layer.height == main.height && layer.getDepthTextureId() > 0;
    }

    private static void copy(int[] depthTextures, int fbo, int width, int height) {
        RenderSystem.assertOnRenderThread();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            var colorMask = stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, colorMask);
            int drawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            int readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
            int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
            int oldActive = glGetInteger(GL_ACTIVE_TEXTURE);
            glActiveTexture(GL_TEXTURE0);
            int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
            int oldSampler = glGetInteger(GL_SAMPLER_BINDING);
            boolean blend = glIsEnabled(GL_BLEND);
            boolean depthTest = glIsEnabled(GL_DEPTH_TEST);
            boolean cull = glIsEnabled(GL_CULL_FACE);
            boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
            boolean stencil = glIsEnabled(GL_STENCIL_TEST);
            boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
            int equationRgb = glGetInteger(GL_BLEND_EQUATION_RGB);
            int equationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
            try {
                draw(depthTextures, fbo, width, height, null);
            } finally {
                glBlendEquationSeparate(equationRgb, equationAlpha);
                glBindTexture(GL_TEXTURE_2D, oldTexture);
                glBindSampler(0, oldSampler);
                glActiveTexture(oldActive);
                glBindVertexArray(oldVao);
                glUseProgram(oldProgram);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFbo);
                glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
                glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
                glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0);
                glDepthMask(depthMask);
                toggle(GL_BLEND, blend);
                toggle(GL_DEPTH_TEST, depthTest);
                toggle(GL_CULL_FACE, cull);
                toggle(GL_SCISSOR_TEST, scissor);
                toggle(GL_STENCIL_TEST, stencil);
            }
        }
    }

    /** The nearest of these depths. */
    private static void draw(int[] depthTextures, int fbo, int width, int height, @Nullable int[] part) {
        RenderSystem.assertOnRenderThread();
        if (program == 0) {
            build();
        }
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glViewport(0, 0, width, height);
        glDisable(GL_BLEND);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        if (part == null) {
            glDisable(GL_SCISSOR_TEST);
        } else {
            glEnable(GL_SCISSOR_TEST);
            glScissor(part[0], part[1], part[2], part[3]);
        }
        glDisable(GL_STENCIL_TEST);
        glDepthMask(false);
        glColorMask(true, true, true, true);
        glUseProgram(program);
        glBindVertexArray(vao);
        glActiveTexture(GL_TEXTURE0);
        glBindSampler(0, 0);
        for (int i = 0; i < depthTextures.length; i++) {
            if (i == 1) {
                glEnable(GL_BLEND);
                glBlendEquation(GL_MIN);
            }
            glBindTexture(GL_TEXTURE_2D, depthTextures[i]);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        }
    }

    private static void toggle(int cap, boolean on) {
        if (on) glEnable(cap); else glDisable(cap);
    }

    private static void build() {
        int vs = shader(GL_VERTEX_SHADER, VERTEX);
        int fs = shader(GL_FRAGMENT_SHADER, FRAGMENT);
        int p = glCreateProgram();
        glAttachShader(p, vs);
        glAttachShader(p, fs);
        glLinkProgram(p);
        glDeleteShader(vs);
        glDeleteShader(fs);
        if (glGetProgrami(p, GL_LINK_STATUS) != GL_TRUE) {
            String log = glGetProgramInfoLog(p);
            glDeleteProgram(p);
            throw new IllegalStateException("depth copy program: " + log);
        }
        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
        glUseProgram(p);
        glUniform1i(glGetUniformLocation(p, "Src"), 0);
        glUseProgram(oldProgram);
        program = p;
        vao = glGenVertexArrays();
    }

    private static int shader(int type, String source) {
        int s = glCreateShader(type);
        glShaderSource(s, source);
        glCompileShader(s);
        if (glGetShaderi(s, GL_COMPILE_STATUS) != GL_TRUE) {
            String log = glGetShaderInfoLog(s);
            glDeleteShader(s);
            throw new IllegalStateException("depth copy shader: " + log);
        }
        return s;
    }
}
