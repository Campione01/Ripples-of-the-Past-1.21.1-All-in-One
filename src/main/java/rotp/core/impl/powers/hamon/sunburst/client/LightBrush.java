package rotp.core.impl.powers.hamon.sunburst.client;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/**
 * Draws beams, glows and small lights as quads that face the eye, in a space whose origin is the eye (the level's own, or the
 * hands'). The cells are those of textures/entity/sunburst/light.png.
 */
final class LightBrush {
	private static final float PICTURE = 512.0F;
	private static final int BEAM_WIDTH = 64;
	private static final int BEAM_LENGTH = 256;
	/** The rows of a beam's cell that are its blunt start. */
	private static final float CAP_ROWS = 24.0F;
	private static final int BEAM_CUTS = 10;

	enum Cell {
		FIRE_1(0, 256, 128), FIRE_2(128, 256, 128), FIRE_3(256, 256, 128), FIRE_4(384, 256, 128),
		SMOKE_1(0, 384, 128), SMOKE_2(128, 384, 128),
		GLARE(256, 384, 64), SOFT(320, 384, 64), EMBER(384, 384, 64), WHITE_EMBER(448, 384, 64), NEEDLE(256, 448, 64),
		PLAIN(320, 448, 64);

		private final float u0;
		private final float v0;
		private final float u1;
		private final float v1;

		Cell(int x, int y, int size) {
			// half a pixel in, so that no neighbour bleeds into the cell
			u0 = (x + 0.5F) / PICTURE;
			v0 = (y + 0.5F) / PICTURE;
			u1 = (x + size - 0.5F) / PICTURE;
			v1 = (y + size - 0.5F) / PICTURE;
		}

		static Cell fire(int which) {
			return values()[FIRE_1.ordinal() + Math.floorMod(which, 4)];
		}

		static Cell smoke(int which) {
			return values()[SMOKE_1.ordinal() + Math.floorMod(which, 2)];
		}
	}

	/** One material's quads until they are drawn: in batches of our own, so that no other drawing comes between beam and glow. */
	private static final class Batch {
		private final RenderType type;
		private final ByteBufferBuilder memory;
		@Nullable
		private BufferBuilder open;

		private Batch(RenderType type) {
			this.type = type;
			memory = new ByteBufferBuilder(type.bufferSize());
		}

		private VertexConsumer vertices() {
			if (open == null) {
				open = new BufferBuilder(memory, type.mode(), type.format());
			}
			return open;
		}

		private void draw() {
			MeshData mesh = open != null ? open.build() : null;
			open = null;
			if (mesh != null) {
				type.draw(mesh);
			}
		}
	}

	private static final Batch BEAMS = new Batch(SunburstLightType.BEAM);
	private static final Batch GLOWS = new Batch(SunburstLightType.GLOW);
	private static final Batch FLASHES = new Batch(SunburstLightType.FLASH);
	private static final Batch FLASH_BEAMS = new Batch(SunburstLightType.FLASH_BEAM);
	private static final Batch FLASH_GLOWS = new Batch(SunburstLightType.FLASH_GLOW);

	private final Batch beams;
	private final Batch glows;
	private final Vector3f along = new Vector3f();
	private final Vector3f aside = new Vector3f();
	private final Vector3f at = new Vector3f();
	private final Vector3f right = new Vector3f();
	private final Vector3f up = new Vector3f();

	private LightBrush(Batch beams, Batch glows) {
		this.beams = beams;
		this.glows = glows;
	}

	/** For light that the scene hides. */
	static LightBrush inScene() {
		return new LightBrush(BEAMS, GLOWS);
	}

	/** For the light of a flash, over all of the scene. */
	static LightBrush overAll() {
		return new LightBrush(FLASH_BEAMS, FLASH_GLOWS);
	}

	/** Draws all there is of every brush, in the space of the render system's matrices now. */
	static void flush() {
		BEAMS.draw();
		GLOWS.draw();
		FLASHES.draw();
		FLASH_BEAMS.draw();
		FLASH_GLOWS.draw();
	}

	/**
	 * A beam from {@code from} of the given half widths at its start and end; one that points at the eye gets thin, not to
	 * blind. {@code until}: the part of its length after which it ends on something, 1 for none.
	 */
	void beam(Vector3f from, Vector3f direction, float length, float startWidth, float endWidth, int look, boolean wedge, float strength,
			float until) {
		float headOn = Math.abs(from.dot(direction)) / Math.max(from.length(), 1.0E-4F);
		float dim = 1.0F - 0.85F * CrackPainter.smooth(0.78F, 0.96F, headOn);
		float r0 = startWidth * dim * 1.9F;
		float r1 = endWidth * dim * 1.9F;
		if (startWidth * dim < 0.003F || length <= 0.01F || strength <= 0.0F) {
			return;
		}
		VertexConsumer vertices = beams.vertices();
		along.set(direction);
		int column = Math.floorMod(look, 4) + (wedge ? 4 : 0);
		float cap = wedge ? 0.0F : Math.min(1.3F * startWidth / length, 0.5F);
		float lastT = 0.0F;
		for (int cut = 0; cut <= BEAM_CUTS; cut++) {
			// the first cut is the blunt start, the rest divide what is left
			float t = cut == 0 ? 0.0F : cap + (1.0F - cap) * (cut - 1 + (wedge ? 1 : 0)) / (BEAM_CUTS - 1 + (wedge ? 1 : 0));
			if (cut > 0 && t > lastT) {
				segment(vertices, from, length, r0, r1, lastT, t, cap, column, strength, until);
			}
			lastT = t;
			if (t >= until) {
				break;
			}
		}
	}

