package rotp.addons.twoh.client.canonfx.fog.real;

import static org.lwjgl.opengl.GL33C.*;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.fog.screen.DarkFogScreen;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.real.RealFxRenderer;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.real.RealFxTables;
import rotp.addons.twoh.client.canonfx.real.RealFxView;

/**
 * The realistic screen dark fog (ADDENDUM-54 section 3) on the GPU, pure GL, over the finished frame in the GUI: the
 * frame copied (the last pass reads the copy, never the target it writes), at a quarter of its size in linear light
 * (4 x 4 texels averaged; the blur is wide, 0.9 % of the height: at half size it cost 0.4 ms at 4K), its Gaussian blur,
 * and the fog and the wisps written over the frame (its alpha left alone). Its program is the realistic dark fog's third
 * ({@link RealDarkFog#programs}); its targets are its own, made on first use and dropped after ten seconds unused. The
 * GL state is saved before and put back after.
 */
@OnlyIn(Dist.CLIENT)
public final class RealDarkFogScreen {
    public static final RealDarkFogScreen INSTANCE = new RealDarkFogScreen();
    public static final String PROGRAM = "darkfog_screen";
    public static final RealFxShaders.Spec SPEC = RealFxShaders.Spec.fullscreen(PROGRAM, "darkfog_screen.fsh");
    private static final long IDLE_NANOS = 10_000_000_000L;

    /** One frame's fog: the two layers (breathed profiles and weights), their noise times, the setting, the eye's light. */
    public record Params(DarkFogScreen.Profile fog, float fogWeight, DarkFogScreen.Profile wisp, float wispWeight,
                         float fogTime, float wispTime, float setting, float[] light) {}

    private int width;
    private int height;
    private int copy;
    private int copyFbo;
    private final int[] quarter = new int[2];
    private final int[] quarterFbo = new int[2];
    private int vao;
    private long lastUsed;

    private RealDarkFogScreen() {}

    /** Over the frame now (the GUI layer's call): what the GUI has drawn so far is flushed first. */
    public void render(GuiGraphics graphics, Params p) {
        RenderSystem.assertOnRenderThread();
        graphics.flush();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        try {
            draw(main.getColorTextureId(), main.frameBufferId, main.width, main.height, p, System.nanoTime());
        } catch (RuntimeException | LinkageError e) {
            RealFx.report("the screen dark fog", e);
        }
    }

    /** The pass itself (the harness calls it with its own target). */
    public void draw(int frameTexture, int frameFbo, int w, int h, Params p, long nowNanos) {
        RealFxGl.Saved saved = new RealFxGl.Saved();
        try {
            RealFxGl.plain();
            RealFxTables.upload();
            size(w, h);
            lastUsed = nowNanos;
            RealFxView v = flat(w, h, p.fogTime());
            RealFxProgram prog = RealFxShaders.require(PROGRAM);
            prog.use();
            glBindVertexArray(vao);
            RealFxGl.blend(RealFxGl.Blend.NONE);
            int qw = Math.max(1, w / 4);
            int qh = Math.max(1, h / 4);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, frameFbo);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copyFbo);
            glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            float sigma = DarkFogScreen.BLUR * h * 0.25F;
            boolean blur = sigma >= 0.3F;
            if (blur) {
                target(quarterFbo[0], qw, qh);
                RealFxRenderer.common(prog, v, qw, qh);
                prog.setInt("Mode", 1).sampler("Src", 1, GL_TEXTURE_2D, copy);
                RealFxRenderer.fullscreen();
                gaussian(prog, v, quarter[0], quarterFbo[1], qw, qh, 1.0F, 0.0F, sigma);
                gaussian(prog, v, quarter[1], quarterFbo[0], qw, qh, 0.0F, 1.0F, sigma);
            }
            target(frameFbo, w, h);
            RealFxRenderer.common(prog, v, w, h);
            prog.setInt("Mode", 3).setInt("HasBlur", blur ? 1 : 0);
            prog.sampler("Frame", 1, GL_TEXTURE_2D, copy).sampler("Blur", 2, GL_TEXTURE_2D, quarter[0]);
            layer(prog, "FogLayer", p.fog(), p.fogWeight());
            layer(prog, "WispLayer", p.wisp(), p.wispWeight());
            prog.set("FogTime", p.fogTime()).set("WispTime", p.wispTime()).set("Setting", p.setting());
            prog.set("EyeLight", p.light()[0], p.light()[1], p.light()[2]);
            glColorMask(true, true, true, false);
            RealFxRenderer.fullscreen();
            glColorMask(true, true, true, true);
        } finally {
            saved.close();
        }
    }

    private static void layer(RealFxProgram prog, String name, DarkFogScreen.Profile p, float weight) {
        prog.set(name, p.r0(), p.r1(), p.a(), Math.max(0.0F, weight));
    }

    private static void gaussian(RealFxProgram prog, RealFxView v, int src, int fbo, int w, int h, float dx, float dy,
                                 float sigma) {
        target(fbo, w, h);
        RealFxRenderer.common(prog, v, w, h);
        prog.setInt("Mode", 2).set("SrcTexel", 1.0F / w, 1.0F / h).set("Direction", dx, dy).set("Sigma", Math.max(sigma, 0.5F));
        prog.sampler("Src", 1, GL_TEXTURE_2D, src);
        RealFxRenderer.fullscreen();
    }

    private static void target(int fbo, int w, int h) {
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glViewport(0, 0, w, h);
    }

    /** The screen fog needs no camera: the noise and the sizes are all it reads. */
    static RealFxView flat(int w, int h, float time) {
        org.joml.Matrix4f id = new org.joml.Matrix4f();
        org.joml.Vector3f z = new org.joml.Vector3f(0.0F, 0.0F, -1.0F);
        return new RealFxView(w, h, id, id, 0, 0, 0, z, new org.joml.Vector3f(1, 0, 0), new org.joml.Vector3f(0, 1, 0), 1.0F,
                1.0F, 1.0F, time, new org.joml.Vector3f(0, 1, 0), new org.joml.Vector3f(), new org.joml.Vector3f());
    }

    private void size(int w, int h) {
        if (w == width && h == height && copy != 0) {
            return;
        }
        release();
        width = w;
        height = h;
        copy = RealFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, false, 1);
        copyFbo = RealFxGl.framebuffer(copy);
        for (int i = 0; i < 2; i++) {
            quarter[i] = RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, Math.max(1, w / 4), Math.max(1, h / 4), true, 1);
            quarterFbo[i] = RealFxGl.framebuffer(quarter[i]);
        }
        if (vao == 0) {
            vao = glGenVertexArrays();
        }
    }

    /** Drops the targets after ten seconds unused (render thread). */
    public void releaseIdle(long nowNanos) {
        if (copy != 0 && nowNanos - lastUsed > IDLE_NANOS) {
            RealFxGl.saving(this::release);
        }
    }

    private void release() {
        RealFxGl.deleteFramebuffer(copyFbo);
        RealFxGl.deleteTexture(copy);
        copy = copyFbo = 0;
        for (int i = 0; i < 2; i++) {
            RealFxGl.deleteFramebuffer(quarterFbo[i]);
            RealFxGl.deleteTexture(quarter[i]);
            quarterFbo[i] = quarter[i] = 0;
        }
        width = height = 0;
    }

    public void close() {
        release();
        if (vao != 0) {
            glDeleteVertexArrays(vao);
            vao = 0;
        }
    }
}
