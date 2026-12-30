package rotp.core.client.cosmos;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.client.shader.core.RenderTargetState;

/**
 * A copy of the finished picture, for a pass that has to read what it is drawn over or for a later frame. It takes four bytes a pixel
 * of the screen, from the first {@link #take} to {@link #close}. Render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosPicture {
    private RenderTarget copy;

    /** Copies the main target's colour as it is now; makes the copy anew when the screen's size has changed. */
    public void take() {
        RenderSystem.assertOnRenderThread();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        RenderTargetState bound = new RenderTargetState();
        bound.capture();
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try {
            if (!fits(main)) {
                close();
                copy = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            }
            if (scissor) GlStateManager._disableScissorTest();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
            GL30.glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height,
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        } finally {
            if (scissor) GlStateManager._enableScissorTest();
            bound.restore();
        }
    }

    /** The copy's texture, 0 when there is none. */
    public int texture() {
        return copy == null ? 0 : copy.getColorTextureId();
    }

    /** Whether there is a copy of this target's size. */
    public boolean fits(RenderTarget main) {
        return copy != null && copy.width == main.width && copy.height == main.height;
    }

    public void close() {
        RenderSystem.assertOnRenderThread();
        if (copy != null) copy.destroyBuffers();
        copy = null;
    }
}