	private void segment(VertexConsumer vertices, Vector3f from, float length, float r0, float r1, float t0, float t1, float cap, int column,
			float strength, float until) {
		float u0 = (column * BEAM_WIDTH + 1.0F) / PICTURE;
		float u1 = ((column + 1) * BEAM_WIDTH - 1.0F) / PICTURE;
		for (int side = 0; side < 4; side++) {
			boolean far = side == 1 || side == 2;
			boolean left = side == 0 || side == 1;
			float t = far ? t1 : t0;
			at.set(along).mul(length * t).add(from);
			at.cross(along, aside);
			float size = aside.length();
			float width = Mth.lerp(t, r0, r1) * (left ? -1.0F : 1.0F);
			if (size > 1.0E-5F) {
				at.fma(width / size, aside);
			}
			float shown = strength * CrackPainter.smooth(until + 0.001F, until * 0.72F, until >= 1.0F ? 0.0F : t);
			float row = cap <= 0.0F ? CAP_ROWS + t * (BEAM_LENGTH - CAP_ROWS - 1.0F)
					: t <= cap ? 0.5F + t / cap * (CAP_ROWS - 0.5F) : CAP_ROWS + (t - cap) / (1.0F - cap) * (BEAM_LENGTH - CAP_ROWS - 1.0F);
			vertex(vertices, at, shown, shown, shown, shown, left ? u0 : u1, row / PICTURE);
		}
	}

	/** A round light, screened; {@code towards}: blocks it stands before its place, not to be cut by the body it lies on. */
	void glow(Cell cell, Vector3f place, float radius, float r, float g, float b, float towards) {
		sprite(glows.vertices(), cell, place, radius, radius, 0.0F, r, g, b, 1.0F, towards);
	}

	/** A small thing with a colour of its own: an ember, smoke. {@code alpha}: how much of it there is. */
	void speck(Cell cell, Vector3f place, float radius, float roll, float alpha, float towards) {
		sprite(beams.vertices(), cell, place, radius, radius, roll, alpha, alpha, alpha, alpha, towards);
	}

	/** A loose corner of skin before the light: a flat triangle of one colour. {@code a, b, c}: its corners from its place. */
	void chip(Vector3f place, Vector3f a, Vector3f b, Vector3f c, float[] colour) {
		VertexConsumer vertices = beams.vertices();
		float u = (Cell.PLAIN.u0 + Cell.PLAIN.u1) * 0.5F;
		float v = (Cell.PLAIN.v0 + Cell.PLAIN.v1) * 0.5F;
		for (Vector3f corner : new Vector3f[] { a, b, c, c }) {
			vertex(vertices, at.set(place).add(corner), colour[0], colour[1], colour[2], 1.0F, u, v);
		}
	}

	/** A pale thread of light, pointed at both ends. */
	void thread(Vector3f from, Vector3f direction, float length, float halfWidth, float strength) {
		VertexConsumer vertices = beams.vertices();
		along.set(direction);
		for (int side = 0; side < 4; side++) {
			boolean far = side == 1 || side == 2;
			boolean left = side == 0 || side == 1;
			at.set(along).mul(far ? length : 0.0F).add(from);
			at.cross(along, aside);
			float size = aside.length();
			if (size > 1.0E-5F) {
				at.fma((left ? -halfWidth : halfWidth) / size, aside);
			}
			vertex(vertices, at, strength, strength, strength, strength, left ? Cell.NEEDLE.u0 : Cell.NEEDLE.u1,
					far ? Cell.NEEDLE.v1 : Cell.NEEDLE.v0);
		}
	}

	/** The great flash: rays without an edge, facing the eye. */
	void flash(Vector3f place, float radius, float roll, float strength) {
		sprite(FLASHES.vertices(), 0.002F, 0.002F, 0.998F, 0.998F, place, radius, radius, roll,
				strength, strength, strength, strength, 0.6F);
	}

	private void sprite(VertexConsumer vertices, Cell cell, Vector3f place, float width, float height, float roll,
			float r, float g, float b, float a, float towards) {
		sprite(vertices, cell.u0, cell.v0, cell.u1, cell.v1, place, width, height, roll, r, g, b, a, towards);
	}

	private void sprite(VertexConsumer vertices, float u0, float v0, float u1, float v1, Vector3f place, float width, float height,
			float roll, float r, float g, float b, float a, float towards) {
		float distance = place.length();
		if (distance < 1.0E-3F) {
			return;
		}
		// upright in the space given; one straight above or below has any side for its up
		along.set(place).div(distance);
		(Math.abs(along.y) > 0.999F ? right.set(1.0F, 0.0F, 0.0F) : right.set(-along.z, 0.0F, along.x)).normalize();
		right.cross(along, up).normalize();
		float cos = Mth.cos(roll);
		float sin = Mth.sin(roll);
		float step = Math.min(towards, distance * 0.5F);
		for (int corner = 0; corner < 4; corner++) {
			float x = (corner == 0 || corner == 1 ? -1.0F : 1.0F) * width;
			float y = (corner == 0 || corner == 3 ? -1.0F : 1.0F) * height;
			at.set(place).fma(-step, along).fma(x * cos - y * sin, right).fma(x * sin + y * cos, up);
			vertex(vertices, at, r, g, b, a, corner == 0 || corner == 1 ? u0 : u1, corner == 0 || corner == 3 ? v1 : v0);
		}
	}

	private static void vertex(VertexConsumer vertices, Vector3f at, float r, float g, float b, float a, float u, float v) {
		vertices.addVertex(at.x, at.y, at.z).setColor(CrackPainter.clamp(r), CrackPainter.clamp(g), CrackPainter.clamp(b), CrackPainter.clamp(a))
				.setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
	}
}
