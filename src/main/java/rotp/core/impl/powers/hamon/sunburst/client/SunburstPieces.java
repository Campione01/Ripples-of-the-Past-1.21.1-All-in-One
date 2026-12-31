package rotp.core.impl.powers.hamon.sunburst.client;

import java.util.List;
import java.util.function.Predicate;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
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
 * What an undead body breaks into: the plates its cracks have shown. The large pieces, many plates joined, are broken shells:
 * bleached skin outside, a thin white-hot line along the cut, a break from salmon to deep dark red; most drift round until
 * their outside is seen. The crumbs are small cut stones. They drift apart, hang and sink, and shrink away to embers.
 */
final class SunburstPieces {
	/** Seconds after which nothing of them is left. */
	static final float LIFE = 0.95F;
	private static final float DRAG = 4.5F;
	/** How far the walls go towards the piece's point, and how deep the inside's middle lies on the way there. */
	private static final float SHELL_WALL = 0.16F;
	private static final float SHELL_HEART = 0.13F;
	private static final float CRUMB_WALL = 0.42F;
	private static final float CRUMB_HEART = 0.62F;
	private static final float SHELL_RIM_TEXELS = 0.145F;
	private static final float CRUMB_RIM_TEXELS = 0.095F;
	/** A large piece turns its outside to the viewer in this time, but not altogether, and not every one from the far side. */
	private static final float TURNING_SECONDS = 0.22F;
	private static final float TURNED = 0.85F;
	private static final float FAR_SIDE = -0.2F;
	private static final float FAR_SIDE_STAYS_BELOW = 0.1F;

	// free corner of the skin's layout: four columns two texels wide, 16 texels high
	private static final int INSIDE_U = 56;
	private static final int INSIDE_V = 16;
	private static final int INSIDE_ROWS = 16;

	private enum Inside {
		HOT_WALL(new float[][] { rgb(0xFFF2D8), rgb(0xF6B89A), rgb(0xE07A62), rgb(0xB5382C), rgb(0x6E1612) }, 0.0F, 0.06F, 0.22F, 0.55F, 1.0F),
		COLD_WALL(new float[][] { rgb(0xC9B896), rgb(0xC9B896) }, 0.0F, 1.0F),
		HOT_BACK(new float[][] { rgb(0xC4584A), rgb(0x962A20), rgb(0x6A1511), rgb(0x430C0B) }, 0.0F, 0.25F, 0.60F, 1.0F),
		COLD_BACK(new float[][] { rgb(0xB7A788), rgb(0xB7A788) }, 0.0F, 1.0F);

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

	/** The burst's light is on its pieces until the first of these, and gone at the second: from then on they are as dark as the place. */
	private static final float LIT_UNTIL_SECONDS = 0.40F;
	private static final float UNLIT_FROM_SECONDS = 0.66F;
	private static final float BURST_BLOCK_LIGHT = 13.0F;
	/**
	 * No more of the game's block light for anything here. Shader packs take 15 for a lamp and let it bloom, or leave the light of
	 * an entity's place out altogether, so what shines or is lit by the burst is drawn over the pieces by ourselves (Shine).
	 */
	private static final float MOST_BLOCK_LIGHT = 14.0F;
	/** The burst lights the outside as the game does by night with that block light: so much of its colour, and on a side away from both lights less. */
	private static final float LIT = 0.92F;
	private static final float SHADED = 0.4F;
	private static final Vector3f[] FROM_ABOVE = { new Vector3f(0.2F, 1.0F, -0.7F).normalize(), new Vector3f(-0.2F, 1.0F, 0.7F).normalize() };
	/** At most so many times as bright as the outside beside it is a hot cut edge. */
	private static final float RIM_TO_OUTSIDE = 1.5F;
	/** What is left of the break's brightness right under the cut edge when the burst's light has gone. */
	private static final float COOLED_EDGE = 0.55F;
	/** So far before the piece its light is laid, to pass for its surface: a pack shakes the picture by up to a pixel. */
	private static final float LAID_BEFORE_BLOCKS = 0.01F;
	private static final float LAID_BEFORE_PER_BLOCK = 0.006F;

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

	/**
	 * Where the flight takes place: the limbs' own spaces as they were, what the pieces fly from and fall on, and where the
	 * viewer was when it began.
	 *
	 * @param ownHands whether the viewer sees his own hands fly: none of their large pieces shows only the break
	 */
	record Flight(Limbs limbs, Vector3f middle, float floor, Vector3f push, Vector3f viewer, boolean ownHands) {}

	/**
	 * The light on the pieces and in them, laid over them as bright as it is to be seen, whoever draws the pieces themselves.
	 *
	 * @param burst how much of the burst's light there is, 0 to 1
	 * @param outside how much of it is seen on their outside: none where the place is as bright
	 */
	private record Shine(float burst, float outside, VertexConsumer vertices) {
		private void vertex(Vector3f place, float r, float g, float b, float alpha, float u, float v) {
			float distance = place.length();
			float before = Math.min(LAID_BEFORE_BLOCKS + LAID_BEFORE_PER_BLOCK * distance, distance * 0.5F);
			LightBrush.vertex(vertices, new Vector3f(place).mul(distance > 0.0F ? 1.0F - before / distance : 1.0F),
					r * alpha, g * alpha, b * alpha, alpha, u, v);
		}
	}

