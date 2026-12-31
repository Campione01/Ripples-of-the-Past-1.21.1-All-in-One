package rotp.core.impl.powers.hamon.sunburst.client;

import java.util.List;
import java.util.function.Predicate;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Face;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Part;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Piece;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Sheet;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * What an undead body breaks into: the plates its cracks have shown, some joined into large pieces. A piece is a cut stone: the
 * bleached skin outside, a white-hot rim along its own outline, molten walls that run together behind it. They drift apart,
 * hang and sink, and shrink away to embers.
 */
final class SunburstPieces {
	/** Seconds after which nothing of them is left. */
	static final float LIFE = 0.95F;
	private static final float DRAG = 4.5F;
	/** How far the walls go towards the piece's point, and how deep the inside's middle lies on the way there. */
	private static final float WALL = 0.42F;
	private static final float HEART = 0.62F;

	// free corner of the skin's layout: four columns two texels wide, 16 texels high
	private static final int INSIDE_U = 56;
	private static final int INSIDE_V = 16;
	private static final int INSIDE_ROWS = 16;

	private enum Inside {
		HOT_WALL(new float[][] { rgb(0xFFF0C0), rgb(0xFFC050), rgb(0xFF7A2C), rgb(0xE84820), rgb(0xC23218) }, 0.0F, 0.10F, 0.30F, 0.62F, 1.0F),
		COLD_WALL(new float[][] { rgb(0xD0AA67), rgb(0xD0AA67) }, 0.0F, 1.0F),
		HOT_BACK(new float[][] { rgb(0xD8401C), rgb(0xB02A14), rgb(0x7A1A10) }, 0.0F, 0.45F, 1.0F),
		COLD_BACK(new float[][] { rgb(0xBD9A5E), rgb(0xBD9A5E) }, 0.0F, 1.0F);

		private final float[][] colours;
		private final float[] at;

		Inside(float[][] colours, float... at) {
			this.colours = colours;
			this.at = at;
		}

		private float u() {
			return (INSIDE_U + ordinal() * 2 + 1.0F) / SunburstPlan.SKIN;
		}

		private static float v(float t) {
			return (INSIDE_V + 0.5F + t * (INSIDE_ROWS - 1.0F)) / SunburstPlan.SKIN;
		}
	}

	private static final int HOT_RIM = 0xFFFFF6D8;
	private static final int COLD_RIM = 0xFF4A3416;

	private SunburstPieces() {}

	private static float[] rgb(int hex) {
		return CrackPainter.rgb(hex);
	}

	static void paintInsides(NativeImage image) {
		int sub = SunburstPlan.SUB;
		float[] colour = new float[3];
		for (Inside inside : Inside.values()) {
			for (int row = 0; row < INSIDE_ROWS * sub; row++) {
				CrackPainter.ramp(colour, (row + 0.5F) / (INSIDE_ROWS * sub), inside.colours, inside.at);
				for (int column = 0; column < 2 * sub; column++) {
					image.setPixelRGBA((INSIDE_U + inside.ordinal() * 2) * sub + column, INSIDE_V * sub + row,
							CrackPainter.pack(colour[0], colour[1], colour[2], 1.0F));
				}
			}
		}
		// a white place for what is coloured by its corners alone
		for (int y = 0; y < sub; y++) {
			for (int x = 0; x < sub; x++) {
				image.setPixelRGBA(INSIDE_U * sub + x, (INSIDE_V + INSIDE_ROWS) * sub + y, 0xFFFFFFFF);
			}
		}
	}

	/** Where the flight takes place: the limbs' own spaces as they were, and what the pieces fly from and fall on. */
	record Flight(Limbs limbs, Vector3f middle, float floor, Vector3f push) {}

