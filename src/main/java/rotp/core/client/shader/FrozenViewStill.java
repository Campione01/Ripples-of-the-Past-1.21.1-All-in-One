package rotp.core.client.shader;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import rotp.core.client.shader.core.RotpShader;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.timestop.TimeStopClientAwareness;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * What a player who cannot see in stopped time sees (R773 TS-SUSPEND, D04): one still of the world, taken in the first frame
 * after the server freezes his view, in greyscale, until the server lets it go. The server's capture token rules it
 * ({@link TimeStopClientAwareness#frozenViewCaptureToken()}): a new token is one capture, zero is release; there is no timer.
 *
 * <p>Drawn at the end of the level's rendering, before the spectator shader (CustomLevelRenderStages.BEFORE_SPECTATOR_SHADER,
 * as the time-stop post chain): the world, a shader pack's final image and the first-person hand are in the main target, the
 * GUI is not. The HUD, the chat and the menus stay live and in colour above the still; the hand is covered by it. The still
 * is never taken again for the same freeze: a resized window is covered by it, scaled and cropped, never shown afresh.</p>
 */
public final class FrozenViewStill extends RotpShader {
	@Nullable
	private ShaderInstance shader;
	@Nullable
	private StillTarget still;
	@Nullable
	private ClientLevel stillLevel;
	/** The token the still was taken for, or the one a failed or abandoned capture used up. */
	private long capturedToken;

	@Override
	public void loadCoreShaders(RegisterShadersEvent event) {
		ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc("frozen_view"), DefaultVertexFormat.POSITION_TEX,
				loaded -> shader = loaded);
	}

	@Override
	public void loadPostShader(ResourceManager resourceManager) {}

	@Override
	public void resize(int width, int height) {}

	@Override
	public void close() {
		release();
	}

	/** Whether a still covers the view now. */
	public boolean showing() {
		return still != null;
	}

	@Override
	public void frameRenderCallback(RenderLevelStageEvent.Stage stage) {
		if (stage != CustomLevelRenderStages.BEFORE_SPECTATOR_SHADER) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		long token = mc.level != null && mc.player != null ? TimeStopClientAwareness.frozenViewCaptureToken() : 0;
		if (token == 0) {
			release();
			capturedToken = 0;
			return;
		}
		if (still != null && (stillLevel != mc.level || capturedToken != token)) {
			// Another level, or another freeze: what was kept is no longer what he saw at its start.
			release();
		}
		if (shader == null || still == null && capturedToken == token) {
			return;
		}
		RenderTarget main = mc.getMainRenderTarget();
		GlState state = GlState.save();
		try {
			if (still == null) {
				capturedToken = token;
				if (!capture(main)) {
					return;
				}
				stillLevel = mc.level;
			}
			composite(main);
		}
		finally {
			state.restore();
		}
	}

	// The last complete scene, the one this frame has just drawn, copied whole before anything of the stop is shown.
	private boolean capture(RenderTarget main) {
		StillTarget fresh = new StillTarget();
		try {
			fresh.createBuffers(main.width, main.height, Minecraft.ON_OSX);
			fresh.setFilterMode(GL11.GL_LINEAR);
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fresh.frameBufferId);
			GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, fresh.width, fresh.height,
					GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
		}
		catch (RuntimeException failure) {
			fresh.destroyBuffers();
			JojoMod.getLogger().warn("The still of a frozen player could not be taken; he sees the stopped world as before.",
					failure);
			return false;
		}
		still = fresh;
		return true;
	}

	private void composite(RenderTarget main) {
		ShaderInstance program = shader;
		StillTarget source = still;
		if (program == null || source == null) {
			return;
		}
		main.bindWrite(true);
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableBlend();
		RenderSystem.disableCull();
		float[] scale = FrozenViewCover.scale(main.width, main.height, source.width, source.height);
		program.setSampler("StillSampler", source.getColorTextureId());
		program.safeGetUniform("UvScale").set(scale[0], scale[1]);
		Matrix4f previousProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
		VertexSorting previousSorting = RenderSystem.getVertexSorting();
		RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
		try {
			program.apply();
			BufferBuilder builder = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS,
					DefaultVertexFormat.POSITION_TEX);
			builder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, 0.0F);
			builder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, 0.0F);
			builder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, 1.0F);
			builder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, 1.0F);
			BufferUploader.draw(builder.buildOrThrow());
		}
		finally {
			program.clear();
			RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
			RenderSystem.depthMask(true);
			RenderSystem.enableDepthTest();
			RenderSystem.enableCull();
		}
	}

	// The still and its memory go: the token went to zero, another freeze began, the client closes its shaders.
	private void release() {
		stillLevel = null;
		if (still != null) {
			RenderSystem.assertOnRenderThread();
			still.destroyBuffers();
			still = null;
		}
	}

	/** A colour target made apart from its allocation, so that a failed one is given back whole. */
	private static final class StillTarget extends RenderTarget {
		private StillTarget() {
			super(false);
		}
	}

	/** The framebuffers and the viewport as the frame had them: put back whatever happens. */
	private record GlState(int draw, int read, int x, int y, int width, int height) {
		static GlState save() {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				var viewport = stack.mallocInt(4);
				GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
				return new GlState(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),
						GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING), viewport.get(0), viewport.get(1), viewport.get(2),
						viewport.get(3));
			}
		}

		void restore() {
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
			GlStateManager._viewport(x, y, width, height);
		}
	}
}
