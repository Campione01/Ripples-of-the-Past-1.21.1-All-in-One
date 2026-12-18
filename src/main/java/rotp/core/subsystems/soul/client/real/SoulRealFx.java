package rotp.core.subsystems.soul.client.real;

import static org.lwjgl.opengl.GL33C.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.soul.SoulDescentStyles;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.SceneDepth;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.soul.SoulRealLook;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The realistic look of the golden ascension and the soul descent in the game (SoulRealLook): the souls that take it
 * (ascensions with the player's setting on REALISTIC, descents whose look is the realistic one, SoulDescentClient)
 * nearest the camera under an open sky that the camera sees (at most two, the camera's own first) are handed to one pass
 * over the finished frame (SoulRealPass), and their pixel clouds and light are not drawn; every other soul keeps them.
 * The frame's steps: at its start the souls in reach are found, the scene's depth copies asked for (SceneDepth) and the
 * targets sized; after the sky, with the frame's camera placed, the souls drawn are chosen (SoulRealClaims); at the
 * level's end, after a shader pack's final image, the pass is drawn into the framebuffer and viewport bound there, with
 * the GL state saved and put back. The programs are built and the noise baked (on a worker thread) the first time the
 * look is wanted after a resource reload: by the player's setting or by a source whose descents take it, so before
 * they come. Anything that fails sends every soul back to the pixel look until the next reload, logged as one line
 * (SoulRealState). Skipped in the Iris shadow pass and in the entity masks' capture pass. The pass's GPU time is read
 * back a few frames later (SoulRealTimer), steers its budget (SoulRealBudget), is shown on the F3 screen and is logged
 * as one line an episode (from the first soul drawn to two seconds without one).
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SoulRealFx {
	private static final Logger LOGGER = LogUtils.getLogger();
	static final long EPISODE_GAP_NANOS = 2_000_000_000L;
	static final long IDLE_NANOS = 10_000_000_000L;

	private record Noise(byte[] volume, short[] blue, float erosionMean) {}

	private static final SoulRealState STATE = new SoulRealState();
	private static final SoulRealBudget BUDGET = new SoulRealBudget();
	private static final SoulRealGpu GPU = new SoulRealGpu();
	private static final SoulRealTimer TIMER = new SoulRealTimer();
	private static final List<SoulRealSouls.Volume> CLAIMED = new ArrayList<>();
	// the souls in reach at frame start, until the frame's camera chooses among them
	private static final List<SoulRealClaims.Candidate<SoulRealSouls.Volume>> REACHED = new ArrayList<>();
	private static final SoulRealHistory HISTORY = new SoulRealHistory();
	private static final float[] SOULS = new float[SoulRealLook.STRIDE * SoulRealLook.MAX_VOLUMES];
	private static final Matrix4f PREV_VIEW_PROJ = new Matrix4f();
	@Nullable
	private static CompletableFuture<Noise> noise;
	private static Vec3 prevCamera = Vec3.ZERO;
	private static int frame;
	private static int claimedFrame = -1;
	private static int levelFrame = -1;
	private static int drawnFrame = -1;
	private static int current;
	private static boolean releaseTargets;
	private static long lastDrawNanos;
	// the size of the frame the pass last found bound, which the targets are made for at frame start
	private static int frameWidth;
	private static int frameHeight;
	// why the pass last skipped a frame it had souls for
	@Nullable
	private static String skipped;

	private SoulRealFx() {}

	/** The realistic pass draws this soul in the current frame, in place of its pixel look. */
	public static boolean claims(Object soul) {
		for (SoulRealSouls.Volume volume : CLAIMED) {
			if (volume.key() == soul) {
				return true;
			}
		}
		return false;
	}

	/** Built, its noise baked, nothing failed since the last reload: the souls handed to it now are drawn. */
	public static boolean ready() {
		return STATE.usable() && GPU.built() && GPU.hasTextures() && TIMER.made();
	}

	private static boolean ascensionsWanted() {
		return SoulDescentStyles.ownStyle() == SoulDescentStyles.Style.REALISTIC;
	}

	private static boolean wanted() {
		return ascensionsWanted() || SoulDescentStyles.anyRealistic();
	}

	// ---- resources

	@SubscribeEvent
	public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
		event.registerReloadListener((ResourceManagerReloadListener) resources -> reload());
	}

	/** A resource reload (F3+T, a pack change): everything goes, and is tried again when next asked for. */
	private static void reload() {
		try {
			releaseAll();
		}
		catch (RuntimeException | LinkageError ignored) {
			// nothing more to do: the objects go with the context
		}
		STATE.reset();
		if (noise != null && noise.isCompletedExceptionally()) {
			noise = null;
		}
	}

	private static void releaseAll() {
		CLAIMED.clear();
		REACHED.clear();
		HISTORY.forget();
		PostFxGl.saving(() -> {
			GPU.release();
			TIMER.release();
		});
	}

	private static void fail(String what, Throwable cause) {
		STATE.fail(what, cause, LOGGER::warn, SoulRealFx::releaseAll);
	}

	private static boolean attempt(String what, Runnable step) {
		return STATE.attempt(what, step, LOGGER::warn, SoulRealFx::releaseAll);
	}

	/** The programs, the noise and the textures; false while the noise is still baking or after a failure. */
	private static boolean prepare() {
		if (noise == null) {
			noise = CompletableFuture.supplyAsync(SoulRealFx::bake, Util.backgroundExecutor());
		}
		if (!noise.isDone()) {
			return false;
		}
		if (GPU.built() && GPU.hasTextures() && TIMER.made()) {
			return true;
		}
		Noise baked;
		try {
			baked = noise.join();
		}
		catch (CompletionException | CancellationException failure) {
			fail("baking the noise", failure.getCause() != null ? failure.getCause() : failure);
			return false;
		}
		if (!GPU.built() && !attempt("building the programs", () -> PostFxGl.saving(() -> {
			PostFxGl.plain();
			GPU.build(SoulRealGpu.resources(Minecraft.getInstance().getResourceManager()));
		}))) {
			return false;
		}
		return attempt("making the textures", () -> PostFxGl.saving(() -> {
			PostFxGl.plain();
			GPU.makeTextures(baked.volume(), baked.blue(), baked.erosionMean());
			TIMER.make();
		}));
	}

	private static Noise bake() {
		byte[] volume = SoulRealNoise.bakeVolume();
		return new Noise(volume, SoulRealNoise.bakeBlue(), SoulRealNoise.erosionMean(volume));
	}

	// ---- the frame

	@SubscribeEvent
	public static void onFrameStart(RenderFrameEvent.Pre event) {
		STATE.settle(claimedFrame == frame, levelFrame == frame, drawnFrame == frame, skipped, LOGGER::warn,
				SoulRealFx::releaseAll);
		skipped = null;
		frame++;
		CLAIMED.clear();
		REACHED.clear();
		long now = System.nanoTime();
		if (TIMER.made()) {
			attempt("timing the pass", () -> TIMER.poll(SoulRealFx::measured));
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (releaseTargets) {
			releaseTargets = false;
			attempt("releasing the targets", () -> PostFxGl.saving(GPU::deleteTargets));
		}
		if (!wanted() || !STATE.usable() || !prepare() || minecraft.level == null) {
			idle(now);
			return;
		}
		List<SoulRealClaims.Candidate<SoulRealSouls.Volume>> candidates = new ArrayList<>();
		SoulRealSouls.gather(minecraft, event.getPartialTick(), ascensionsWanted(),
				SoulRealSouls.eyes(minecraft, event.getPartialTick()), candidates);
		List<SoulRealClaims.Candidate<SoulRealSouls.Volume>> reach = SoulRealClaims.inReach(candidates, STATE.usable());
		if (reach.isEmpty()) {
			idle(now);
			return;
		}
		RenderTarget main = minecraft.getMainRenderTarget();
		int width = frameWidth > 0 ? frameWidth : main.width;
		int height = frameHeight > 0 ? frameHeight : main.height;
		// a saved step only when the targets are to be made: saving the GL state costs more than the check
		if (GPU.sized(width, height, divisor(height))
				|| attempt("making the targets", () -> PostFxGl.saving(() -> size(width, height)))) {
			REACHED.addAll(reach);
			SceneDepth.request();
		}
	}

	/** After the sky, the frame's camera placed: the souls drawn, of those in reach, by its distance and its frustum. */
	private static void choose(RenderLevelStageEvent event) {
		if (REACHED.isEmpty()) {
			return;
		}
		List<SoulRealClaims.Candidate<SoulRealSouls.Volume>> seen = SoulRealSouls.seenFrom(REACHED,
				event.getCamera().getPosition(), event.getFrustum(), SoulRealSouls.frameSpan(event.getProjectionMatrix()));
		REACHED.clear();
		List<SoulRealSouls.Volume> chosen = SoulRealClaims.choose(seen, STATE.usable());
		if (!chosen.isEmpty()) {
			CLAIMED.addAll(chosen);
			claimedFrame = frame;
		}
	}

	private static void measured(SoulRealTimer.Sample sample) {
		if (BUDGET.measured(sample.ms(), sample.width(), sample.height(), sample.divisor())) {
			HISTORY.forget();
		}
	}

	/** No soul this frame: the episode's line once two seconds have passed, the targets after ten. */
	private static void idle(long now) {
		if (BUDGET.frames() > 0 && now - lastDrawNanos > EPISODE_GAP_NANOS) {
			String line = BUDGET.endEpisode();
			if (line != null) {
				LOGGER.info(line);
			}
		}
		if (GPU.hasTargets() && now - lastDrawNanos > IDLE_NANOS) {
			attempt("releasing the targets", () -> PostFxGl.saving(GPU::deleteTargets));
		}
	}

	private static int divisor(int height) {
		return SoulRealLook.volumeDivisor(height, BUDGET.step());
	}

	private static void size(int width, int height) {
		if (GPU.size(width, height, divisor(height))) {
			HISTORY.forget();
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRenderLevelStage(RenderLevelStageEvent event) {
		RenderLevelStageEvent.Stage stage = event.getStage();
		if (stage != RenderLevelStageEvent.Stage.AFTER_SKY && stage != RenderLevelStageEvent.Stage.AFTER_ENTITIES
				&& stage != RenderLevelStageEvent.Stage.AFTER_LEVEL || EntityMaskPostEffect.isCapturePass()
				|| ClientRenderCompatibility.isIrisShadowPass()) {
			return;
		}
		if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
			choose(event);
			return;
		}
		if (stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			levelFrame = frame;
			return;
		}
		if (claimedFrame != frame || drawnFrame == frame || CLAIMED.isEmpty()) {
			return;
		}
		attempt("drawing the clouds", () -> PostFxGl.saving(() -> draw(event)));
	}

	/**
	 * The pass over the frame bound now; without the scene's depth the frame goes without clouds (SoulRealState.settle
	 * counts it). A GL error raised by the pass fails it.
	 */
	private static void draw(RenderLevelStageEvent event) {
		int depthA = SceneDepth.depthA();
		if (depthA == 0) {
			skipped = "no copy of the scene's depth";
			return;
		}
		int fbo = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
		int[] viewport = new int[4];
		try (MemoryStack stack = MemoryStack.stackPush()) {
			var v = stack.mallocInt(4);
			glGetIntegerv(GL_VIEWPORT, v);
			v.get(viewport);
		}
		if (viewport[2] <= 0 || viewport[3] <= 0) {
			skipped = "an empty viewport";
			return;
		}
		// errors raised before the pass are not the pass's
		for (int i = 0; i < 64 && glGetError() != GL_NO_ERROR; i++) {
			// drained
		}
		PostFxGl.plain();
		frameWidth = viewport[2];
		frameHeight = viewport[3];
		size(viewport[2], viewport[3]);
		Vec3 camera = event.getCamera().getPosition();
		Arrays.fill(SOULS, 0.0F);
		List<UUID> ids = new ArrayList<>(CLAIMED.size());
		for (int i = 0; i < CLAIMED.size(); i++) {
			SoulRealSouls.Volume volume = CLAIMED.get(i);
			volume.pack(SOULS, i * SoulRealLook.STRIDE, camera, event.getPartialTick());
			GPU.peakRow(i, volume.seed());
			ids.add(volume.id());
		}
		Matrix4f projection = event.getProjectionMatrix();
		Matrix4f viewProj = new Matrix4f(projection).mul(event.getModelViewMatrix());
		boolean history = HISTORY.continues(ids, frame);
		Vector3f delta = history
				? new Vector3f((float) (camera.x - prevCamera.x), (float) (camera.y - prevCamera.y),
						(float) (camera.z - prevCamera.z))
				: new Vector3f();
		int depthB = SceneDepth.depthB();
		SoulRealPass.Frame f = new SoulRealPass.Frame(fbo, viewport[0], viewport[1], viewport[2], viewport[3],
				new Matrix4f(viewProj).invert(), history ? PREV_VIEW_PROJ : viewProj, delta,
				2.0F / (projection.m11() * viewport[3]), SOULS, CLAIMED.size(), depthA, depthB != 0 ? depthB : depthA,
				SceneDepth.extentX(), SceneDepth.extentY(), frame, history);
		boolean timed = TIMER.begin();
		current = SoulRealPass.draw(GPU, f, current);
		if (timed) {
			TIMER.end(viewport[2], viewport[3], GPU.divisor);
		}
		int error = glGetError();
		if (error != GL_NO_ERROR) {
			throw new IllegalStateException("GL error 0x" + Integer.toHexString(error) + " in the pass");
		}
		PREV_VIEW_PROJ.set(viewProj);
		prevCamera = camera;
		HISTORY.drawn(ids, frame);
		drawnFrame = frame;
		lastDrawNanos = System.nanoTime();
	}

	// ---- leaving, and the F3 screen

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		CLAIMED.clear();
		REACHED.clear();
		HISTORY.forget();
		releaseTargets = true;
		String line = BUDGET.endEpisode();
		if (line != null) {
			LOGGER.info(line);
		}
	}

	@SubscribeEvent
	public static void onDebugText(CustomizeGuiOverlayEvent.DebugText event) {
		if (wanted()) {
			event.getRight().add(STATE.usable() ? BUDGET.debugLine(CLAIMED.size())
					: "Soul clouds: pixel look after a failure (see the log; F3+T retries)");
		}
	}
}
