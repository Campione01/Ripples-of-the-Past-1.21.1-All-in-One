package rotp.core.api.client.render;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

@OnlyIn(Dist.CLIENT)
public final class WorldRenderBuffers {
	private static MultiBufferSource.BufferSource immediate;

	private WorldRenderBuffers() {}

	private static boolean batchesWorld(MultiBufferSource.BufferSource source) {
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
	 * type with endBatch(type) at the same stage. On the render thread Iris gets one reusable immediate
	 * source. Without Iris the caller keeps its original source.
	 */
	public static MultiBufferSource.BufferSource ordered(MultiBufferSource.BufferSource source) {
		if (!batchesWorld(source)) return source;
		if (immediate == null) {
			immediate = MultiBufferSource.immediate(new ByteBufferBuilder(64 * 1024));
		}
		return immediate;
	}
}
