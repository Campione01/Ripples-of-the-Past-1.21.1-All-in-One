package rotp.core.client.shader;

import java.util.LinkedHashMap;
import java.util.SequencedMap;
import java.util.function.Function;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import rotp.core.client.rendertype.ModRenderTypes;

/**
 * Where a particle drawn with {@link ModRenderTypes#standEmissiveQuads} writes its quad: one mesh per texture, ended once
 * after the level's particles. A particle that ended its own batch cost an upload and a pass of the Stand queue each.
 *
 * <p>The buffers are the core's own, because Iris's level buffers do not end a single type when asked to and would show the
 * particles a frame late.
 */
public final class StandParticleBatch {
	private static final StandParticleBatch LEVEL = new StandParticleBatch(
			builders -> MultiBufferSource.immediateWithBuffers(builders, new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE)));

	private final SequencedMap<RenderType, ByteBufferBuilder> builders = new LinkedHashMap<>();
	private final MultiBufferSource.BufferSource source;

	StandParticleBatch(Function<SequencedMap<RenderType, ByteBufferBuilder>, MultiBufferSource.BufferSource> source) {
		this.source = source.apply(builders);
	}

	public static MultiBufferSource buffers() {
		return LEVEL::buffer;
	}

	VertexConsumer buffer(RenderType renderType) {
		if (ModRenderTypes.isStandQuads(renderType)) {
			// Without a builder of its own, a type ends the batch of the one before it.
			builders.computeIfAbsent(renderType, type -> new ByteBufferBuilder(type.bufferSize()));
		}
		return source.getBuffer(renderType);
	}

	void end() {
		source.endBatch();
	}

	/** While the level's matrices and fog are still those the particles were drawn with. */
	static void endLevelParticles() {
		LEVEL.end();
	}
}
