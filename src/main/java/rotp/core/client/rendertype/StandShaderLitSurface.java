package rotp.core.client.rendertype;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.shader.GpuSectionTimer;
import rotp.core.client.shader.SurfaceRange;
import rotp.core.core.JojoMod;

/**
 * A translucent Stand body under an Iris shader pack that blends translucent entities (ShaderPackLitSupport), drawn inside
 * the pack's entity pass (Iris hands the vanilla translucent entity shader over to the pack's entity program) so that the pack
 * lights it as it lights the opaque Stand; under any other pack, or without one, the Stand stays in the core's own queue. The
 * mesh is drawn twice: depth alone, then colour where the depth is equal, so only its nearest surface reaches the pack's
 * buffers and no far limb or inner face blends under it. Within the level pass the body waits for the opaque entities of
 * Accelerated Rendering (ShaderLitOrder).
 */
final class StandShaderLitSurface {
	/** At most this many bodies wait in one frame; more are drawn at once. */
	static final int MAX_HELD_BACK = 256;
	/**
	 * One reused buffer per body of a frame, index 0 for a body drawn at once: their storage is specified again on each
	 * upload, and they outlive resource and pack reloads.
	 */
	private static final List<VertexBuffer> BUFFERS = new ArrayList<>();
	private static final List<LitBody> HELD_BACK = new ArrayList<>();
	private static final GpuSectionTimer TIMER = new GpuSectionTimer("stand_shader_lit_body");
	private static boolean staleReported;

	/**
	 * An uploaded body. A barrage fist batch also carries its fists' runs, its mode, and the index type when its indices were
	 * sorted (they are its own); null fists for a single body.
	 */
	private record LitBody(VertexBuffer buffer, RenderType material, Matrix4f modelView, Matrix4f projection,
			@Nullable List<SurfaceRange> fists, VertexFormat.Mode mode, @Nullable VertexFormat.IndexType sortedIndices) {}

	private StandShaderLitSurface() {}

	static boolean active() {
		return ClientRenderCompatibility.snapshot().irisShaderPackInUse()
				&& !ClientRenderCompatibility.isIrisShadowPass()
				&& !EntityMaskPostEffect.isCapturePass()
				&& ShaderLitOrder.ready(ShaderLitOrder.RENDER)
				&& ShaderPackLitSupport.currentPackSupports();
	}

	/** Consumes the mesh. */
	static void draw(MeshData meshData, RenderType material) {
		submit(meshData, material, null);
	}

	/**
	 * Consumes the mesh: a Stand's barrage fists, uploaded and set up once; each fist's run is then drawn as a body is, depth
	 * alone and then colour, so each fist keeps its own nearest surface and the fists still blend over each other.
	 */
	static void drawRanges(MeshData meshData, RenderType material, List<SurfaceRange> fists) {
		submit(meshData, material, List.copyOf(fists));
	}

	private static void submit(MeshData meshData, RenderType material, @Nullable List<SurfaceRange> fists) {
		RenderSystem.assertOnRenderThread();
		Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
		Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
		VertexFormat.Mode mode = meshData.drawState().mode();
		VertexFormat.IndexType sortedIndices = meshData.indexBuffer() != null ? meshData.drawState().indexType() : null;
		boolean holdBack = ShaderLitOrder.holdsBack(ShaderLitOrder.RENDER) && HELD_BACK.size() < MAX_HELD_BACK;
		VertexBuffer buffer = buffer(holdBack ? HELD_BACK.size() + 1 : 0);
		// The batch's storage is cleared when the flush ends, so the mesh goes to the GPU now even when the draw waits.
		buffer.bind();
		buffer.upload(meshData);
		VertexBuffer.unbind();
		LitBody body = new LitBody(buffer, material, modelView, projection, fists, mode, sortedIndices);
		if (holdBack) {
			HELD_BACK.add(body);
		}
		else {
			drawUploaded(body);
		}
	}

	/** Iris starts a level frame: bodies left from an earlier frame never reached the drain and are dropped. */
	static void levelBegins() {
		if (ShaderLitOrder.levelBegins(ShaderLitOrder.RENDER, HELD_BACK.size())) {
			if (!staleReported) {
				staleReported = true;
				JojoMod.getLogger().warn("{} pack-lit Stand bodies never reached Iris's beginHand and were dropped; "
						+ "translucent Stands keep the composited path until that hook runs again", HELD_BACK.size());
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
			for (LitBody body : HELD_BACK) {
				drawUploaded(body);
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

	private static void drawUploaded(LitBody body) {
		RenderType material = body.material();
		material.setupRenderState();
		ShaderInstance shader = RenderSystem.getShader();
		if (shader == null) {
			material.clearRenderState();
			return;
		}
		TIMER.begin();
		try {
			VertexBuffer buffer = body.buffer();
			buffer.bind();
			if (body.fists() != null) {
				drawFists(body, shader);
				return;
			}
			Matrix4f modelView = body.modelView();
			Matrix4f projection = body.projection();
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

	/**
	 * A fist batch on its bound buffer: the shader applied once (Iris's apply binds textures, uniforms, blend and its target,
	 * never the write masks), then each fist's run as a body, the masks switched between the runs.
	 */
	private static void drawFists(LitBody body, ShaderInstance shader) {
		VertexFormat.Mode mode = body.mode();
		// Sequential indices are shared: an upload since this one may have widened them, so their type is read now.
		VertexFormat.IndexType indexType = body.sortedIndices() != null ? body.sortedIndices()
				: RenderSystem.getSequentialBuffer(mode).type();
		shader.setDefaultUniforms(mode, body.modelView(), body.projection(), Minecraft.getInstance().getWindow());
		shader.apply();
		try {
			for (SurfaceRange range : body.fists()) {
				RenderSystem.colorMask(false, false, false, false);
				RenderSystem.depthMask(true);
				drawRange(mode, indexType, range);
				RenderSystem.colorMask(true, true, true, true);
				RenderSystem.depthMask(false);
				drawRange(mode, indexType, range);
			}
		}
		finally {
			shader.clear();
		}
	}

	private static void drawRange(VertexFormat.Mode mode, VertexFormat.IndexType indexType, SurfaceRange range) {
		GlStateManager._drawElements(mode.asGLMode, range.indexCount(), indexType.asGLType,
				(long) range.firstIndex() * indexType.bytes);
	}
}
