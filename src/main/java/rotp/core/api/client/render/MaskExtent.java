package rotp.core.api.client.render;

import java.nio.ByteBuffer;

import org.joml.Matrix4f;
import org.joml.Vector4f;

import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The part of the screen a mask's geometry covers, taken from its vertices as they are drawn: an entity's box says
 * nothing of an outstretched arm. A face that passes behind the eye is cut at the near plane, as the GPU cuts it.
 * Render thread.
 */
@OnlyIn(Dist.CLIENT)
final class MaskExtent {
	private final Matrix4f clip = new Matrix4f();
	private Vector4f[] face = {};
	private float minX;
	private float minY;
	private float maxX;
	private float maxY;

	/** Forgets what was drawn; what follows is drawn with these matrices. */
	void begin(Matrix4f modelView, Matrix4f projection) {
		projection.mul(modelView, clip);
		minX = minY = Float.POSITIVE_INFINITY;
		maxX = maxY = Float.NEGATIVE_INFINITY;
	}

	/** Before the mesh is drawn, which frees it. */
	void add(MeshData mesh) {
		MeshData.DrawState drawn = mesh.drawState();
		add(mesh.vertexBuffer(), drawn.format(), drawn.mode(), drawn.vertexCount());
	}

	void add(ByteBuffer vertices, VertexFormat format, VertexFormat.Mode mode, int vertexCount) {
		int size = format.getVertexSize();
		int position = format.getOffset(VertexFormatElement.POSITION);
		int corners = mode.primitiveLength;
		if (face.length < corners) {
			face = new Vector4f[corners];
			for (int corner = 0; corner < corners; corner++) {
				face[corner] = new Vector4f();
			}
		}
		for (int first = 0; first + corners <= vertexCount; first += mode.primitiveStride) {
			for (int corner = 0; corner < corners; corner++) {
				int at = (first + corner) * size + position;
				clip.transform(face[corner].set(
						vertices.getFloat(at), vertices.getFloat(at + 4), vertices.getFloat(at + 8), 1.0F));
			}
			for (int corner = 0; corner < corners; corner++) {
				addEdge(face[corner], face[(corner + 1) % corners]);
			}
		}
	}

	private void addEdge(Vector4f from, Vector4f to) {
		float fromBeyondNear = from.z + from.w;
		float toBeyondNear = to.z + to.w;
		boolean fromSeen = fromBeyondNear >= 0.0F;
		if (fromSeen) {
			include(from.x, from.y, from.w);
		}
		if (fromSeen != toBeyondNear >= 0.0F) {
			float part = fromBeyondNear / (fromBeyondNear - toBeyondNear);
			include(from.x + (to.x - from.x) * part, from.y + (to.y - from.y) * part, from.w + (to.w - from.w) * part);
		}
	}

	private void include(float x, float y, float w) {
		float ndcX = x / w;
		float ndcY = y / w;
		if (!Float.isFinite(ndcX) || !Float.isFinite(ndcY)) {
			return;
		}
		minX = Math.min(minX, ndcX);
		minY = Math.min(minY, ndcY);
		maxX = Math.max(maxX, ndcX);
		maxY = Math.max(maxY, ndcY);
	}

	/**
	 * What an effect round the geometry needs of the screen; empty where nothing of it can be seen.
	 *
	 * @param reach  how far the effect goes past the silhouette, in shape units (half the screen's height = 1)
	 * @param aspect the screen's width over its height
	 * @param roomU  room on the left and on the right, as a share of the screen's width
	 * @param roomV  room below and above, as a share of its height
	 */
	EntityMaskPostEffect.ScreenRect around(float reach, float aspect, float roomU, float roomV) {
		if (!(minX <= maxX)) {
			return EntityMaskPostEffect.ScreenRect.empty();
		}
		float padU = 0.5F * reach / Math.max(aspect, 0.0001F) + roomU;
		float padV = 0.5F * reach + roomV;
		return EntityMaskPostEffect.ScreenRect.fromUnclamped(
				minX * 0.5F + 0.5F - padU,
				minY * 0.5F + 0.5F - padV,
				maxX * 0.5F + 0.5F + padU,
				maxY * 0.5F + 0.5F + padV);
	}
}
