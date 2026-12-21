package rotp.core.subsystems.soul.client;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.postfx.SceneDepth;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.shader.StandSurfaceDraw;
import rotp.core.core.JojoMod;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The pixel soul light (SoulLightRenderType) under an Iris shader pack. A pack swaps the eyes shader for its own entity
 * program, whose blend replaces the screen and whose lighting dims the light, and while it draws the level it drops what
 * programs of ours write. So with a pack in use the light's batches are kept (StandSurfaceDraw) and drawn after the
 * pack's final image, at the level's end before the Stand queue's composite (which lays the clouds over the light, as
 * without a pack), by a program of ours (soul_light_late) that tests them against the scene's depth copies (SceneDepth):
 * hidden behind the opaque scene and the hand, halved behind water or glass. The copies are asked for in the frame after
 * one that kept light, so a light's first frame goes without it. Without a pack, in the Iris shadow pass and in the
 * entity masks' capture pass, without the program, and after a failure until the resources reload, the light is drawn as
 * it always was. Render thread.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SoulPackLate {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Object GROUP = new Object();
	private static final List<StandSurfaceDraw> KEPT = new ArrayList<>();
	@Nullable
	private static ShaderInstance program;
	private static boolean keptThisFrame;
	private static boolean failed;

	private SoulPackLate() {}

	enum Route {
		DIRECT, LATE
	}

	static Route route(boolean packInUse, boolean shadowPass, boolean capturePass, boolean programLoaded) {
		return packInUse && !shadowPass && !capturePass && programLoaded ? Route.LATE : Route.DIRECT;
	}

	/** The light flushed now goes the late way. */
	static boolean takes() {
		return route(ClientRenderCompatibility.snapshot().irisShaderPackInUse(), ClientRenderCompatibility.isIrisShadowPass(),
				EntityMaskPostEffect.isCapturePass(), program != null && !failed) == Route.LATE;
	}

	@Nullable
	static ShaderInstance program() {
		return program;
	}

	/** Keeps a batch of the light for the level's end, in the given material; consumes the mesh. */
	static void keep(MeshData meshData, RenderType material) {
		try {
			KEPT.add(StandSurfaceDraw.capture(meshData, material, program, 0.0, 0, GROUP, 0, false, true));
			keptThisFrame = true;
		}
		catch (RuntimeException failure) {
			fail("keeping a batch", failure);
		}
	}

	@SubscribeEvent
	public static void onRegisterShaders(RegisterShadersEvent event) {
		failed = false;
		ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc("soul_light_late"), DefaultVertexFormat.NEW_ENTITY,
				shader -> program = shader);
	}

	@SubscribeEvent
	public static void onFrameStart(RenderFrameEvent.Pre event) {
		boolean kept = keptThisFrame;
		keptThisFrame = false;
		closeAll();
		if (kept && ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
			SceneDepth.request();
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onLevelEnd(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || KEPT.isEmpty()
				|| EntityMaskPostEffect.isCapturePass()) {
			return;
		}
		try {
			draw();
		}
		catch (RuntimeException failure) {
			fail("drawing the light", failure);
		}
		finally {
			closeAll();
		}
	}

	/** Into the framebuffer and viewport bound at the level's end; nothing without a copy of the scene's depth. */
	private static void draw() {
		ShaderInstance shader = program;
		int depthA = SceneDepth.depthA();
		int[] viewport = new int[4];
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
		if (shader == null || depthA == 0 || viewport[2] <= 0 || viewport[3] <= 0) {
			return;
		}
		int depthB = SceneDepth.depthB();
		shader.setSampler("SceneDepthSampler", depthA);
		shader.setSampler("NearDepthSampler", depthB != 0 ? depthB : depthA);
		shader.safeGetUniform("DepthScale").set(depthScale(SceneDepth.extentX(), SceneDepth.width(), viewport[2]),
				depthScale(SceneDepth.extentY(), SceneDepth.height(), viewport[3]));
		// the material's NO_DEPTH_TEST leaves the test as it finds it; Minecraft's state cache is left as it was
		boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
		GL11.glDisable(GL11.GL_DEPTH_TEST);
		try {
			for (StandSurfaceDraw light : KEPT) {
				light.draw();
			}
		}
		finally {
			if (depthTest) {
				GL11.glEnable(GL11.GL_DEPTH_TEST);
			}
		}
	}

	/** Frame pixels to depth-copy texels: the copies hold the main target, of which an upscaler fills a corner. */
	static float depthScale(float extent, int copySize, int frameSize) {
		return extent * copySize / frameSize;
	}

	private static void closeAll() {
		for (StandSurfaceDraw light : KEPT) {
			try {
				light.close();
			}
			catch (RuntimeException failure) {
				fail("releasing a batch", failure);
			}
		}
		KEPT.clear();
	}

	private static void fail(String what, RuntimeException failure) {
		if (!failed) {
			failed = true;
			LOGGER.warn("Soul light under a shader pack: {} failed; the light goes through the pack until the resources"
					+ " reload.", what, failure);
		}
	}
}
