package rotp.core.client.shader;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;

/**
 * Runs a post chain that writes the main target without losing the main target's depth. Vanilla PostPass.process clears
 * the target it writes, depth included, and the Stand translucency queue drains later in the frame, before the hand: a
 * Stand body, or anything else queued with them, would meet a cleared depth and be drawn over whatever stands in front of it.
 */
@ApiStatus.Internal
public final class MainTargetDepthKeeper {
	@Nullable
	private static RenderTarget saved;

	private MainTargetDepthKeeper() {}

	public static void process(PostChain chain, RenderTarget main, float partialTick) {
		boolean kept = save(main);
		chain.process(partialTick);
		if (kept) {
			blitDepth(saved.frameBufferId, main.frameBufferId, main.width, main.height);
		}
	}

	private static boolean save(RenderTarget main) {
		if (!main.useDepth || main.width <= 0 || main.height <= 0) {
			return false;
		}
		if (saved == null) {
			saved = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
		}
		else if (saved.width != main.width || saved.height != main.height) {
			saved.resize(main.width, main.height, Minecraft.ON_OSX);
		}
		// A depth blit needs the same format on both sides: with a stencil the main target's depth is combined with it.
		if (main.isStencilEnabled() && !saved.isStencilEnabled()) {
			saved.enableStencil();
		}
		blitDepth(main.frameBufferId, saved.frameBufferId, main.width, main.height);
		return true;
	}

	private static void blitDepth(int from, int to, int width, int height) {
		int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		try {
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from);
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to);
			GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
		}
		finally {
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
		}
	}

	public static void close() {
		if (saved != null) {
			saved.destroyBuffers();
			saved = null;
		}
	}
}
