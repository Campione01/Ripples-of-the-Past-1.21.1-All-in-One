package rotp.core.subsystems.soul.client.real;

import static org.lwjgl.opengl.GL33C.*;

import java.util.Arrays;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;

import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;
import rotp.core.subsystems.soul.SoulRealLook;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * One frame of the realistic soul clouds, over the frame the game hands over (the bound framebuffer and viewport at the
 * end of the level's drawing; under a shader pack, the pack's final image): the frame copied; the souls' shape grid and
 * light grid baked; the volume marched at a fraction of the frame's size; the time blend; the bloom; the composite back
 * into the frame, its alpha kept. The caller saves and puts back the GL state. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class SoulRealPass {
	private static final double GOLDEN = 0.6180339887498949;
	// each bloom level's Gaussian, in frame heights
	private static final float[] BLOOM_SIGMA = {0.004F, 0.013F, 0.04F};
	/** How far the bloom spreads a soul's light beyond it, in frame heights: three of its widest level's sigma. */
	static final float BLOOM_REACH = 3.0F * BLOOM_SIGMA[BLOOM_SIGMA.length - 1];
	// texture units: the depth copies, the noise, the blue noise, the pass's own inputs, the peak table and the grids
	private static final int DEPTH_A = 0;
	private static final int DEPTH_B = 1;
	private static final int NOISE = 2;
	private static final int BLUE = 3;
	private static final int PEAKS = 11;
	private static final int SHAPE = 12;
	private static final int LIGHT = 13;

	private SoulRealPass() {}

	/**
	 * What one frame needs.
	 *
	 * @param fbo          the framebuffer the frame is in, and its viewport (x, y, width, height)
	 * @param invViewProj  the inverse of this frame's camera-relative view-projection
	 * @param prevViewProj the last frame's view-projection, for the time blend
	 * @param camDelta     how far the camera moved since the last frame
	 * @param pixelAngle   one frame pixel at one block
	 * @param souls        SoulRealLook.pack's values, {@link SoulRealLook#STRIDE} a soul
	 * @param depthA       the opaque scene's depth copy (SceneDepth); depthB the one with translucent surfaces and hand
	 * @param frame        a frame counter for the jitter
	 * @param history      whether the last frame's result may be blended in
	 */
	record Frame(int fbo, int x, int y, int width, int height, Matrix4f invViewProj,
			Matrix4f prevViewProj, Vector3f camDelta, float pixelAngle, float[] souls, int count, int depthA, int depthB,
			float extentX, float extentY, int frame, boolean history) {}

	/** Draws the frame; the current pair of the time blend flips. Returns the pair now current. */
	static int draw(SoulRealGpu gpu, Frame f, int current) {
		glBindVertexArray(gpu.vao);
		PostFxGl.blend(PostFxGl.Blend.NONE);

		// the frame's copy, from the attachment the composite will write: the composite reads it while it writes the frame
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, f.fbo());
		int[] frameBuffers = drawBuffers();
		int target = frameBuffers[0];
		if (target == GL_NONE) {
			throw new IllegalStateException("the frame's framebuffer " + f.fbo() + " writes no colour");
		}
		glBindFramebuffer(GL_READ_FRAMEBUFFER, f.fbo());
		int readBuffer = glGetInteger(GL_READ_BUFFER);
		if (readBuffer != target) {
			glReadBuffer(target);
		}
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, gpu.copyFbo);
		glBlitFramebuffer(f.x(), f.y(), f.x() + f.width(), f.y() + f.height(), 0, 0, f.width(), f.height(),
				GL_COLOR_BUFFER_BIT, GL_NEAREST);
		if (readBuffer != target) {
			glReadBuffer(readBuffer);
		}

		// the grids: the shape, then the far shadows through it (a grid is never bound while it is drawn)
		glViewport(0, 0, SoulRealLook.GRID_ATLAS_WIDTH, SoulRealLook.GRID_SOUL_ROWS * f.count());
		glBindFramebuffer(GL_FRAMEBUFFER, gpu.shapeFbo);
		PostFxProgram p = shared(gpu, gpu.program("shape"), f);
		PostFxGl.bind(SHAPE, GL_TEXTURE_2D, 0);
		triangle();
		glBindFramebuffer(GL_FRAMEBUFFER, gpu.lightFbo);
		p = shared(gpu, gpu.program("light"), f);
		PostFxGl.bind(LIGHT, GL_TEXTURE_2D, 0);
		triangle();

		// the march, cleared to nothing, no air light, no front and no surface
		glBindFramebuffer(GL_FRAMEBUFFER, gpu.marchFbo);
		glViewport(0, 0, gpu.volumeWidth, gpu.volumeHeight);
		clear(0, 0.0F, 0.0F, 0.0F, 0.0F);
		clear(1, 0.0F, 0.0F, 0.0F, 1.0E4F);
		clear(2, 1.0E4F, 0.0F, 0.0F, 0.0F);
		p = shared(gpu, gpu.program("volume"), f);
		p.set("VolScale", gpu.divisor).sampler("Blue", BLUE, GL_TEXTURE_2D, gpu.blue);
		p.set("Jitter", (float) (GOLDEN * f.frame() % 1.0), (float) (GOLDEN * (f.frame() + 7L) % 1.0));
		triangle();

		// the time blend into the other pair
		int previous = current;
		int now = 1 - current;
		glBindFramebuffer(GL_FRAMEBUFFER, gpu.blendFbo[now]);
		p = shared(gpu, gpu.program("resolve"), f);
		p.sampler("CurLight", 4, GL_TEXTURE_2D, gpu.march[0]).sampler("CurAir", 5, GL_TEXTURE_2D, gpu.march[1]);
		p.sampler("CurStop", 6, GL_TEXTURE_2D, gpu.march[2]);
		p.sampler("HistLight", 7, GL_TEXTURE_2D, gpu.blend[previous][0]);
		p.sampler("HistAir", 8, GL_TEXTURE_2D, gpu.blend[previous][1]);
		p.set("PrevViewProj", f.prevViewProj()).set("CamDelta", f.camDelta().x, f.camDelta().y, f.camDelta().z);
		p.set("HistoryWeight", f.history() ? SoulRealLook.HISTORY_WEIGHT : 0.0F);
		p.set("VolScale", gpu.divisor).set("VolSize", gpu.volumeWidth, gpu.volumeHeight);
		triangle();
		int[] blended = gpu.blend[now];

		// the bloom: its source at a quarter, two halvings, a Gaussian across and down at each level
		glBindFramebuffer(GL_FRAMEBUFFER, gpu.bloomFbo[0][0]);
		glViewport(0, 0, gpu.bloomSize[0][0], gpu.bloomSize[0][1]);
		p = shared(gpu, gpu.program("prefilter"), f);
		p.sampler("VolLight", 4, GL_TEXTURE_2D, blended[0]).sampler("VolAir", 5, GL_TEXTURE_2D, blended[1]);
		p.set("VolSpan", gpu.volumeWidth * gpu.divisor, gpu.volumeHeight * gpu.divisor);
		triangle();
		PostFxProgram blur = gpu.program("blur");
		blur.use();
		for (int l = 1; l < SoulRealGpu.BLOOM_LEVELS; l++) {
			glBindFramebuffer(GL_FRAMEBUFFER, gpu.bloomFbo[l][0]);
			glViewport(0, 0, gpu.bloomSize[l][0], gpu.bloomSize[l][1]);
			blur.sampler("Src", 0, GL_TEXTURE_2D, gpu.bloom[l - 1][0])
					.set("SrcSize", gpu.bloomSize[l - 1][0], gpu.bloomSize[l - 1][1]).setInt("Mode", 1);
			triangle();
		}
		for (int l = 0; l < SoulRealGpu.BLOOM_LEVELS; l++) {
			glViewport(0, 0, gpu.bloomSize[l][0], gpu.bloomSize[l][1]);
			float sigma = BLOOM_SIGMA[l] * f.height() / (4 << l);
			for (int pass = 0; pass < 2; pass++) {
				glBindFramebuffer(GL_FRAMEBUFFER, gpu.bloomFbo[l][1 - pass]);
				blur.sampler("Src", 0, GL_TEXTURE_2D, gpu.bloom[l][pass])
						.set("SrcSize", gpu.bloomSize[l][0], gpu.bloomSize[l][1]).setInt("Mode", 0)
						.set("Direction", pass == 0 ? 1.0F : 0.0F, pass == 0 ? 0.0F : 1.0F).set("Sigma", sigma);
				triangle();
			}
		}

		// the composite into the frame, its alpha kept; pixels with nothing are discarded. A framebuffer that writes more
		// than one attachment gets only its first for this draw (the others would take undefined values)
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, f.fbo());
		boolean narrowed = f.fbo() != 0 && Arrays.stream(frameBuffers).filter(b -> b != GL_NONE).count() > 1;
		if (narrowed) {
			glDrawBuffers(new int[] {target});
		}
		try {
			glViewport(f.x(), f.y(), f.width(), f.height());
			glColorMask(true, true, true, false);
			p = shared(gpu, gpu.program("composite"), f);
			p.sampler("Scene", 4, GL_TEXTURE_2D, gpu.copy).sampler("VolLight", 5, GL_TEXTURE_2D, blended[0]);
			p.sampler("VolAir", 6, GL_TEXTURE_2D, blended[1]).sampler("VolStop", 7, GL_TEXTURE_2D, gpu.march[2]);
			p.set("VolSize", gpu.volumeWidth, gpu.volumeHeight).set("VolScale", gpu.divisor).set("Origin", f.x(), f.y());
			for (int l = 0; l < SoulRealGpu.BLOOM_LEVELS; l++) {
				p.sampler("Bloom" + l, 8 + l, GL_TEXTURE_2D, gpu.bloom[l][0]);
				p.set("BloomSpan" + l, gpu.bloomSize[l][0] * (4 << l), gpu.bloomSize[l][1] * (4 << l));
			}
			triangle();
		}
		finally {
			if (narrowed) {
				glDrawBuffers(frameBuffers);
			}
		}
		return now;
	}

	/** The bound draw framebuffer's draw buffers, the first eight at most. */
	private static int[] drawBuffers() {
		int[] buffers = new int[Math.max(1, Math.min(8, glGetInteger(GL_MAX_DRAW_BUFFERS)))];
		for (int i = 0; i < buffers.length; i++) {
			buffers[i] = glGetInteger(GL_DRAW_BUFFER0 + i);
		}
		return buffers;
	}

	/** Uses {@code p} with the inputs every program of the pass shares. */
	private static PostFxProgram shared(SoulRealGpu gpu, PostFxProgram p, Frame f) {
		p.use();
		p.set("InvViewProj", f.invViewProj()).set("FrameSize", f.width(), f.height())
				.set("DepthExtent", f.extentX(), f.extentY()).set("PixelAngle", f.pixelAngle())
				.setVec4Array("Soul", f.souls(), f.souls().length / 4).setInt("Souls", f.count());
		p.sampler("DepthA", DEPTH_A, GL_TEXTURE_2D, f.depthA()).sampler("DepthB", DEPTH_B, GL_TEXTURE_2D, f.depthB());
		p.sampler("Noise", NOISE, GL_TEXTURE_3D, gpu.noise).set("ErosionMean", gpu.erosionMean);
		p.sampler("Peaks", PEAKS, GL_TEXTURE_2D, gpu.peaks).sampler("Shape", SHAPE, GL_TEXTURE_2D, gpu.shape);
		p.sampler("Light", LIGHT, GL_TEXTURE_2D, gpu.light);
		return p;
	}

	private static void clear(int buffer, float r, float g, float b, float a) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			glClearBufferfv(GL_COLOR, buffer, stack.floats(r, g, b, a));
		}
	}

	private static void triangle() {
		glDrawArrays(GL_TRIANGLES, 0, 3);
	}
}
