package rotp.core.client.rendertype;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.shader.GpuSectionTimer;
import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;

/**
 * A translucent Stand body under an Iris shader pack, drawn inside the pack's entity pass (Iris hands the vanilla
 * translucent entity shader over to the pack's entity program) so that the pack lights it as it lights the opaque Stand;
 * without a pack the Stand stays in the core's own queue. The mesh is drawn twice: depth alone, then colour where the
 * depth is equal, so only its nearest surface reaches the pack's buffers and no far limb or inner face blends under it.
 * Within the level pass the body waits for the opaque entities of Accelerated Rendering (ShaderLitOrder).
 */
final class StandShaderLitSurface {
	/** At most this many bodies wait in one frame; more are drawn at once. */
	static final int MAX_HELD_BACK = 256;
	/**
	 * One reused buffer per body of a frame, index 0 for a body drawn at once: their storage is specified again on each
	 * upload, and they outlive resource and pack reloads.
	 */
	private static final List<VertexBuffer> BUFFERS = new ArrayList<>();
	private static final List<HeldBack> HELD_BACK = new ArrayList<>();
	private static final GpuSectionTimer TIMER = new GpuSectionTimer("stand_shader_lit_body");
	private static boolean staleReported;

	private record HeldBack(VertexBuffer buffer, RenderType material, Matrix4f modelView, Matrix4f projection) {}

	private StandShaderLitSurface() {}

	static boolean active() {
		return ClientModSettings.getSettingsReadOnly().standShaderLighting
				&& ClientRenderCompatibility.snapshot().irisShaderPackInUse()
				&& !ClientRenderCompatibility.isIrisShadowPass()
				&& !EntityMaskPostEffect.isCapturePass();
	}

	/** Consumes the mesh. */
	static void draw(MeshData meshData, RenderType material) {
		RenderSystem.assertOnRenderThread();
		Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
		Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
		boolean holdBack = ShaderLitOrder.holdsBack(ShaderLitOrder.RENDER) && HELD_BACK.size() < MAX_HELD_BACK;
		VertexBuffer buffer = buffer(holdBack ? HELD_BACK.size() + 1 : 0);
		// The batch's storage is cleared when the flush ends, so the mesh goes to the GPU now even when the draw waits.
		buffer.bind();
		buffer.upload(meshData);
		VertexBuffer.unbind();
		if (holdBack) {
			HELD_BACK.add(new HeldBack(buffer, material, modelView, projection));
		}
		else {
			drawUploaded(buffer, material, modelView, projection);
		}
	}

	/** Iris starts a level frame: bodies left from an earlier frame never reached the drain and are dropped. */
	static void levelBegins() {
		if (ShaderLitOrder.levelBegins(ShaderLitOrder.RENDER, HELD_BACK.size())) {
			if (!staleReported) {
				staleReported = true;
				JojoMod.getLogger().warn("{} pack-lit Stand bodies never reached Iris's beginHand and were dropped; "
						+ "bodies are drawn at the entity flush until that hook runs again", HELD_BACK.size());
			}
			HELD_BACK.clear();
		}
	}

	/** Accelerated Rendering's opaque entities are in: the bodies held back are drawn in their submission order. */
	static void drawHeldBack() {
		ShaderLitOrder.drainReached(ShaderLitOrder.RENDER);
		if (HELD_BACK.isEmpty()) {
			return;
		}
		RenderSystem.assertOnRenderThread();
		try {
			for (HeldBack body : HELD_BACK) {
				drawUploaded(body.buffer(), body.material(), body.modelView(), body.projection());
			}
		}
		finally {
			HELD_BACK.clear();
		}
	}

	private static VertexBuffer buffer(int index) {
		while (BUFFERS.size() <= index) {
			BUFFERS.add(new VertexBuffer(VertexBuffer.Usage.DYNAMIC));
		}
		return BUFFERS.get(index);
	}

	private static void drawUploaded(VertexBuffer buffer, RenderType material, Matrix4f modelView, Matrix4f projection) {
		material.setupRenderState();
		ShaderInstance shader = RenderSystem.getShader();
		if (shader == null) {
			material.clearRenderState();
			return;
		}
		TIMER.begin();
		try {
			buffer.bind();
			RenderSystem.colorMask(false, false, false, false);
			RenderSystem.depthMask(true);
			buffer.drawWithShader(modelView, projection, shader);
			RenderSystem.colorMask(true, true, true, true);
			RenderSystem.depthMask(false);
			buffer.drawWithShader(modelView, projection, shader);
		}
		finally {
			TIMER.end();
			RenderSystem.colorMask(true, true, true, true);
			RenderSystem.depthMask(true);
			VertexBuffer.unbind();
			material.clearRenderState();
		}
	}
}