	/** How much of the burst's light is on the pieces, 1 for all of it. */
	static float burstLight(float seconds) {
		return CrackPainter.smooth(UNLIT_FROM_SECONDS, LIT_UNTIL_SECONDS, seconds);
	}

	/**
	 * @param seconds since the body broke
	 * @param light the light of the place
	 * @param darkness how much the place lacks the light of day, 0 to 1
	 * @param fine whether rims and insides can be told from here
	 * @param shine takes the light that is laid over them, of the type SunburstLightType.surface
	 */
	static void draw(List<Piece> pieces, Predicate<Part> parts, Flight flight, float seconds, int light, float darkness, boolean fine,
			VertexConsumer vertices, VertexConsumer shine, LightBrush brush) {
		float burst = burstLight(seconds);
		Shine laidOver = new Shine(burst, burst * darkness, shine);
		int own = Math.round(Math.min(Math.max(LightTexture.block(light), BURST_BLOCK_LIGHT * burst), MOST_BLOCK_LIGHT) * 16.0F)
				| LightTexture.sky(light) << 20;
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
			turn.transform(SunburstPlan.directionOnModel(piece.normal()), out).normalize();
			Matrix3f turned = piece.large() ? towardsViewer(out, new Vector3f(flight.viewer).sub(at), chance, flight.ownHands, seconds)
					: new Matrix3f();
			out.mul(0.75F).fma(0.70F, away).add(chance[0] * 0.40F, chance[1] * 0.40F, chance[2] * 0.40F);
			float speed = (piece.large() ? 1.65F : 1.55F + 0.75F / (0.5F + piece.area() / 8.0F)) * (1.0F + 0.30F * chance[3]);
			float flown = speed * (1.0F - (float) Math.exp(-DRAG * seconds)) / DRAG * 1.7F;
			float pushed = 1.0F - (float) Math.exp(-3.0F * seconds);
			at.fma(flown, out).fma(pushed, flight.push);
			at.y = Math.max(at.y - (piece.large() ? 1.05F : 1.5F) * seconds * seconds * 0.5F, flight.floor);
			float degrees = seconds * (piece.large() ? 45.0F : 190.0F);
			Matrix3f spin = new Matrix3f().rotateZYX((float) Math.toRadians(chance[6] * degrees), (float) Math.toRadians(chance[5] * degrees),
					(float) Math.toRadians(chance[4] * degrees)).mul(turned);
			float hot = piece.large() ? 1.0F - 0.25F * CrackPainter.smooth(0.3F, 0.8F, seconds) : chance[8] > 0.55F ? 0.75F : 0.0F;
			hot = Math.max(hot, CrackPainter.smooth(0.75F, 0.25F, size));
			Matrix3f shape = new Matrix3f(limb).mulLocal(spin).scale(size);
			new Stone(piece, shape, spin.mul(turn), at, hot > 0.4F, own, fine, vertices, laidOver).draw();
			if (hot > 0.5F) {
				float glow = 0.26F * Math.min(hot, 1.0F) * (piece.large() ? 1.0F : 0.6F);
				brush.glow(LightBrush.Cell.SOFT, at, (0.022F + 0.0085F * (float) Math.sqrt(piece.area()) * size) * 2.6F,
						glow, glow * 0.17F, glow * 0.11F, -0.06F);
			}
		}
	}

	/** The turn a large piece has made by now to show its outside, whose direction it was at first. */
	private static Matrix3f towardsViewer(Vector3f outside, Vector3f viewer, float[] chance, boolean ownHands, float seconds) {
		if (viewer.lengthSquared() < 1.0E-8F) {
			return new Matrix3f();
		}
		viewer.normalize();
		if (!ownHands && outside.dot(viewer) <= FAR_SIDE && chance[8] <= FAR_SIDE_STAYS_BELOW) {
			return new Matrix3f();
		}
		float askew = ownHands ? 0.45F : 0.75F;
		viewer.add(chance[4] * askew, chance[5] * askew, chance[6] * askew);
		float turned = TURNED * CrackPainter.smooth(0.0F, TURNING_SECONDS, seconds);
		return new Matrix3f().rotation(new Quaternionf().slerp(new Quaternionf().rotationTo(outside, viewer), turned));
	}

