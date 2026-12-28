package rotp.core.client.postfx;

import static org.lwjgl.opengl.GL33C.*;

import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.cosmos.CosmosCompositeHooks;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.core.JojoMod;

/**
 * One shared pair of copies of the scene's depth per frame, for add-on passes drawn over the final image (a shader pack's
 * composites leave no depth there): A holds the opaque scene ({@code AFTER_BLOCK_ENTITIES}); B adds translucent surfaces
 * and the hand (the pre-composite hook under a pack, {@code AFTER_LEVEL} without one). Both are R32F raw window depth,
 * written by a program of our own with the GL state put back, so Iris's framebuffers and Minecraft's state cache are
 * untouched. Copies are taken only in a frame some consumer asked for; the targets go after 10 s unasked. Render thread.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SceneDepth {
	static final long IDLE_NANOS = 10_000_000_000L;
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final ResourceLocation HOOK = ResourceLocation.fromNamespaceAndPath(JojoMod.MOD_ID, "scene_depth");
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
	private static final String RESTORE = "#version 330 core\n"
			+ "uniform sampler2D Layers[4];\n"
			+ "void main() {\n"
			+ "    ivec2 p = ivec2(gl_FragCoord.xy);\n"
			+ "    gl_FragDepth = min(min(texelFetch(Layers[0], p, 0).r, texelFetch(Layers[1], p, 0).r),\n"
			+ "                       min(texelFetch(Layers[2], p, 0).r, texelFetch(Layers[3], p, 0).r));\n"
			+ "}\n";
	private static final Plan PLAN = new Plan();
	private static volatile boolean requestPending;
	private static boolean failed;
	private static int textureA;
	private static int textureB;
	private static int fboA;
	private static int fboB;
	private static int program;
	private static int restoreProgram;
	private static boolean restoreFailed;
	private static boolean mainDepthRestored;
	private static int vao;
	private static float extentX = 1.0F;
	private static float extentY = 1.0F;

	private SceneDepth() {}

	/**
	 * Asks for both copies in the coming frame: call at frame start ({@code RenderFrameEvent.Pre} above
	 * {@link EventPriority#LOWEST}) or at any point of the frame before.
	 */
	public static void request() {
		requestPending = true;
	}

	/** Call just before a pass that tests against the main depth at AFTER_LEVEL. The first such pass under
	 * Fabulous replaces the fullscreen composite's depth. Later passes keep the depth written by earlier ones. */
	public static void restoreMainDepth() {
		if (restoreFailed || mainDepthRestored || !Minecraft.useShaderTransparency() || ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
			return;
		}
		RenderSystem.assertOnRenderThread();
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		int[] layers = finished(main);
		if (main.getDepthTextureId() <= 0 || layers[0] == main.getDepthTextureId()) {
			return;
		}
		try (var saved = new PostFxGl.Saved()) {
			if (restoreProgram == 0) {
				restoreProgram = link(RESTORE, "Layers[0]", 0, 1, 2, 3);
			}
			glBindFramebuffer(GL_DRAW_FRAMEBUFFER, main.frameBufferId);
			glViewport(0, 0, main.width, main.height);
			glDisable(GL_CULL_FACE);
			glDisable(GL_SCISSOR_TEST);
			glDisable(GL_STENCIL_TEST);
			glColorMask(false, false, false, false);
			glEnable(GL_DEPTH_TEST);
			glDepthFunc(GL_ALWAYS);
			glDepthMask(true);
			glUseProgram(restoreProgram);
			glBindVertexArray(vao);
			// Repeating the translucent layer leaves the minimum unchanged when a layer is absent.
			for (int i = 0; i < 4; i++) {
				PostFxGl.bind(i, GL_TEXTURE_2D, layers[i < layers.length ? i : 0]);
			}
			glDrawArrays(GL_TRIANGLES, 0, 3);
			mainDepthRestored = true;
		}
		catch (RuntimeException | LinkageError failure) {
			restoreFailed = true;
			LOGGER.warn("Scene depth restore failed; keeping the composite depth until the next resource reload.", failure);
		}
	}

	/** This frame's opaque-scene depth (R32F texture), or 0 when none was taken. */
	public static int depthA() {
		return !failed && PLAN.hasA() ? textureA : 0;
	}

	/** This frame's depth with translucent surfaces and the hand (R32F texture), or 0 when none was taken. */
	public static int depthB() {
		return !failed && PLAN.hasB() ? textureB : 0;
	}

	/** The copies' size: the main target's at frame start. */
	public static int width() {
		return PLAN.width();
	}

	public static int height() {
		return PLAN.height();
	}

	/** The filled part of the copies on each axis (an upscaler renders into a corner), 1 without one. */
	public static float extentX() {
		return extentX;
	}

	public static float extentY() {
		return extentY;
	}

	@SubscribeEvent
	public static void onClientSetup(FMLClientSetupEvent event) {
		CosmosCompositeHooks.register(HOOK, SceneDepth::beforeComposites);
	}

	@SubscribeEvent
	public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
		event.registerReloadListener((ResourceManagerReloadListener) resources -> reload());
	}

	/** A resource reload (F3+T, a pack change): the copies start again from nothing, after a failure too. */
	private static void reload() {
		try {
			PostFxGl.saving(SceneDepth::release);
		}
		catch (RuntimeException | LinkageError ignored) {
			// the objects go with the context
		}
		PLAN.reset();
		requestPending = false;
		failed = false;
		restoreFailed = false;
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onFrameStart(RenderFrameEvent.Pre event) {
		mainDepthRestored = false;
		boolean request = requestPending;
		requestPending = false;
		if (failed) {
			return;
		}
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		Plan.Targets targets = PLAN.beginFrame(request, main.width, main.height, System.nanoTime());
		if (targets == Plan.Targets.NONE || targets == Plan.Targets.KEEP) {
			return;
		}
		try {
			PostFxGl.saving(() -> {
				release();
				if (targets == Plan.Targets.MAKE || targets == Plan.Targets.REMAKE) {
					make(PLAN.width(), PLAN.height());
				}
			});
		}
		catch (RuntimeException | LinkageError failure) {
			fail("making its targets", failure);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onOpaqueScene(RenderLevelStageEvent event) {
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
			copyIfDue(Plan.Stage.OPAQUE);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLevelEnd(RenderLevelStageEvent event) {
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
			copyIfDue(Plan.Stage.AFTER_LEVEL);
		}
	}

	private static void beforeComposites() {
		copyIfDue(Plan.Stage.BEFORE_COMPOSITES);
	}

	private static void copyIfDue(Plan.Stage stage) {
		boolean pack = ClientRenderCompatibility.snapshot().irisShaderPackInUse();
		if (failed || !PLAN.due(stage, pack) || ClientRenderCompatibility.isIrisShadowPass()) {
			return;
		}
		RenderSystem.assertOnRenderThread();
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		if (main.width != PLAN.width() || main.height != PLAN.height() || main.getDepthTextureId() <= 0) {
			return;
		}
		try {
			int[] scaled = CosmosRenderExtent.scaledOrNull(main.width, main.height);
			extentX = scaled == null ? 1.0F : scaled[0] / (float) main.width;
			extentY = scaled == null ? 1.0F : scaled[1] / (float) main.height;
			int[] depths = stage == Plan.Stage.AFTER_LEVEL && !pack ? finished(main) : new int[] {main.getDepthTextureId()};
			copy(depths, stage == Plan.Stage.OPAQUE ? fboA : fboB, main.width, main.height);
			PLAN.taken(stage);
		}
		catch (RuntimeException | LinkageError failure) {
			fail("copying the depth", failure);
		}
	}

	/**
	 * The depth textures whose nearest is the depth of a level drawn to its end without a pack: the main target's, but with
	 * "Fabulous!" graphics those of the game's layers. There the game has put the layers together by a picture over the whole
	 * screen, and the main target holds that picture's own depth, nearer than everything. The layers keep theirs, the
	 * translucent one on top of the opaque scene's: together what the main target holds with "Fancy" graphics, where the
	 * weather leaves no depth either.
	 */
	private static int[] finished(RenderTarget main) {
		Minecraft minecraft = Minecraft.getInstance();
		LevelRenderer level = minecraft.levelRenderer;
		RenderTarget translucent = level.getTranslucentTarget();
		if (!Minecraft.useShaderTransparency() || !fits(translucent, main)) {
			return new int[] {main.getDepthTextureId()};
		}
		// without clouds the game leaves an old picture of them in their layer
		RenderTarget clouds = minecraft.options.getCloudsType() == CloudStatus.OFF ? null : level.getCloudsTarget();
		return Stream.of(translucent, level.getItemEntityTarget(), level.getParticlesTarget(), clouds)
				.filter(layer -> fits(layer, main)).mapToInt(RenderTarget::getDepthTextureId).toArray();
	}

	private static boolean fits(@Nullable RenderTarget layer, RenderTarget main) {
		return layer != null && layer.width == main.width && layer.height == main.height && layer.getDepthTextureId() > 0;
	}

	private static void fail(String what, Throwable failure) {
		failed = true;
		LOGGER.warn("Scene depth copies: {} failed; passes that read them run without depth from now on.", what, failure);
		try {
			PostFxGl.saving(SceneDepth::release);
		}
		catch (RuntimeException | LinkageError ignored) {
			// the context is unusable; the objects go with it
		}
	}

	private static void make(int width, int height) {
		if (program == 0) {
			build();
		}
		textureA = PostFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, width, height, false, 1);
		textureB = PostFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, width, height, false, 1);
		fboA = PostFxGl.framebuffer(textureA);
		fboB = PostFxGl.framebuffer(textureB);
	}

	private static void release() {
		PostFxGl.deleteFramebuffer(fboA);
		PostFxGl.deleteFramebuffer(fboB);
		PostFxGl.deleteTexture(textureA);
		PostFxGl.deleteTexture(textureB);
		textureA = textureB = fboA = fboB = 0;
	}

	/**
	 * Copies the nearest of {@code depthTextures} into the R32F colour target of {@code fbo}, saving only the state this
	 * draw touches: of the per-buffer blend and mask, draw buffer 0's, the only one it writes. The blend equation, which GL
	 * 3.3 keeps for all of them together, is touched for more than one texture only, so never under a pack.
	 */
	private static void copy(int[] depthTextures, int fbo, int width, int height) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			var viewport = stack.mallocInt(4);
			glGetIntegerv(GL_VIEWPORT, viewport);
			var colorMask = stack.malloc(4);
			glGetBooleani_v(GL_COLOR_WRITEMASK, 0, colorMask);
			int drawFbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
			int readFbo = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
			int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
			int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
			int oldActive = glGetInteger(GL_ACTIVE_TEXTURE);
			glActiveTexture(GL_TEXTURE0);
			int oldTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
			int oldSampler = glGetInteger(GL_SAMPLER_BINDING);
			boolean blend = glIsEnabledi(GL_BLEND, 0);
			boolean depthTest = glIsEnabled(GL_DEPTH_TEST);
			boolean cull = glIsEnabled(GL_CULL_FACE);
			boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
			boolean stencil = glIsEnabled(GL_STENCIL_TEST);
			boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
			int equationRgb = glGetInteger(GL_BLEND_EQUATION_RGB);
			int equationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
			try {
				glBindFramebuffer(GL_FRAMEBUFFER, fbo);
				glViewport(0, 0, width, height);
				glDisablei(GL_BLEND, 0);
				glDisable(GL_DEPTH_TEST);
				glDisable(GL_CULL_FACE);
				glDisable(GL_SCISSOR_TEST);
				glDisable(GL_STENCIL_TEST);
				glDepthMask(false);
				glColorMaski(0, true, true, true, true);
				glUseProgram(program);
				glBindVertexArray(vao);
				glBindSampler(0, 0);
				for (int i = 0; i < depthTextures.length; i++) {
					if (i == 1) {
						glEnablei(GL_BLEND, 0);
						glBlendEquation(GL_MIN);
					}
					glBindTexture(GL_TEXTURE_2D, depthTextures[i]);
					glDrawArrays(GL_TRIANGLES, 0, 3);
				}
			}
			finally {
				if (depthTextures.length > 1) {
					glBlendEquationSeparate(equationRgb, equationAlpha);
				}
				glBindTexture(GL_TEXTURE_2D, oldTexture);
				glBindSampler(0, oldSampler);
				glActiveTexture(oldActive);
				glBindVertexArray(oldVao);
				glUseProgram(oldProgram);
				glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFbo);
				glBindFramebuffer(GL_READ_FRAMEBUFFER, readFbo);
				glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
				glColorMaski(0, colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0);
				glDepthMask(depthMask);
				if (blend) {
					glEnablei(GL_BLEND, 0);
				}
				else {
					glDisablei(GL_BLEND, 0);
				}
				PostFxGl.toggle(GL_DEPTH_TEST, depthTest);
				PostFxGl.toggle(GL_CULL_FACE, cull);
				PostFxGl.toggle(GL_SCISSOR_TEST, scissor);
				PostFxGl.toggle(GL_STENCIL_TEST, stencil);
			}
		}
	}

	private static void build() {
		program = link(FRAGMENT, "Src", 0);
	}

	private static int link(String fragment, String sampler, int... units) {
		int vs = shader(GL_VERTEX_SHADER, VERTEX);
		int fs = 0, p = 0;
		try {
			fs = shader(GL_FRAGMENT_SHADER, fragment);
			p = glCreateProgram();
			glAttachShader(p, vs);
			glAttachShader(p, fs);
			glLinkProgram(p);
			if (glGetProgrami(p, GL_LINK_STATUS) != GL_TRUE) {
				throw new IllegalStateException("depth copy program: " + glGetProgramInfoLog(p));
			}
			if (vao == 0) vao = glGenVertexArrays();
			glUseProgram(p);
			glUniform1iv(glGetUniformLocation(p, sampler), units);
			return p;
		}
		catch (RuntimeException | LinkageError failure) {
			if (p != 0) glDeleteProgram(p);
			throw failure;
		}
		finally {
			glDeleteShader(vs);
			if (fs != 0) glDeleteShader(fs);
		}
	}

	private static int shader(int type, String source) {
		int s = glCreateShader(type);
		try {
			glShaderSource(s, source);
			glCompileShader(s);
			if (glGetShaderi(s, GL_COMPILE_STATUS) != GL_TRUE) {
				throw new IllegalStateException("depth copy shader: " + glGetShaderInfoLog(s));
			}
			return s;
		}
		catch (RuntimeException | LinkageError failure) {
			glDeleteShader(s);
			throw failure;
		}
	}

	/**
	 * What is due when, with no GL: a frame asks or not at its start; the targets are made on the first ask, remade on a
	 * size change, kept while asked within {@link SceneDepth#IDLE_NANOS} and released after.
	 */
	public static final class Plan {
		public enum Stage {
			/** {@code AFTER_BLOCK_ENTITIES}: copy A. */
			OPAQUE,
			/** The pre-composite hook under a pack: copy B. */
			BEFORE_COMPOSITES,
			/** {@code AFTER_LEVEL}: copy B without a pack, or when the hook did not take it. */
			AFTER_LEVEL
		}

		public enum Targets {
			NONE, MAKE, KEEP, REMAKE, RELEASE
		}

		private boolean requested;
		private boolean made;
		private boolean takenA;
		private boolean takenB;
		private int width;
		private int height;
		private long lastRequest;

		public Targets beginFrame(boolean request, int frameWidth, int frameHeight, long now) {
			requested = request;
			takenA = false;
			takenB = false;
			if (request) {
				lastRequest = now;
				boolean resized = frameWidth != width || frameHeight != height;
				width = frameWidth;
				height = frameHeight;
				if (!made) {
					made = true;
					return Targets.MAKE;
				}
				return resized ? Targets.REMAKE : Targets.KEEP;
			}
			if (made && now - lastRequest >= IDLE_NANOS) {
				made = false;
				return Targets.RELEASE;
			}
			return made ? Targets.KEEP : Targets.NONE;
		}

		public boolean due(Stage stage, boolean pack) {
			if (!requested || !made) {
				return false;
			}
			return switch (stage) {
				case OPAQUE -> !takenA;
				case BEFORE_COMPOSITES -> pack && !takenB;
				case AFTER_LEVEL -> !takenB;
			};
		}

		/** Nothing made and nothing asked, as at the start: for targets released outside the plan. */
		public void reset() {
			requested = false;
			made = false;
			takenA = false;
			takenB = false;
			width = 0;
			height = 0;
			lastRequest = 0L;
		}

		public void taken(Stage stage) {
			if (stage == Stage.OPAQUE) {
				takenA = true;
			}
			else {
				takenB = true;
			}
		}

		public boolean hasA() {
			return takenA;
		}

		public boolean hasB() {
			return takenB;
		}

		public boolean made() {
			return made;
		}

		public int width() {
			return width;
		}

		public int height() {
			return height;
		}
	}
}
