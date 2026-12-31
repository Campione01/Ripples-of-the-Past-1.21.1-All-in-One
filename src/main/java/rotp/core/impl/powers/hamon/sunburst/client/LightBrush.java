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
import net.minecraft.resources.ResourceLocation;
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
	/**
	 * From one cut of a beam to the next its width changes at most so much. On a piece that widens, the two triangles of a quad
	 * push the picture aside by up to a quarter of the change, and the straight beam looks bent; most of all right before the eye.
	 */
	private static final float CUT_WIDENING = 1.13F;
	private static final float CUT_WIDENING_BEFORE_THE_EYE = 1.07F;
	private static final float BEFORE_THE_EYE_BLOCKS = 3.0F;
	/** The longest piece between two cuts, as a part of the beam: of one that is free, and of one that fades before a block. */
	private static final float FREE_CUT = 0.15F;
	private static final float FADING_CUT = 0.05F;
	/** A beam is that much wider than its width says: its light thins out towards the edges of its picture. */
	static final float BEAM_MARGIN = 1.9F;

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
		private RenderType type;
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
	/** Of one picture at a time. */
	private static final Batch SURFACES = new Batch(SunburstLightType.BEAM);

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
		SURFACES.draw();
		BEAMS.draw();
		GLOWS.draw();
		FLASHES.draw();
		FLASH_BEAMS.draw();
		FLASH_GLOWS.draw();
	}

	/**
	 * Takes the light on things that have the given picture, which must have been drawn by the time another picture's is asked
	 * for, or all is flushed.
	 */
	static VertexConsumer surface(ResourceLocation picture) {
		RenderType type = SunburstLightType.surface(picture);
		if (SURFACES.type != type) {
			SURFACES.draw();
			SURFACES.type = type;
		}
		return SURFACES.vertices();
	}

	/**
	 * Where a beam ends on something.
	 *
	 * @param across after which part of its length, 1 for never: at an odd number of places evenly spread from its left edge to
	 *        its right one
	 * @param surface the normal of what its middle ends on, null when that is free
	 */
	record Ends(float[] across, @Nullable Vector3f surface) {
		static final Ends FREE = new Ends(new float[] { 1.0F, 1.0F, 1.0F }, null);

		float middle() {
			return across[across.length / 2];
		}

		/** From -1 at the left edge to 1 at the right one. */
		float side(int place) {
			return 2.0F * place / (across.length - 1) - 1.0F;
		}

		/**
		 * How much of the beam is left there after the part {@code t} of its length: gone a little before the block, so that this
		 * does not cut a line through it. Whatever runs askew through the beam between two places lies behind the sooner end of
		 * both, so a place goes by the soonest of its own and its neighbours'.
		 */
		float light(int place, float t) {
			float until = Math.min(across[place], Math.min(across[Math.max(place - 1, 0)], across[Math.min(place + 1, across.length - 1)]));
			return until >= 1.0F ? 1.0F : CrackPainter.smooth(until * 0.96F, until * 0.66F, t);
		}

		private float last() {
			float last = 0.0F;
			for (float until : across) {
				last = Math.max(last, until);
			}
			return Math.min(last, 1.0F);
		}

		private boolean isFree() {
			for (float until : across) {
				if (until < 1.0F) {
					return false;
				}
			}
			return true;
		}
	}

	/**
	 * How much nearer to the eye, the origin, a round light has to be drawn, and how much smaller, to look the same and not to be
	 * cut by the surface it lies on.
	 */
	static float uncut(Vector3f place, float radius, Vector3f surface) {
		float eyeAbove = -surface.dot(place);
		if (eyeAbove <= 0.0F) {
			return 1.0F;
		}
		float headOn = eyeAbove / place.length();
		return eyeAbove / (eyeAbove + radius * Mth.sqrt(Math.max(1.0F - headOn * headOn, 0.0F)));
	}

	/** Towards the right edge of a beam as it is seen from the eye, the origin; its length is 0 for one that points at it. */
	static Vector3f aside(Vector3f from, Vector3f direction) {
		Vector3f aside = from.cross(direction, new Vector3f());
		float size = aside.length();
		return size > 1.0E-5F ? aside.div(size) : aside.zero();
	}

	/** Half as wide as a beam of that width is drawn there; one that points at the eye gets thin, not to blind. */
	static float drawnWidth(float width, Vector3f from, Vector3f direction) {
		float headOn = Math.abs(from.dot(direction)) / Math.max(from.length(), 1.0E-4F);
		return width * BEAM_MARGIN * (1.0F - 0.85F * CrackPainter.smooth(0.78F, 0.96F, headOn));
	}

	/** A beam from {@code from} of the given half widths at its start and end. */
	void beam(Vector3f from, Vector3f direction, float length, float startWidth, float endWidth, int look, boolean wedge, float strength,
			Ends ends) {
		float r0 = drawnWidth(startWidth, from, direction);
		float r1 = drawnWidth(endWidth, from, direction);
		if (r0 < 0.003F * BEAM_MARGIN || length <= 0.01F || strength <= 0.0F) {
			return;
		}
		VertexConsumer vertices = beams.vertices();
		along.set(direction);
		aside.set(aside(from, direction));
		int column = Math.floorMod(look, 4) + (wedge ? 4 : 0);
		float cap = wedge ? 0.0F : Math.min(1.3F * startWidth / length, 0.5F);
		float longest = ends.isFree() ? FREE_CUT : FADING_CUT;
		float widening = from.length() < BEFORE_THE_EYE_BLOCKS ? CUT_WIDENING_BEFORE_THE_EYE : CUT_WIDENING;
		float last = ends.last();
		// the first piece is the blunt start
		float t = cap;
		if (cap > 0.0F) {
			segment(vertices, from, length, r0, r1, 0.0F, cap, cap, column, strength, ends);
		}
		while (t < last) {
			float width = Mth.lerp(t, r0, r1);
			float widened = Math.abs(r1 - r0) > 1.0E-4F
					? ((r1 > r0 ? width * widening : width / widening) - r0) / (r1 - r0) : 1.0F;
			float next = Math.min(Math.min(Math.max(widened, t + 0.004F), t + longest), 1.0F);
			segment(vertices, from, length, r0, r1, t, next, cap, column, strength, ends);
			t = next;
		}
	}

	private void segment(VertexConsumer vertices, Vector3f from, float length, float r0, float r1, float t0, float t1, float cap, int column,
			float strength, Ends ends) {
		for (int strip = 0; strip < ends.across.length - 1; strip++) {
			for (int corner = 0; corner < 4; corner++) {
				float t = corner == 1 || corner == 2 ? t1 : t0;
				int place = corner == 0 || corner == 1 ? strip : strip + 1;
				float side = ends.side(place);
				at.set(along).mul(length * t).add(from).fma(Mth.lerp(t, r0, r1) * side, aside);
				float shown = strength * ends.light(place, t);
				float row = cap <= 0.0F ? CAP_ROWS + t * (BEAM_LENGTH - CAP_ROWS - 1.0F)
						: t <= cap ? 0.5F + t / cap * (CAP_ROWS - 0.5F) : CAP_ROWS + (t - cap) / (1.0F - cap) * (BEAM_LENGTH - CAP_ROWS - 1.0F);
				float u = column * BEAM_WIDTH + 0.5F * BEAM_WIDTH + side * (0.5F * BEAM_WIDTH - 1.0F);
				vertex(vertices, at, shown, shown, shown, shown, u / PICTURE, row / PICTURE);
			}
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

	/** Its colour times its alpha already. */
	static void vertex(VertexConsumer vertices, Vector3f at, float r, float g, float b, float a, float u, float v) {
		vertices.addVertex(at.x, at.y, at.z).setColor(CrackPainter.clamp(r), CrackPainter.clamp(g), CrackPainter.clamp(b), CrackPainter.clamp(a))
				.setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
	}
}