	/**
	 * @param seconds since the body broke
	 * @param light the light of the place
	 * @param fine whether rims and insides can be told from here
	 */
	static void draw(List<Piece> pieces, Predicate<Part> parts, Flight flight, float seconds, int light, boolean fine, VertexConsumer vertices,
			LightBrush brush) {
		int own = LightTexture.pack(Math.max(LightTexture.block(light), 13), LightTexture.sky(light));
		Vector3f away = new Vector3f();
		Vector3f out = new Vector3f();
		Vector3f at = new Vector3f();
		for (Piece piece : pieces) {
			float[] chance = piece.chance();
			float life = piece.large() ? 0.84F + 0.06F * chance[7] : 0.80F + 0.12F * chance[7];
			float size = 1.0F - CrackPainter.smooth(0.66F * life, life, seconds);
			if (size <= 0.03F || !parts.test(piece.part())) {
				continue;
			}
			Matrix4f limb = flight.limbs.at(piece.part(), piece.centre());
			Matrix3f turn = limb.normal(new Matrix3f());
			limb.transformPosition(SunburstPlan.onModel(piece.part(), piece.centre()), at);
			at.sub(flight.middle, away);
			if (away.lengthSquared() > 1.0E-8F) {
				away.normalize();
			}
			turn.transform(SunburstPlan.directionOnModel(piece.normal()), out).normalize().mul(0.75F).fma(0.70F, away)
					.add(chance[0] * 0.40F, chance[1] * 0.40F, chance[2] * 0.40F);
			float speed = (piece.large() ? 1.65F : 1.55F + 0.75F / (0.5F + piece.area() / 8.0F)) * (1.0F + 0.30F * chance[3]);
			float flown = speed * (1.0F - (float) Math.exp(-DRAG * seconds)) / DRAG * 1.7F;
			float pushed = 1.0F - (float) Math.exp(-3.0F * seconds);
			at.fma(flown, out).fma(pushed, flight.push);
			at.y = Math.max(at.y - (piece.large() ? 1.05F : 1.5F) * seconds * seconds * 0.5F, flight.floor);
			float degrees = seconds * (piece.large() ? 95.0F : 190.0F);
			Matrix3f spin = new Matrix3f().rotateZYX((float) Math.toRadians(chance[6] * degrees), (float) Math.toRadians(chance[5] * degrees),
					(float) Math.toRadians(chance[4] * degrees));
			float hot = piece.large() ? 1.0F - 0.25F * CrackPainter.smooth(0.3F, 0.8F, seconds) : chance[8] > 0.55F ? 0.75F : 0.0F;
			hot = Math.max(hot, CrackPainter.smooth(0.75F, 0.25F, size));
			Matrix3f shape = new Matrix3f(limb).mulLocal(spin).scale(size);
			new Stone(piece, shape, spin.mul(turn), at, hot > 0.4F, own, fine, vertices).draw();
			if (hot > 0.5F) {
				float glow = 0.34F * Math.min(hot, 1.0F) * (piece.large() ? 1.0F : 0.6F);
				brush.glow(LightBrush.Cell.SOFT, at, (0.022F + 0.0085F * (float) Math.sqrt(piece.area()) * size) * 2.6F,
						glow, glow * 0.235F, glow * 0.08F, -0.06F);
			}
		}
	}

	private record Stone(Piece piece, Matrix3f shape, Matrix3f normals, Vector3f at, boolean hot, int light, boolean fine, VertexConsumer vertices) {
		private Vector3f put(Vector3f place) {
			return shape.transform(SunburstPlan.onModel(piece.part(), place).sub(SunburstPlan.onModel(piece.part(), piece.centre()))).add(at);
		}

