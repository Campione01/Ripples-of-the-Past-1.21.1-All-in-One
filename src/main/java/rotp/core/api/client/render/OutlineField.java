package rotp.core.api.client.render;

import java.util.Objects;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.shader.ModShaders;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * For every texel round a mask, the mask's pixel nearest to it: by jump flooding (Rong and Tan, 2006), a handful of passes
 * whose number grows with the logarithm of the distance, where looking along rays costs hundreds of reads a texel.
 * Render thread, with the drawing state kept by the caller.
 */
@OnlyIn(Dist.CLIENT)
final class OutlineField {
	private final int[] textures = new int[2];
	private final int[] framebuffers = new int[2];
	private int width;
	private int height;

	static boolean ready() {
		return ModShaders.maskOutline() != null;
	}

	/**
	 * @param part        what is wanted of the screen; everything of the mask that counts lies in it
	 * @param reachTexels how far from the mask a texel still needs its answer
	 * @return the texture that holds it: a pixel's index + 1 in red and green, 16 bits each, 0 where there is none. Good
	 *         until the next call.
	 */
	int find(RenderTarget mask, int fieldWidth, int fieldHeight, EntityMaskPostEffect.ScreenRect part, int reachTexels) {
		resize(fieldWidth, fieldHeight);
		int left = Mth.clamp(Mth.floor(part.minU() * width), 0, width);
		int bottom = Mth.clamp(Mth.floor(part.minV() * height), 0, height);
		int right = Mth.clamp(Mth.ceil(part.maxU() * width), 0, width);
		int top = Mth.clamp(Mth.ceil(part.maxV() * height), 0, height);

		RenderSystem.disableBlend();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.colorMask(true, true, true, true);

		ShaderInstance shader = Objects.requireNonNull(ModShaders.maskOutline(), "mask_outline");
		shader.setSampler("uMaskTex", mask.getColorTextureId());
		shader.safeGetUniform("uMaskSize").set((float) mask.viewWidth, (float) mask.viewHeight);
		shader.safeGetUniform("uFieldSize").set((float) width, (float) height);
		shader.safeGetUniform("uPart").set((float) left, (float) bottom, (float) right, (float) top);
		int found = 0;
		draw(shader, 0, found, left, bottom, right, top);
		for (int distance : jumps(reachTexels)) {
			found = 1 - found;
			draw(shader, distance, found, left, bottom, right, top);
		}
		return textures[found];
	}

	/**
	 * The largest power of two within the reach, halved down to 1, and 1 once more, which mends most of the few texels the
	 * method gives a second-nearest pixel. Together they span more than the reach.
	 */
	static int[] jumps(int reachTexels) {
		int largest = Integer.highestOneBit(Math.max(reachTexels, 1));
		int[] jumps = new int[Integer.numberOfTrailingZeros(largest) + 2];
		for (int pass = 0; pass < jumps.length; pass++) {
			jumps[pass] = Math.max(largest >> pass, 1);
		}
		return jumps;
	}

	private void draw(ShaderInstance shader, int jump, int into, int left, int bottom, int right, int top) {
		// Never the texture that is drawn into, also not for the first step, which reads the mask alone.
		shader.setSampler("uNearestTex", textures[1 - into]);
		shader.safeGetUniform("uJump").set((float) jump);
		EntityMaskPostEffect.drawClipQuad(
				shader,
				() -> {
					GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffers[into]);
					GlStateManager._viewport(0, 0, width, height);
				},
				(float) left / width,
				(float) bottom / height,
				(float) right / width,
				(float) top / height);
	}

	private void resize(int fieldWidth, int fieldHeight) {
		if (width == fieldWidth && height == fieldHeight) {
			return;
		}
		release();
		PostFxGl.saving(() -> {
			for (int i = 0; i < 2; i++) {
				textures[i] = PostFxGl.texture2d(GL30.GL_RG16, GL30.GL_RG, GL11.GL_UNSIGNED_SHORT,
						fieldWidth, fieldHeight, false, 1);
				framebuffers[i] = PostFxGl.framebuffer(textures[i]);
			}
		});
		width = fieldWidth;
		height = fieldHeight;
	}

	void release() {
		for (int i = 0; i < 2; i++) {
			if (framebuffers[i] != 0) {
				GlStateManager._glDeleteFramebuffers(framebuffers[i]);
				framebuffers[i] = 0;
			}
			if (textures[i] != 0) {
				GlStateManager._deleteTexture(textures[i]);
				textures[i] = 0;
			}
		}
		width = 0;
		height = 0;
	}
}
