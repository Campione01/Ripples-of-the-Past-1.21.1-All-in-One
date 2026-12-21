package rotp.core.client.rendertype;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

/**
 * Sodium's raw vertex writes ({@code VertexBufferWriter}) through a core consumer that changes or records each vertex on
 * its way. The vertices are read by their format's element offsets and changed as the consumer changes them one by one;
 * they go on raw to a wrapped consumer that takes Sodium's writes in that format, or, for models and text, through its
 * vertex methods, as the game draws them, to one that does not. So Sodium meets no core consumer it has to warn about and
 * draw around where a shader pack has given the entity and text buffers formats of its own.
 */
@ApiStatus.Internal
public final class TransformingVertexWriter {
	private static final int READ = VertexFormatElement.POSITION.mask() | VertexFormatElement.COLOR.mask()
			| VertexFormatElement.UV0.mask() | VertexFormatElement.UV1.mask() | VertexFormatElement.UV2.mask()
			| VertexFormatElement.NORMAL.mask();

	private TransformingVertexWriter() {}

	/** What a consumer does to each vertex drawn through it; only the colour, overlay and light it sets go on raw. */
	public interface Transform {
		void transform(Vertex vertex);
	}

	/** One vertex as the vertex methods take it: the colour as ARGB, the overlay and light packed. */
	public static final class Vertex {
		public float x;
		public float y;
		public float z;
		public int color = -1;
		public float u;
		public float v;
		public int overlay;
		public int light;
		public float normalX;
		public float normalY;
		public float normalZ;
	}

	/**
	 * A consumer that changes each vertex takes {@code format} over {@code delegate}: raw where the delegate does, else
	 * where a replay stands in for all the game would draw. Any other answer lets Sodium cancel the game's own drawing and
	 * lose what it adds (a particle's renderRotatedQuad giving its entity buffer the overlay and normal).
	 */
	public static boolean canUse(VertexConsumer delegate, VertexFormat format) {
		return readable(format) && (SodiumVertexWriter.canUse(delegate, format) || canReplay(format));
	}

