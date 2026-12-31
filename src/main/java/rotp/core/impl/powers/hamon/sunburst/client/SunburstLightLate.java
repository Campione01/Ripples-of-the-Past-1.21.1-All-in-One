package rotp.core.impl.powers.hamon.sunburst.client;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.lwjgl.opengl.GL11;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.postfx.SceneDepth;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.shader.StandSurfaceDraw;
import rotp.core.core.JojoMod;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The light out of a body (SunburstLightType) under an Iris shader pack: kept while the level is drawn, and drawn after the
 * pack's final image by a program of ours that tests it against the scene's depth copies (SceneDepth), as the pixel soul's
 * light is (SoulPackLate). Direct without a pack, in the pack's shadow pass, in a mask capture, and once this way has failed,
 * until the resources reload. Render thread.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SunburstLightLate {
	private static final Object GROUP = new Object();
	private static final List<StandSurfaceDraw> KEPT = new ArrayList<>();
	/** For light the scene hides, and for the flash that lies over it. */
	@Nullable
	private static ShaderInstance program;
	@Nullable
	private static ShaderInstance flashProgram;
	private static boolean failed;

	private SunburstLightLate() {}

	private static boolean isReady() {
		return program != null && flashProgram != null && !failed && ClientRenderCompatibility.snapshot().irisShaderPackInUse();
	}

	static boolean takes() {
		return isReady() && !ClientRenderCompatibility.isIrisShadowPass() && !EntityMaskPostEffect.isCapturePass();
	}

	@Nullable
	static ShaderInstance program(boolean overAll) {
		return overAll ? flashProgram : program;
	}

	/** Keeps a batch for the level's end, in the given material; consumes the mesh. */
	static void keep(MeshData meshData, RenderType material, boolean overAll) {
		try {
			KEPT.add(StandSurfaceDraw.capture(meshData, material, program(overAll), 0.0, 0, GROUP, 0, false, true));
		}
		catch (RuntimeException failure) {
			fail("keeping a batch", failure);
		}
	}

	@SubscribeEvent
	public static void onRegisterShaders(RegisterShadersEvent event) {
		failed = false;
		ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc("sunburst_light_late"), DefaultVertexFormat.NEW_ENTITY,
				shader -> program = shader);
		ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc("sunburst_flash_late"), DefaultVertexFormat.NEW_ENTITY,
				shader -> flashProgram = shader);
	}

	@SubscribeEvent
	public static void onFrameStart(RenderFrameEvent.Pre event) {
		closeAll();
		if (SunburstVisual.isAnyLit() && isReady()) {
			SceneDepth.request();
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onLevelEnd(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || KEPT.isEmpty() || EntityMaskPostEffect.isCapturePass()) {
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
		ShaderInstance tested = program;
		ShaderInstance overAll = flashProgram;
		int opaque = SceneDepth.depthA();
		int[] viewport = new int[4];
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
		if (tested == null || overAll == null || opaque == 0 || viewport[2] <= 0 || viewport[3] <= 0) {
			return;
		}
		int near = SceneDepth.depthB();
		tested.setSampler("SceneDepthSampler", opaque);
		for (ShaderInstance shader : new ShaderInstance[] { tested, overAll }) {
			shader.setSampler("NearDepthSampler", near != 0 ? near : opaque);
			shader.safeGetUniform("DepthScale").set(SceneDepth.extentX() * SceneDepth.width() / viewport[2],
					SceneDepth.extentY() * SceneDepth.height() / viewport[3]);
		}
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

	private static void closeAll() {
		for (StandSurfaceDraw batch : KEPT) {
			try {
				batch.close();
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
			JojoMod.LOGGER.warn("The light of a burnt open body under a shader pack: {} failed; it goes through the pack until the"
					+ " resources reload.", what, failure);
		}
	}
}
