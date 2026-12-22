package rotp.core.client.shader;

import java.util.Objects;

/**
 * A run of whole quads within a mesh that is drawn as its own surface: one barrage fist within its Stand's fist batch.
 * The index range assumes the mesh's quad indices keep the runs in order, as a sequential index buffer does and as
 * BarrageRanges.withinRanges sorts them.
 */
public record SurfaceRange(Object groupKey, int firstVertex, int vertexCount) {
	public SurfaceRange {
		Objects.requireNonNull(groupKey, "groupKey");
		if (firstVertex < 0 || vertexCount <= 0 || firstVertex % 4 != 0 || vertexCount % 4 != 0) {
			throw new IllegalArgumentException("not a run of whole quads: " + firstVertex + "+" + vertexCount);
		}
	}

	/** A run counted in quads. */
	static SurfaceRange ofQuads(Object groupKey, int firstQuad, int quadCount) {
		return new SurfaceRange(groupKey, firstQuad * 4, quadCount * 4);
	}

	public int firstIndex() {
		return firstVertex / 4 * 6;
	}

	public int indexCount() {
		return vertexCount / 4 * 6;
	}
}