	/**
	 * Replayed through the vertex methods, {@code format} gives a buffer every vertex call the game's own drawing makes:
	 * models, with every element, and text. Compared by format, as particles have the text's elements.
	 */
	public static boolean canReplay(VertexFormat format) {
		return format.getElementsMask() == READ || format.equals(DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
	}

	/** Every element of {@code format} is one read here, as in each of the game's own formats. */
	private static boolean readable(VertexFormat format) {
		int elements = format.getElementsMask();
		return (elements & VertexFormatElement.POSITION.mask()) != 0 && (elements & ~READ) == 0;
	}

	/**
	 * Changes {@code count} vertices at {@code pointer} by {@code transform} (none: as they are) and hands them on to
	 * {@code delegate}: raw if it takes Sodium's writes in {@code format}, else through its vertex methods.
	 */
	public static void push(VertexConsumer delegate, MemoryStack stack, long pointer, int count, VertexFormat format,
			@Nullable Transform transform) {
		Offsets offsets = Offsets.of(format);
		if (SodiumVertexWriter.canUse(delegate, format)) {
			if (transform != null) {
				offsets.transform(pointer, count, transform);
			}
			SodiumVertexWriter.push(delegate, stack, pointer, count, format);
		}
		else {
			offsets.replay(delegate, pointer, count, transform);
		}
	}

	/** Draws {@code count} vertices at {@code pointer} through {@code target}'s vertex methods, as the game draws them. */
	public static void replay(VertexConsumer target, long pointer, int count, VertexFormat format) {
		Offsets.of(format).replay(target, pointer, count, null);
	}

	private record Offsets(VertexFormat format, int stride, int position, int color, int uv, int overlay, int light,
			int normal) {
		private static Offsets of(VertexFormat format) {
			if (!readable(format)) {
				throw new IllegalArgumentException("Sodium's writes in a format with elements not read here: " + format);
			}
			return new Offsets(format, format.getVertexSize(), format.getOffset(VertexFormatElement.POSITION),
					format.getOffset(VertexFormatElement.COLOR), format.getOffset(VertexFormatElement.UV0),
					format.getOffset(VertexFormatElement.UV1), format.getOffset(VertexFormatElement.UV2),
					format.getOffset(VertexFormatElement.NORMAL));
		}

		// In place, as Sodium's own writers do: a caller that feeds one buffer to several writers copies it first.
		private void transform(long pointer, int count, Transform transform) {
			Vertex vertex = new Vertex();
			for (int index = 0; index < count; index++, pointer += stride) {
				read(vertex, pointer);
				transform.transform(vertex);
				if (color >= 0) {
					// Bytes R, G, B, A, as BufferBuilder.setColor writes them.
					MemoryUtil.memPutByte(pointer + color, (byte) (vertex.color >> 16));
					MemoryUtil.memPutByte(pointer + color + 1L, (byte) (vertex.color >> 8));
					MemoryUtil.memPutByte(pointer + color + 2L, (byte) vertex.color);
					MemoryUtil.memPutByte(pointer + color + 3L, (byte) (vertex.color >>> 24));
				}
				if (overlay >= 0) {
					putPacked(pointer + overlay, vertex.overlay);
				}
				if (light >= 0) {
					putPacked(pointer + light, vertex.light);
				}
			}
		}

		private void replay(VertexConsumer target, long pointer, int count, @Nullable Transform transform) {
			boolean entity = format.getElementsMask() == READ;
			Vertex vertex = new Vertex();
			for (int index = 0; index < count; index++, pointer += stride) {
				read(vertex, pointer);
				if (transform != null) {
					transform.transform(vertex);
				}
				if (entity) {
					target.addVertex(vertex.x, vertex.y, vertex.z, vertex.color, vertex.u, vertex.v, vertex.overlay, vertex.light,
							vertex.normalX, vertex.normalY, vertex.normalZ);
					continue;
				}
				target.addVertex(vertex.x, vertex.y, vertex.z);
				for (VertexFormatElement element : format.getElements()) {
					if (element == VertexFormatElement.COLOR) {
						target.setColor(vertex.color);
					}
					else if (element == VertexFormatElement.UV0) {
						target.setUv(vertex.u, vertex.v);
					}
					else if (element == VertexFormatElement.UV1) {
						target.setOverlay(vertex.overlay);
					}
					else if (element == VertexFormatElement.UV2) {
						target.setLight(vertex.light);
					}
					else if (element == VertexFormatElement.NORMAL) {
						target.setNormal(vertex.normalX, vertex.normalY, vertex.normalZ);
					}
				}
			}
		}

		private void read(Vertex vertex, long at) {
			vertex.x = MemoryUtil.memGetFloat(at + position);
			vertex.y = MemoryUtil.memGetFloat(at + position + 4L);
			vertex.z = MemoryUtil.memGetFloat(at + position + 8L);
			if (color >= 0) {
				vertex.color = (MemoryUtil.memGetByte(at + color + 3L) & 0xFF) << 24
						| (MemoryUtil.memGetByte(at + color) & 0xFF) << 16
						| (MemoryUtil.memGetByte(at + color + 1L) & 0xFF) << 8
						| MemoryUtil.memGetByte(at + color + 2L) & 0xFF;
			}
			if (uv >= 0) {
				vertex.u = MemoryUtil.memGetFloat(at + uv);
				vertex.v = MemoryUtil.memGetFloat(at + uv + 4L);
			}
			if (overlay >= 0) {
				vertex.overlay = getPacked(at + overlay);
			}
			if (light >= 0) {
				vertex.light = getPacked(at + light);
			}
			if (normal >= 0) {
				vertex.normalX = MemoryUtil.memGetByte(at + normal) / 127.0F;
				vertex.normalY = MemoryUtil.memGetByte(at + normal + 1L) / 127.0F;
				vertex.normalZ = MemoryUtil.memGetByte(at + normal + 2L) / 127.0F;
			}
		}

		private static int getPacked(long at) {
			return MemoryUtil.memGetShort(at) & 0xFFFF | (MemoryUtil.memGetShort(at + 2L) & 0xFFFF) << 16;
		}

		private static void putPacked(long at, int packed) {
			MemoryUtil.memPutShort(at, (short) packed);
			MemoryUtil.memPutShort(at + 2L, (short) (packed >>> 16));
		}
	}
}
