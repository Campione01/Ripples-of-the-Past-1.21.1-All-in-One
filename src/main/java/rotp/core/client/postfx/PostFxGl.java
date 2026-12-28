package rotp.core.client.postfx;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;

import javax.annotation.Nullable;

import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL40C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Raw GL for an add-on's own pass drawn over the final image (after a shader pack's composites): every step saves the
 * state it may touch and puts it back exactly, so Minecraft's state cache, Iris and anything drawn later see the GL as
 * they left it; plus the texture, framebuffer and blend helpers such a pass needs, with nothing above GL 3.3 core but
 * the per-buffer blend function, kept where the GL has it. No Minecraft class is used here. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class PostFxGl {
	/** Texture units a pass may use; each one's bindings are saved. */
	public static final int UNITS = 16;

	private PostFxGl() {}

	/**
	 * What a step finds: framebuffers, viewport, tests, masks, blend, program, vertex state, texture units, unpacking. The
	 * blend switch and the colour mask are kept for each draw buffer, and the blend function and equation too where the GL
	 * sets them per buffer (4.0, or ARB_draw_buffers_blend): a shader pack's passes may leave them differing.
	 */
	public static final class Saved implements AutoCloseable {
		private final int drawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
		private final int readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
		private final int[] viewport = new int[4];
		private final int[] scissorBox = new int[4];
		private final int buffers = drawBuffers();
		private final boolean[] blends = new boolean[buffers];
		private final boolean[][] colorMasks = new boolean[buffers][4];
		@Nullable
		private final int[][] bufferBlends = perBufferBlend() ? new int[buffers][6] : null;
		private final boolean depthTest = glIsEnabled(GL_DEPTH_TEST);
		private final boolean cull = glIsEnabled(GL_CULL_FACE);
		private final boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
		private final boolean stencil = glIsEnabled(GL_STENCIL_TEST);
		private final boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
		private final int depthFunc = glGetInteger(GL_DEPTH_FUNC);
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
		private final int packBuffer = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);

		public Saved() {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				var v = stack.mallocInt(4);
				glGetIntegerv(GL_VIEWPORT, v);
				v.get(viewport);
				var s = stack.mallocInt(4);
				glGetIntegerv(GL_SCISSOR_BOX, s);
				s.get(scissorBox);
				ByteBuffer m = stack.malloc(4);
				for (int b = 0; b < buffers; b++) {
					blends[b] = glIsEnabledi(GL_BLEND, b);
					glGetBooleani_v(GL_COLOR_WRITEMASK, b, m);
					for (int i = 0; i < 4; i++) {
						colorMasks[b][i] = m.get(i) != 0;
					}
					if (bufferBlends != null) {
						bufferBlends[b][0] = glGetIntegeri(GL_BLEND_SRC_RGB, b);
						bufferBlends[b][1] = glGetIntegeri(GL_BLEND_DST_RGB, b);
						bufferBlends[b][2] = glGetIntegeri(GL_BLEND_SRC_ALPHA, b);
						bufferBlends[b][3] = glGetIntegeri(GL_BLEND_DST_ALPHA, b);
						bufferBlends[b][4] = glGetIntegeri(GL_BLEND_EQUATION_RGB, b);
						bufferBlends[b][5] = glGetIntegeri(GL_BLEND_EQUATION_ALPHA, b);
					}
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
			glBlendFuncSeparate(blendFunc[0], blendFunc[1], blendFunc[2], blendFunc[3]);
			glBlendEquationSeparate(blendEquation[0], blendEquation[1]);
			// NVIDIA answers a plain read of GL_COLOR_WRITEMASK with the last glColorMask, whatever glColorMaski sets after it
			glColorMask(colorMasks[0][0], colorMasks[0][1], colorMasks[0][2], colorMasks[0][3]);
			for (int b = 0; b < buffers; b++) {
				if (blends[b]) {
					glEnablei(GL_BLEND, b);
				}
				else {
					glDisablei(GL_BLEND, b);
				}
				glColorMaski(b, colorMasks[b][0], colorMasks[b][1], colorMasks[b][2], colorMasks[b][3]);
				if (bufferBlends != null) {
					blendBuffer(b, bufferBlends[b]);
				}
			}
			toggle(GL_DEPTH_TEST, depthTest);
			toggle(GL_CULL_FACE, cull);
			toggle(GL_STENCIL_TEST, stencil);
			glDepthMask(depthMask);
			glDepthFunc(depthFunc);
			glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
			glBindBuffer(GL_PIXEL_PACK_BUFFER, packBuffer);
			glPixelStorei(GL_UNPACK_ALIGNMENT, unpack[0]);
			glPixelStorei(GL_UNPACK_ROW_LENGTH, unpack[1]);
			glPixelStorei(GL_UNPACK_SKIP_ROWS, unpack[2]);
			glPixelStorei(GL_UNPACK_SKIP_PIXELS, unpack[3]);
			glPixelStorei(GL_UNPACK_IMAGE_HEIGHT, unpack[4]);
			glPixelStorei(GL_UNPACK_SKIP_IMAGES, unpack[5]);
		}
	}

	private static int drawBuffers;

	private static int drawBuffers() {
		if (drawBuffers == 0) {
			drawBuffers = Math.max(1, glGetInteger(GL_MAX_DRAW_BUFFERS));
		}
		return drawBuffers;
	}

	private static boolean perBufferBlend() {
		GLCapabilities caps = GL.getCapabilities();
		return coreBufferBlend(caps) || caps.GL_ARB_draw_buffers_blend;
	}

	// asked by its entry points, not the version flag: whether a context is OpenGL 4.x is judged in CosmosGlSupport alone
	private static boolean coreBufferBlend(GLCapabilities caps) {
		return caps.glBlendFuncSeparatei != 0L && caps.glBlendEquationSeparatei != 0L;
	}

	// a buffer's blend function and equation: source and destination for colour and alpha, then the two equations
	private static void blendBuffer(int buffer, int[] state) {
		if (coreBufferBlend(GL.getCapabilities())) {
			GL40C.glBlendFuncSeparatei(buffer, state[0], state[1], state[2], state[3]);
			GL40C.glBlendEquationSeparatei(buffer, state[4], state[5]);
		}
		else {
			ARBDrawBuffersBlend.glBlendFuncSeparateiARB(buffer, state[0], state[1], state[2], state[3]);
			ARBDrawBuffersBlend.glBlendEquationSeparateiARB(buffer, state[4], state[5]);
		}
	}

	/** Runs a step with the GL state saved before and put back after, whatever happens. */
	public static void saving(Runnable step) {
		Saved saved = new Saved();
		try {
			step.run();
		}
		finally {
			saved.close();
		}
	}

	public static void toggle(int cap, boolean on) {
		if (on) {
			glEnable(cap);
		}
		else {
			glDisable(cap);
		}
	}

	/** The plain state a pass starts from: no depth, no stencil, no culling, no scissor, all colours written. */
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
	public enum Blend {
		NONE, ADD, OVER, MAX, MIN, MIX, SCREEN
	}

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
		}
	}

	/**
	 * An empty 2D texture of {@code levels} mip levels, clamped at its edges; made on unit 0 with no pixel unpack buffer
	 * bound (one bound would be read from), so call it with the state saved.
	 */
	public static int texture2d(int internal, int format, int type, int w, int h, boolean linear, int levels) {
		glActiveTexture(GL_TEXTURE0);
		glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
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

	/**
	 * A framebuffer over colour textures (attachment i = texture i; 0 entries leave a slot empty), read from its first
	 * attachment.
	 */
	public static int framebuffer(int... colours) {
		int id = glGenFramebuffers();
		glBindFramebuffer(GL_FRAMEBUFFER, id);
		int[] buffers = new int[colours.length];
		int read = GL_NONE;
		for (int i = 0; i < colours.length; i++) {
			if (colours[i] != 0) {
				glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D, colours[i], 0);
				buffers[i] = GL_COLOR_ATTACHMENT0 + i;
				if (read == GL_NONE) {
					read = buffers[i];
				}
			}
			else {
				buffers[i] = GL_NONE;
			}
		}
		glDrawBuffers(buffers);
		// a GL 3.3 without ES2 compatibility fails a framebuffer whose read buffer has nothing attached
		glReadBuffer(read);
		int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
		if (status != GL_FRAMEBUFFER_COMPLETE) {
			glDeleteFramebuffers(id);
			throw new IllegalStateException("framebuffer incomplete: 0x" + Integer.toHexString(status));
		}
		return id;
	}

	public static void deleteTexture(int id) {
		if (id != 0) {
			glDeleteTextures(id);
		}
	}

	public static void deleteFramebuffer(int id) {
		if (id != 0) {
			glDeleteFramebuffers(id);
		}
	}

	/** Binds a texture to a unit with no sampler object over it. */
	public static void bind(int unit, int target, int texture) {
		glActiveTexture(GL_TEXTURE0 + unit);
		glBindTexture(target, texture);
		glBindSampler(unit, 0);
	}

	/**
	 * A box (x0, y0, x1, y1) in frame pixels as a rectangle (x, y, w, h) of a target of size {@code w} x {@code h};
	 * null when it is empty.
	 */
	@Nullable
	public static int[] scaled(@Nullable int[] box, int frameW, int frameH, int w, int h) {
		if (box == null) {
			return null;
		}
		int x0 = Math.max(0, (int) Math.floor(box[0] * (double) w / frameW));
		int y0 = Math.max(0, (int) Math.floor(box[1] * (double) h / frameH));
		int x1 = Math.min(w, (int) Math.ceil(box[2] * (double) w / frameW));
		int y1 = Math.min(h, (int) Math.ceil(box[3] * (double) h / frameH));
		return x1 <= x0 || y1 <= y0 ? null : new int[] {x0, y0, x1 - x0, y1 - y0};
	}

	public static void scissor(@Nullable int[] rect) {
		if (rect == null) {
			glDisable(GL_SCISSOR_TEST);
		}
		else {
			glEnable(GL_SCISSOR_TEST);
			glScissor(rect[0], rect[1], rect[2], rect[3]);
		}
	}
}