		private void draw() {
			Vector3f heart = put(new Vector3f(piece.centre()).lerp(piece.point(), HEART));
			float wide = (piece.large() ? 0.26F : 0.15F) * 0.8F;
			for (Sheet sheet : piece.sheets()) {
				Face face = sheet.face();
				float[] corners = sheet.corners();
				int count = sheet.count();
				float[] ring = fine ? inset(corners, sheet.walls(), wide) : corners;
				Vector3f normal = normals.transform(SunburstPlan.directionOnModel(face.normal())).normalize();
				Vector3f[] outer = new Vector3f[count];
				Vector3f[] inner = new Vector3f[count];
				for (int k = 0; k < count; k++) {
					outer[k] = put(face.point(corners[k * 2], corners[k * 2 + 1]));
					inner[k] = fine ? put(face.point(ring[k * 2], ring[k * 2 + 1])) : outer[k];
				}
				for (int k = 1; k < count - 1; k += 2) {
					skin(face, ring, inner, 0, normal);
					skin(face, ring, inner, k, normal);
					skin(face, ring, inner, k + 1, normal);
					skin(face, ring, inner, Math.min(k + 2, count - 1), normal);
				}
				for (int k = 0; k < count; k++) {
					if (!sheet.walls()[k]) {
						continue;
					}
					int next = (k + 1) % count;
					Vector3f deep = put(face.point(corners[k * 2], corners[k * 2 + 1]).lerp(piece.point(), WALL));
					Vector3f nextDeep = put(face.point(corners[next * 2], corners[next * 2 + 1]).lerp(piece.point(), WALL));
					Vector3f side = new Vector3f(deep).sub(outer[k]).cross(new Vector3f(outer[next]).sub(outer[k]));
					if (side.lengthSquared() < 1.0E-12F) {
						continue;
					}
					side.normalize();
					if (fine) {
						int rim = hot ? HOT_RIM : COLD_RIM;
						float u = (INSIDE_U + 0.5F) / SunburstPlan.SKIN;
						float v = (INSIDE_V + INSIDE_ROWS + 0.5F) / SunburstPlan.SKIN;
						vertex(outer[k], rim, u, v, normal);
						vertex(outer[next], rim, u, v, normal);
						vertex(inner[next], rim, u, v, normal);
						vertex(inner[k], rim, u, v, normal);
					}
					Inside wall = hot ? Inside.HOT_WALL : Inside.COLD_WALL;
					vertex(outer[k], -1, wall.u(), Inside.v(0.0F), side);
					vertex(outer[next], -1, wall.u(), Inside.v(0.0F), side);
					vertex(nextDeep, -1, wall.u(), Inside.v(1.0F), side);
					vertex(deep, -1, wall.u(), Inside.v(1.0F), side);
					if (fine) {
						Inside back = hot ? Inside.HOT_BACK : Inside.COLD_BACK;
						Vector3f behind = new Vector3f(normal).negate();
						vertex(deep, -1, back.u(), Inside.v(0.0F), behind);
						vertex(nextDeep, -1, back.u(), Inside.v(0.0F), behind);
						vertex(heart, -1, back.u(), Inside.v(1.0F), behind);
						vertex(heart, -1, back.u(), Inside.v(1.0F), behind);
					}
				}
			}
		}

		private void skin(Face face, float[] ring, Vector3f[] places, int k, Vector3f normal) {
			float u = Math.clamp(ring[k * 2], 0.02F, face.width() - 0.02F) + face.u();
			float v = Math.clamp(ring[k * 2 + 1], 0.02F, face.height() - 0.02F) + face.v();
			vertex(places[k], -1, u / SunburstPlan.SKIN, v / SunburstPlan.SKIN, normal);
		}

		private void vertex(Vector3f place, int argb, float u, float v, Vector3f normal) {
			boolean glows = hot && (u * SunburstPlan.SKIN >= INSIDE_U);
			// what is molten has no shaded side
			vertices.addVertex(place.x, place.y, place.z, argb, u, v, OverlayTexture.NO_OVERLAY, glows ? LightTexture.FULL_BRIGHT : light,
					glows ? 0.0F : normal.x, glows ? 1.0F : normal.y, glows ? 0.0F : normal.z);
		}
	}

	/** The polygon with its outline edges moved inwards by {@code wide} texels. */
	private static float[] inset(float[] corners, boolean[] walls, float wide) {
		float[] ring = corners.clone();
		int count = walls.length;
		float middleX = 0.0F;
		float middleY = 0.0F;
		for (int k = 0; k < count; k++) {
			middleX += corners[k * 2] / count;
			middleY += corners[k * 2 + 1] / count;
		}
		for (int k = 0; k < count; k++) {
			if (!walls[k]) {
				continue;
			}
			int next = (k + 1) % count;
			float x = -(corners[next * 2 + 1] - corners[k * 2 + 1]);
			float y = corners[next * 2] - corners[k * 2];
			float length = Math.max((float) Math.sqrt(x * x + y * y), 1.0E-6F);
			float sign = x * (middleX - corners[k * 2]) + y * (middleY - corners[k * 2 + 1]) < 0.0F ? -1.0F : 1.0F;
			for (int corner : new int[] { k, next }) {
				ring[corner * 2] += x / length * sign * wide;
				ring[corner * 2 + 1] += y / length * sign * wide;
			}
		}
		return ring;
	}
}
