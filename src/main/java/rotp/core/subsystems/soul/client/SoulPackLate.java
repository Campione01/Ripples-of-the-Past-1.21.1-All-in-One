package rotp.core.subsystems.soul.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.SceneDepth;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.shader.StandSurfaceDraw;
import rotp.core.client.shader.core.RenderTargetState;
import rotp.core.core.JojoMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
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
 * hidden behind the opaque scene and the hand, halved behind water or glass. The souls' translucent forms, which the
 * copies cannot tell from glass, are kept too and hide the light behind them, as their depth does without a pack. The
 * copies are requested for active descents from their first tracked frame and after any frame that kept light.
 * The light draws directly outside a pack, during shadows or mask capture, and while the program is
 * unavailable or has failed until reload. Render thread.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class SoulPackLate {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Object GROUP = new Object();
	private static final List<StandSurfaceDraw> KEPT = new ArrayList<>();
	private static final List<StandSurfaceDraw> FORMS = new ArrayList<>();
	/** Frames without light after which the forms' target goes. */
	private static final int IDLE_FRAMES = 600;
	private static final RenderTargetState FRAME = new RenderTargetState();
	@Nullable
	private static ShaderInstance program;
	@Nullable
	private static ShaderInstance formProgram;
	@Nullable
	private static RenderTarget formTarget;
	private static int idleFrames;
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

	@Nullable
	static ShaderInstance formProgram() {
		return formProgram;
	}

	/** Keeps the shape of a soul's form just drawn through the pack, to hide the late light behind it. */
	static void keepForm(ResourceLocation texture, Consumer<VertexConsumer> form) {
		if (formProgram == null || !takes()) {
			return;
		}
		try {
			BufferBuilder vertices = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS,
					DefaultVertexFormat.NEW_ENTITY);
			form.accept(vertices);
			MeshData mesh = vertices.build();
			if (mesh != null) {
				FORMS.add(StandSurfaceDraw.capture(mesh, SoulLightRenderType.formDepth(texture), formProgram, 0.0, 0, GROUP, 0,
						true, true));
			}
		}
		catch (RuntimeException failure) {
			fail("keeping a form", failure);
		}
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
		ModShaders.loadPrivateTargetCoreShader(event,
				ResourceLocation.withDefaultNamespace("rendertype_item_entity_translucent_cull"),
				DefaultVertexFormat.NEW_ENTITY, shader -> formProgram = shader);
	}

	@SubscribeEvent
	public static void onFrameStart(RenderFrameEvent.Pre event) {
		boolean kept = keptThisFrame;
		keptThisFrame = false;
		closeAll();
		idleFrames = kept ? 0 : idleFrames + 1;
		if (formTarget != null && idleFrames > IDLE_FRAMES) {
			FRAME.capture();
			formTarget.destroyBuffers();
			formTarget = null;
			FRAME.restore();
		}
		// Even a realistic descent can need pixel light until the visible souls are chosen after the sky.
		boolean descent = SoulDescentClient.beginFrame() && program != null && !failed;
		if ((kept || descent) && ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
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
		int forms = drawForms();
		shader.setSampler("SceneDepthSampler", depthA);
		shader.setSampler("NearDepthSampler", depthB != 0 ? depthB : depthA);
		shader.setSampler("FormDepthSampler", forms != 0 ? forms : depthA);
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

	/** The depth of the souls' forms alone, laid out as the scene's copies are; 0 without a form. */
	private static int drawForms() {
		if (FORMS.isEmpty()) {
			return 0;
		}
		int width = SceneDepth.width();
		int height = SceneDepth.height();
		FRAME.capture();
		boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
		boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
		try {
			if (formTarget == null) {
				formTarget = new TextureTarget(width, height, true, Minecraft.ON_OSX);
			}
			else if (formTarget.width != width || formTarget.height != height) {
				formTarget.resize(width, height, Minecraft.ON_OSX);
			}
			formTarget.bindWrite(false);
			GlStateManager._viewport(0, 0, Math.round(SceneDepth.extentX() * width), Math.round(SceneDepth.extentY() * height));
			// set past Minecraft's state cache, which the forms' material leaves as it was
			GL11.glEnable(GL11.GL_DEPTH_TEST);
			GL11.glDepthFunc(GL11.GL_LEQUAL);
			GL11.glDepthMask(true);
			GL30.glClearBufferfv(GL11.GL_DEPTH, 0, new float[] {1.0F});
			for (StandSurfaceDraw form : FORMS) {
				form.draw();
			}
		}
		finally {
			PostFxGl.toggle(GL11.GL_DEPTH_TEST, depthTest);
			GL11.glDepthFunc(depthFunc);
			GL11.glDepthMask(depthMask);
			FRAME.restore();
		}
		return formTarget.getDepthTextureId();
	}

	/** Frame pixels to depth-copy texels: the copies hold the main target, of which an upscaler fills a corner. */
	static float depthScale(float extent, int copySize, int frameSize) {
		return extent * copySize / frameSize;
	}

	private static void closeAll() {
		close(KEPT);
		close(FORMS);
	}

	private static void close(List<StandSurfaceDraw> batches) {
		for (StandSurfaceDraw batch : batches) {
			try {
				batch.close();
			}
			catch (RuntimeException failure) {
				fail("releasing a batch", failure);
			}
		}
		batches.clear();
	}

	private static void fail(String what, RuntimeException failure) {
		if (!failed) {
			failed = true;
			LOGGER.warn("Soul light under a shader pack: {} failed; the light goes through the pack until the resources"
					+ " reload.", what, failure);
		}
	}
}
