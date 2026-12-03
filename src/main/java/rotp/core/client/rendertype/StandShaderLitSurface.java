package rotp.core.client.rendertype;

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

/**
 * A translucent Stand body under an Iris shader pack, drawn inside the pack's entity pass (Iris hands the vanilla
 * translucent entity shader over to the pack's entity program) so that the pack lights it as it lights the opaque Stand;
 * without a pack the Stand stays in the core's own queue. The mesh is drawn twice: depth alone, then colour where the
 * depth is equal, so only its nearest surface reaches the pack's buffers and no far limb or inner face blends under it.
 */
final class StandShaderLitSurface {
	/** Reused by every body: its storage is specified again on each upload, and it outlives resource and pack reloads. */
	private static VertexBuffer buffer;
	private static final GpuSectionTimer TIMER = new GpuSectionTimer("stand_shader_lit_body");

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
		material.setupRenderState();
		try {
			ShaderInstance shader = RenderSystem.getShader();
			if (shader == null) {
				meshData.close();
				return;
			}
			if (buffer == null) {
				buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
			}
			Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
			Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
			TIMER.begin();
			buffer.bind();
			buffer.upload(meshData);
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
