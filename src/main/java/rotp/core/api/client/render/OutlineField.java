package rotp.core.api.client.render;

import java.util.Objects;

import javax.annotation.Nullable;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.shader.ModShaders;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;

import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * For every texel round a mask, the mask's pixel nearest to it: by jump flooding (Rong and Tan, 2006), a handful of passes
 * whose number grows with the logarithm of the distance, where looking along rays costs hundreds of reads a texel.
 * Render thread, with the drawing state kept by the caller.
 *
 * <p>Many bodies make well over a hundred passes a frame, so a pass changes only what differs from the one before. It does
 * not go through {@link ShaderInstance#apply}, which asks the driver for every sampler's place each time and so waits for
 * the driver's own thread.</p>
 */
@OnlyIn(Dist.CLIENT)
final class OutlineField {
	/**
	 * What a pass costs besides its reads, in reads: the processor's calls and the graphics chip's wait for the pass before.
	 * Reckoned from the frame times of 2026-12-29 (1920 x 1080, laptop graphics), not measured by itself.
	 */
	static final int PASS_COSTS_READS = 500_000;
	private static final int READS_PER_PASS = 9;
	private static final int MASK_UNIT = 0;
	private static final int NEAREST_UNIT = 1;

	/** Whether each texel looks at the pixels under what it has found once more; without it that is a texel's diagonal off at most. */
	private final boolean exact;
	private final int[] textures = new int[2];
	private final int[] framebuffers = new int[2];
	/** Holds nothing: the core profile draws only with a vertex array bound. */
	private int vertexArray;
	private int width;
	private int height;
	/** The program that knows its texture units; another one after every resource reload. */
	@Nullable private ShaderInstance prepared;

	OutlineField(boolean exact) {
		this.exact = exact;
	}

	static boolean ready() {
		return ModShaders.maskOutline() != null;
	}

	/** Whether {@link #find} is less work than a shader that reads {@code readsOtherwise} times at each texel of the part. */
	static boolean pays(int fieldWidth, int fieldHeight, EntityMaskPostEffect.ScreenRect part, int reachTexels, int readsOtherwise) {
		int passes = 1 + jumps(reachTexels).length;
		double texels = (double) (part.maxU() - part.minU()) * fieldWidth * (part.maxV() - part.minV()) * fieldHeight;
		return texels * (readsOtherwise - READS_PER_PASS * passes) > (double) PASS_COSTS_READS * passes;
	}

	/**
	 * @param part        what is wanted of the screen; everything of the mask that counts lies in it
	 * @param reachTexels how far from the mask a texel still needs its answer
	 * @param trailX      with {@code trailY}, what {@link EntityMaskCompositeContext#findOutline(float, float)} is given; 0, 0
	 *                    for the plain distance
	 * @return the texture that holds it: a pixel's index + 1 in red and green, 16 bits each, 0 where there is none. Good
	 *         until the next call.
	 */
	int find(RenderTarget mask, int fieldWidth, int fieldHeight, EntityMaskPostEffect.ScreenRect part, int reachTexels,
			float trailX, float trailY) {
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
		Uniform jump = uniform(shader, "uJump");
		int found = 0;
		// The next immediate draw binds its own vertex array again.
		BufferUploader.invalidate();
		GlStateManager._glBindVertexArray(vertexArray);
		GlStateManager._glUseProgram(shader.getId());
		try {
			if (prepared != shader) {
				Uniform.uploadInteger(Uniform.glGetUniformLocation(shader.getId(), "uMaskTex"), MASK_UNIT);
				Uniform.uploadInteger(Uniform.glGetUniformLocation(shader.getId(), "uNearestTex"), NEAREST_UNIT);
				prepared = shader;
			}
			Uniform maskSize = uniform(shader, "uMaskSize");
			maskSize.set((float) mask.viewWidth, (float) mask.viewHeight);
			maskSize.upload();
			Uniform fieldSize = uniform(shader, "uFieldSize");
			fieldSize.set((float) width, (float) height);
			fieldSize.upload();
			Uniform drawnPart = uniform(shader, "uPart");
			drawnPart.set((float) left, (float) bottom, (float) right, (float) top);
			drawnPart.upload();
			Uniform trail = uniform(shader, "uTrail");
			trail.set(trailX, trailY);
			trail.upload();
			GlStateManager._viewport(left, bottom, right - left, top - bottom);
			GlStateManager._activeTexture(GL13.GL_TEXTURE0 + MASK_UNIT);
			GlStateManager._bindTexture(mask.getColorTextureId());
			GlStateManager._activeTexture(GL13.GL_TEXTURE0 + NEAREST_UNIT);

			pass(jump, 0, found);
			for (int distance : jumps(reachTexels)) {
				found = 1 - found;
				pass(jump, exact ? distance : -distance, found);
			}
		}
		finally {
			GlStateManager._activeTexture(GL13.GL_TEXTURE0 + NEAREST_UNIT);
			GlStateManager._bindTexture(0);
			GlStateManager._activeTexture(GL13.GL_TEXTURE0);
			GlStateManager._glUseProgram(0);
			GlStateManager._glBindVertexArray(0);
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

	private void pass(Uniform jump, int distance, int into) {
		jump.set((float) distance);
		jump.upload();
		// Never the texture that is drawn into, also not for the first step, which reads the mask alone.
		GlStateManager._bindTexture(textures[1 - into]);
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffers[into]);
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
	}

	private static Uniform uniform(ShaderInstance shader, String name) {
		return Objects.requireNonNull(shader.getUniform(name), name);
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
		vertexArray = GlStateManager._glGenVertexArrays();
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
		if (vertexArray != 0) {
			GlStateManager._glDeleteVertexArrays(vertexArray);
			vertexArray = 0;
		}
		width = 0;
		height = 0;
	}
}
