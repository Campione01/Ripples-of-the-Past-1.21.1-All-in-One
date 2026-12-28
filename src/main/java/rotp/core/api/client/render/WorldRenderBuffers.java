package rotp.core.api.client.render;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@OnlyIn(Dist.CLIENT)
public final class WorldRenderBuffers {
	private static ByteBufferBuilder storage;
	private static MultiBufferSource.BufferSource immediate;

	private WorldRenderBuffers() {}

	/** Whether Iris batches the world's entities until just before translucent terrain. */
	public static boolean batchesWorld(MultiBufferSource.BufferSource source) {
		return source.getClass().getName().startsWith("net.irisshaders.");
	}

	/**
	 * Submit world geometry at AFTER_PARTICLES or AFTER_WEATHER as usual without Iris. Its batching
	 * source ignores endBatch(type), so submit at AFTER_BLOCK_ENTITIES before it draws translucent terrain.
	 * Use this for drawing only, outside shadow passes. Keep updates at their original stage.
	 */
	public static boolean atSharedStage(RenderLevelStageEvent event, RenderLevelStageEvent.Stage normal) {
		var stage = event.getStage();
		var early = RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES;
		if (stage != normal && stage != early) return false;
		var source = Minecraft.getInstance().renderBuffers().bufferSource();
		return stage == (batchesWorld(source) ? early : normal) && !ClientRenderCompatibility.isIrisShadowPass();
	}

	/**
	 * For ordered layers or temporary draw state, take this source before getBuffer and finish each
	 * type with endBatch(type). Use AFTER_PARTICLES for layers that need the opaque entities behind
	 * them. On the render thread Iris gets one reusable source. Without Iris the source is unchanged.
	 */
	public static MultiBufferSource.BufferSource ordered(MultiBufferSource.BufferSource source) {
		if (!batchesWorld(source)) return source;
		if (immediate == null) {
			storage = new ByteBufferBuilder(64 * 1024);
			immediate = MultiBufferSource.immediate(storage);
		}
		return immediate;
	}

	/** Drop a failed ordered draw without flushing partial vertices or closing the game's source. */
	public static void discardFailedDraw(MultiBufferSource.BufferSource source) {
		if (source != immediate || immediate == null) return;
		immediate = null;
		storage.close();
		storage = null;
	}
}
