package rotp.core.client.shader;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Where a queued Stand surface can reach in the drain's targets, as a scissor box. The drain replays each surface with the
 * projection it was captured with into targets of the drain's world size whose origin is their own corner (the world's
 * viewport offset applies only in the world's target), so normalized device coordinates map straight onto them; GL window
 * coordinates start at the bottom left, as normalized device coordinates do.
 */
final class SurfaceScreenRect {
	/** Pixels added around a box: rounding, and the sub-pixel jitter of temporal anti-aliasing and upscalers. */
	static final int MARGIN = 2;
	/** A corner nearer the camera plane than this (clip w) has no usable screen position. */
	private static final float MIN_CLIP_W = 1.0E-4F;

	private SurfaceScreenRect() {}

	/**
	 * The screen extent of a box in model space, {minX, minY, maxX, maxY} in normalized device coordinates; null, meaning
	 * anywhere, when a corner may reach the camera plane or behind it, or the box is unknown.
	 *
	 * @param box {minX, minY, minZ, maxX, maxY, maxZ}
	 */
	@Nullable
	static float[] ndcBounds(@Nullable float[] box, Matrix4f projection, Matrix4f modelView) {
		if (box == null) {
			return null;
		}
		Matrix4f clip = new Matrix4f(projection).mul(modelView);
		Vector4f corner = new Vector4f();
		float minX = Float.POSITIVE_INFINITY;
		float minY = Float.POSITIVE_INFINITY;
		float maxX = Float.NEGATIVE_INFINITY;
		float maxY = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < 8; i++) {
			clip.transform(corner.set((i & 1) == 0 ? box[0] : box[3], (i & 2) == 0 ? box[1] : box[4],
					(i & 4) == 0 ? box[2] : box[5], 1.0F));
			if (!(corner.w > MIN_CLIP_W)) {
				return null;
			}
			float x = corner.x / corner.w;
			float y = corner.y / corner.w;
			if (!Float.isFinite(x) || !Float.isFinite(y)) {
				return null;
			}
			minX = Math.min(minX, x);
			minY = Math.min(minY, y);
			maxX = Math.max(maxX, x);
			maxY = Math.max(maxY, y);
		}
		return new float[] {minX, minY, maxX, maxY};
	}

	/**
	 * The pixels {x, y, width, height} of a target of this size that geometry within these bounds can touch, widened by the
	 * margin and kept within the target; the whole target for null bounds, an empty box when none of it is on screen.
	 */
	static int[] pixels(@Nullable float[] ndc, int width, int height, int margin) {
		if (ndc == null) {
			return new int[] {0, 0, width, height};
		}
		int x0 = edge(Math.floor((ndc[0] * 0.5 + 0.5) * width) - margin, width);
		int y0 = edge(Math.floor((ndc[1] * 0.5 + 0.5) * height) - margin, height);
		int x1 = edge(Math.ceil((ndc[2] * 0.5 + 0.5) * width) + margin, width);
		int y1 = edge(Math.ceil((ndc[3] * 0.5 + 0.5) * height) + margin, height);
		if (x1 <= x0 || y1 <= y0) {
			return new int[] {0, 0, 0, 0};
		}
		return new int[] {x0, y0, x1 - x0, y1 - y0};
	}

	private static int edge(double pixel, int size) {
		return (int) Math.max(0.0, Math.min(size, pixel));
	}

	static boolean isEmpty(int[] rect) {
		return rect[2] <= 0 || rect[3] <= 0;
	}

	/** The smallest box holding both; an empty box adds nothing. */
	static int[] union(int[] a, int[] b) {
		if (isEmpty(a)) {
			return b;
		}
		if (isEmpty(b)) {
			return a;
		}
		int x0 = Math.min(a[0], b[0]);
		int y0 = Math.min(a[1], b[1]);
		int x1 = Math.max(a[0] + a[2], b[0] + b[2]);
		int y1 = Math.max(a[1] + a[3], b[1] + b[3]);
		return new int[] {x0, y0, x1 - x0, y1 - y0};
	}
}