	private record Stone(Piece piece, Matrix3f shape, Matrix3f normals, Vector3f at, boolean hot, int light, boolean fine, VertexConsumer vertices,
			Shine shine) {
		private Vector3f put(Vector3f place) {
			return shape.transform(SunburstPlan.onModel(piece.part(), place).sub(SunburstPlan.onModel(piece.part(), piece.centre()))).add(at);
		}

		private void draw() {
			float wallDepth = piece.large() ? SHELL_WALL : CRUMB_WALL;
			Vector3f heart = put(new Vector3f(piece.centre()).lerp(piece.point(), piece.large() ? SHELL_HEART : CRUMB_HEART));
			float wide = piece.large() ? SHELL_RIM_TEXELS : CRUMB_RIM_TEXELS;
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
				float lit = shade(normal);
				boolean outsideSeen = normal.dot(outer[0]) < 0.0F;
				for (int k = 1; k < count - 1; k += 2) {
					for (int corner : new int[] { 0, k, k + 1, Math.min(k + 2, count - 1) }) {
						skin(face, ring, inner, corner, normal, lit, outsideSeen);
					}
				}
				Vector3f middle = new Vector3f();
				for (Vector3f corner : outer) {
					middle.fma(1.0F / count, corner);
				}
				for (int k = 0; k < count; k++) {
					if (!sheet.walls()[k]) {
						continue;
					}
					int next = (k + 1) % count;
					Vector3f deep = put(face.point(corners[k * 2], corners[k * 2 + 1]).lerp(piece.point(), wallDepth));
					Vector3f nextDeep = put(face.point(corners[next * 2], corners[next * 2 + 1]).lerp(piece.point(), wallDepth));
					Vector3f side = new Vector3f(deep).sub(outer[k]).cross(new Vector3f(outer[next]).sub(outer[k]));
					if (side.lengthSquared() < 1.0E-12F) {
						continue;
					}
					side.normalize();
					if (fine) {
						int rim = hot ? HOT_RIM : COLD_RIM;
						float u = (INSIDE_U + 0.5F) / SunburstPlan.SKIN;
						float v = (INSIDE_V + INSIDE_ROWS + 0.5F) / SunburstPlan.SKIN;
						for (Vector3f corner : new Vector3f[] { outer[k], outer[next], inner[next], inner[k] }) {
							vertex(corner, rim, u, v, normal);
							if (outsideSeen) {
								// the cut edge cools with the burst's light: it is never a bright line round a dark piece
								float bright = hot ? Math.min(RIM_TO_OUTSIDE * lit, 1.0F) : lit;
								shine(corner, (rim >> 16 & 0xFF) / 255.0F * bright, (rim >> 8 & 0xFF) / 255.0F * bright, (rim & 0xFF) / 255.0F * bright,
										hot ? shine.burst : shine.outside, u, v);
							}
						}
					}
					Inside wall = hot ? Inside.HOT_WALL : Inside.COLD_WALL;
					inside(wall, side, new Vector3f(outer[k]).lerp(outer[next], 0.5F).sub(middle), outer[k], outer[next], nextDeep, deep);
					if (fine) {
						Vector3f behind = new Vector3f(normal).negate();
						inside(hot ? Inside.HOT_BACK : Inside.COLD_BACK, behind, behind, deep, nextDeep, heart, heart);
					}
				}
			}
		}

		private void skin(Face face, float[] ring, Vector3f[] places, int k, Vector3f normal, float lit, boolean seen) {
			float u = (Math.clamp(ring[k * 2], 0.02F, face.width() - 0.02F) + face.u()) / SunburstPlan.SKIN;
			float v = (Math.clamp(ring[k * 2 + 1], 0.02F, face.height() - 0.02F) + face.v()) / SunburstPlan.SKIN;
			vertex(places[k], -1, u, v, normal);
			if (seen) {
				shine(places[k], lit, lit, lit, shine.outside, u, v);
			}
		}

		/** A side of the break, its first two corners at the upper end of its colours. {@code outward}: roughly away from the piece. */
		private void inside(Inside colours, Vector3f normal, Vector3f outward, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
			Vector3f side = new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
			boolean seen = side.dot(outward) * side.dot(a) < 0.0F;
			float shaded = side.dot(outward) < 0.0F ? shade(side.negate().normalize()) : shade(side.normalize());
			int corner = 0;
			for (Vector3f place : new Vector3f[] { a, b, c, d }) {
				boolean upper = corner++ < 2;
				float v = Inside.v(upper ? 0.0F : 1.0F);
				vertex(place, -1, colours.u(), v, normal);
				if (seen) {
					// what is molten has no shaded side, and glows on when the burst is over
					float bright = !hot ? shaded : upper && colours == Inside.HOT_WALL ? CrackPainter.lerp(COOLED_EDGE, 1.0F, shine.burst) : 1.0F;
					shine(place, bright, bright, bright, hot ? 1.0F : shine.outside, colours.u(), v);
				}
			}
		}

		private void shine(Vector3f place, float r, float g, float b, float alpha, float u, float v) {
			if (alpha > 0.0F) {
				shine.vertex(place, r, g, b, alpha, u, v);
			}
		}

		private void vertex(Vector3f place, int argb, float u, float v, Vector3f normal) {
			vertices.addVertex(place.x, place.y, place.z, argb, u, v, OverlayTexture.NO_OVERLAY, light, normal.x, normal.y, normal.z);
		}
	}

	private static float shade(Vector3f normal) {
		float light = 0.0F;
		for (Vector3f from : FROM_ABOVE) {
			light += Math.max(from.dot(normal), 0.0F);
		}
		return LIT * CrackPainter.lerp(SHADED, 1.0F, Math.min(light, 1.0F));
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
