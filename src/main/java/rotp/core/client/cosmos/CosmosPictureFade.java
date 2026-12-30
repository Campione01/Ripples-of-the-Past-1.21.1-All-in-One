package rotp.core.client.cosmos;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.shader.core.RenderTargetState;
import rotp.core.core.JojoMod;

/**
 * An effect's last finished picture, fading off the world that came back in one frame: the world is under it from the first moment, so
 * a shader pack's exposure follows it, and whoever stood in the effect goes with it. {@link CosmosReturnFade} fades the cosmos alone
 * and leaves holes where bodies stood. One per effect; all of it on the render thread at the end of AFTER_LEVEL, where neither the
 * crosshair nor the HUD is in the picture yet. The picture takes four bytes a pixel, from the first {@link #keep} to {@link #close}.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosPictureFade {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static ShaderInstance program;
    private static boolean failureLogged;

    private final CosmosReturnFade.Law law;
    private RenderTarget picture;
    private boolean fading;
    private float seconds;
    private long paintedAtNanos;

    public CosmosPictureFade(CosmosReturnFade.Law law) {
        this.law = law;
    }

    public static void loadCoreShader(RegisterShadersEvent event) {
        ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc("cosmos_picture"), DefaultVertexFormat.POSITION,
                shader -> program = shader);
    }

    /** Keeps the picture as it is now, in every frame of the effect: nobody knows which one is the last. */
    public void keep() {
        RenderSystem.assertOnRenderThread();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        fading = false;
        RenderTargetState bound = new RenderTargetState();
        bound.capture();
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try {
            if (!fits(main)) {
                close();
                picture = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            }
            if (scissor) GlStateManager._disableScissorTest();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, picture.frameBufferId);
            GL30.glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        } finally {
            if (scissor) GlStateManager._enableScissorTest();
            bound.restore();
        }
    }

    /** The effect is over and its world is back: from now on {@link #paint} fades what was kept. False when nothing was. */
    public boolean begin() {
        if (picture == null || fading) return false;
        fading = true;
        seconds = 0.0F;
        paintedAtNanos = System.nanoTime();
        return true;
    }

    /** Over the finished picture of the returned world, while the fade lasts. It stands still while the game is paused. */
    public void paint() {
        if (!fading) return;
        Minecraft minecraft = Minecraft.getInstance();
        long now = System.nanoTime();
        if (!minecraft.isPaused()) seconds += (now - paintedAtNanos) * 1.0E-9F;
        paintedAtNanos = now;
        float opacity = law.opacity(seconds);
        if (program == null || opacity <= 0.0F || !fits(minecraft.getMainRenderTarget())) {
            close();
            return;
        }
        try {
            CosmosFinalPaint.draw(program, picture.getColorTextureId(), Math.min(opacity, 1.0F), uniforms -> {});
        } catch (RuntimeException | LinkageError failure) {
            close();
            if (!failureLogged) {
                failureLogged = true;
                LOGGER.warn("An effect's last picture could not be drawn; the world comes back at once.", failure);
            }
        }
    }

    /** Gives the picture back; nothing fades any more. */
    public void close() {
        RenderSystem.assertOnRenderThread();
        if (picture != null) picture.destroyBuffers();
        picture = null;
        fading = false;
    }

    private boolean fits(RenderTarget main) {
        return picture != null && picture.width == main.width && picture.height == main.height;
    }
}
