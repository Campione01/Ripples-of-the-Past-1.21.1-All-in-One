package rotp.core.impl.powers.hamon.sunburst.client;

import java.util.Arrays;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.core.client.entityrender.HumanoidPlayerModel;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Box;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Face;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Part;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;

/**
 * What the cracks need to know of every pixel of a picture that lies on a body: where on the body it is, how far the next
 * cracks are, and some noise that stays with the place. The picture is laid out as the texture it lies over, be it a skin,
 * armour or clothes. Worked out once, some ten milliseconds' work, for a thread of its own.
 */
final class CrackField {
	/**
	 * What is worn stands off the skin; its cracks are those of the skin so far under it, in texels. The widest gap is that of
	 * armour, which has only wide arms, on a slim one.
	 */
	private static final float STANDS_OFF = 2.25F;
	private static final int SMALLEST_LAYOUT = 32;
	private static final int LARGEST_LAYOUT = 128;

	final int width;
	final int height;
	final int count;
	/** Each one's place in the picture, and that of the skin's outer layer over it, null where there is no such layer. */
	final int[] at;
	@Nullable
	final int[] outer;
	final byte[] part;
	/** All the parts it is drawn on, as bits by their number: the left arm and leg of armour are mirror images of the right ones. */
	private final byte[] sharing;
	final float[] x;
	final float[] y;
	final float[] z;
	/** Texels to the next long crack and to the next hairline, and how strong that long crack is (0 to 1). */
	final float[] crack;
	final float[] hairline;
	final float[] strong;
	/** A chance of its plate's own, 0 to 1. */
	final float[] plate;
	final float[] widthNoise;
	final float[] fineNoise;
	final float[] lateNoise;
	final float[] flameNoise;

	private CrackField(SunburstPlan plan, Places places, @Nullable int[] outer) {
		width = places.width;
		height = places.height;
		count = places.count;
		at = Arrays.copyOf(places.at, count);
		this.outer = outer;
		part = Arrays.copyOf(places.part, count);
		sharing = new byte[count];
		for (int i = 0; i < count; i++) {
			sharing[i] = places.sharing[at[i]];
		}
		x = Arrays.copyOf(places.x, count);
		y = Arrays.copyOf(places.y, count);
		z = Arrays.copyOf(places.z, count);
		crack = new float[count];
		hairline = new float[count];
		strong = new float[count];
		plate = new float[count];
		widthNoise = new float[count];
		fineNoise = new float[count];
		lateNoise = new float[count];
		flameNoise = new float[count];
		SunburstPlan.Borders[] borders = new SunburstPlan.Borders[Part.ALL.length];
		for (Part each : Part.ALL) {
			borders[each.ordinal()] = plan.borders(each);
		}
		for (int i = 0; i < count; i++) {
			describe(i, borders[part[i]]);
		}
	}

	/** Whether the pixel is drawn on that part of the body. */
	boolean isFor(int i, Part on) {
		return (sharing[i] & 1 << on.ordinal()) != 0;
	}

	private void describe(int i, SunburstPlan.Borders borders) {
		float px = x[i];
		float py = y[i];
		float pz = z[i];
		// the cracks bend a little; the plates' own edges, which the pieces have, are straight
		float bend = 0.40F;
		borders.find(px + (SunburstPlan.noise(px * bend, py * bend, pz * bend, 3) - 0.5F) * 0.7F,
				py + (SunburstPlan.noise(px * bend, py * bend, pz * bend, 4) - 0.5F) * 0.7F,
				pz + (SunburstPlan.noise(px * bend, py * bend, pz * bend, 5) - 0.5F) * 0.7F);
		crack[i] = borders.crack;
		hairline[i] = borders.hairline;
		strong[i] = borders.strong;
		plate[i] = SunburstPlan.hash(borders.plate, part[i], 0, 5);
		widthNoise[i] = SunburstPlan.noise(px * 0.24F, py * 0.24F, pz * 0.24F, 21);
		fineNoise[i] = SunburstPlan.noise(px * 1.9F, py * 1.9F, pz * 1.9F, 22);
		lateNoise[i] = SunburstPlan.noise(px * 0.9F, py * 0.9F, pz * 0.9F, 23);
		flameNoise[i] = SunburstPlan.noise(px * 1.3F, py * 0.55F, pz * 1.3F, 24);
	}

	/** The skin's two layers, which share all but their colours. */
	static CrackField ofSkin(SunburstPlan plan) {
		int size = SunburstPlan.SKIN * SunburstPlan.SUB;
		Places places = new Places(size, size);
		int[] outer = new int[size * size];
		for (Part part : Part.ALL) {
			Box box = plan.boxes[part.ordinal()];
			for (Face face : box.faces()) {
				for (int row = 0; row < face.height() * SunburstPlan.SUB; row++) {
					for (int column = 0; column < face.width() * SunburstPlan.SUB; column++) {
						int u = face.u() * SunburstPlan.SUB + column;
						int v = face.v() * SunburstPlan.SUB + row;
						outer[places.count] = (v + (box.v2() - box.v()) * SunburstPlan.SUB) * size + u + (box.u2() - box.u()) * SunburstPlan.SUB;
						places.add(v * size + u, part, face.point((column + 0.5F) / SunburstPlan.SUB, (row + 0.5F) / SunburstPlan.SUB));
					}
				}
			}
		}
		return new CrackField(plan, places, Arrays.copyOf(outer, places.count));
	}

	/** Armour, clothes or whatever else is worn as a model with a body's parts, laid out as its own texture. */
	static CrackField ofWorn(SunburstPlan plan, HumanoidModel<?> model, Size size) {
		Places places = new Places(size.width, size.height);
		eachPolygon(model, (part, corners) -> places.fill(plan, part, corners));
		return new CrackField(plan, places, null);
	}

	/** The size of the pictures for a worn model: as many pixels to its texel as the skin's have. */
	record Size(int width, int height) {
		/** @return null for a model without boxes */
		@Nullable
		static Size of(HumanoidModel<?> model) {
			Longest across = new Longest();
			Longest down = new Longest();
			eachPolygon(model, (part, corners) -> {
				for (int k = 0; k < corners.length; k++) {
					Corner from = corners[k];
					Corner to = corners[(k + 1) % corners.length];
					float length = from.place.distance(to.place);
					float u = Math.abs(to.u - from.u);
					float v = Math.abs(to.v - from.v);
					if (u > 1.0E-4F && v < 1.0E-4F) {
						across.offer(length, u);
					}
					else if (v > 1.0E-4F && u < 1.0E-4F) {
						down.offer(length, v);
					}
				}
			});
			return across.length == 0.0F || down.length == 0.0F ? null
					: new Size(across.layout() * SunburstPlan.SUB, down.layout() * SunburstPlan.SUB);
		}
	}

	/** The longest edge along one side of the layout: armour is inflated, and that one the least for its length. */
	private static final class Longest {
		private float length;
		private float share;

		private void offer(float length, float share) {
			if (length > this.length) {
				this.length = length;
				this.share = share;
			}
		}

		/** The side of the layout in texels, a power of two. */
		private int layout() {
			int power = (int) Math.round(Math.log(length / share) / Math.log(2.0));
			return Math.clamp(1 << Math.clamp(power, 0, 16), SMALLEST_LAYOUT, LARGEST_LAYOUT);
		}
	}

	/** A corner of a model's polygon, in texels from the pivot of the body part it hangs on. */
	private record Corner(Vector3f place, float u, float v) {}

	private static void eachPolygon(HumanoidModel<?> model, BiConsumer<Part, Corner[]> out) {
		each(Part.HEAD, model.head, out);
		each(Part.HEAD, model.hat, out);
		each(Part.BODY, model.body, out);
		each(Part.RIGHT_ARM, model.rightArm, out);
		each(Part.LEFT_ARM, model.leftArm, out);
		each(Part.RIGHT_LEG, model.rightLeg, out);
		each(Part.LEFT_LEG, model.leftLeg, out);
		if (model instanceof HumanoidPlayerModel<?> own) {
			each(Part.RIGHT_ARM, own.rightArmSlim, out);
			each(Part.LEFT_ARM, own.leftArmSlim, out);
		}
	}

	private static void each(Part part, ModelPart model, BiConsumer<Part, Corner[]> out) {
		each(part, model, new Matrix4f(), out);
	}

	private static void each(Part part, ModelPart model, Matrix4f toPart, BiConsumer<Part, Corner[]> out) {
		for (ModelPart.Cube cube : model.cubes) {
			for (ModelPart.Polygon polygon : cube.polygons) {
				if (polygon == null || polygon.vertices.length < 3) {
					continue;
				}
				Corner[] corners = new Corner[polygon.vertices.length];
				for (int k = 0; k < corners.length; k++) {
					ModelPart.Vertex vertex = polygon.vertices[k];
					corners[k] = new Corner(toPart.transformPosition(vertex.pos, new Vector3f()), vertex.u, vertex.v);
				}
				out.accept(part, corners);
			}
		}
		for (ModelPart child : model.children.values()) {
			// as it was made: how it swings now is the drawing's business
			PartPose rest = child.getInitialPose();
			each(part, child, new Matrix4f(toPart).translate(rest.x, rest.y, rest.z).rotateZYX(rest.zRot, rest.yRot, rest.xRot), out);
		}
	}

	/** The pixels found so far. */
	private static final class Places {
		private final int width;
		private final int height;
		/** By place in the picture: the parts drawn from it, as bits. */
		private final byte[] sharing;
		private final int[] at;
		private final byte[] part;
		private final float[] x;
		private final float[] y;
		private final float[] z;
		private int count;

		private Places(int width, int height) {
			this.width = width;
			this.height = height;
			int size = width * height;
			sharing = new byte[size];
			at = new int[size];
			part = new byte[size];
			x = new float[size];
			y = new float[size];
			z = new float[size];
		}

		private void add(int pixel, Part part, Vector3f place) {
			boolean taken = sharing[pixel] != 0;
			sharing[pixel] |= (byte) (1 << part.ordinal());
			if (taken) {
				return;	// the first one has the say
			}
			at[count] = pixel;
			this.part[count] = (byte) part.ordinal();
			x[count] = place.x;
			y[count] = place.y;
			z[count] = place.z;
			count++;
		}

		private void fill(SunburstPlan plan, Part part, Corner[] corners) {
			Corner origin = corners[0];
			Corner across = corners[1];
			Corner down = corners[corners.length - 1];
			float acrossU = (across.u - origin.u) * width;
			float acrossV = (across.v - origin.v) * height;
			float downU = (down.u - origin.u) * width;
			float downV = (down.v - origin.v) * height;
			float area = acrossU * downV - acrossV * downU;
			if (Math.abs(area) < 1.0E-3F) {
				return;
			}
			float left = Float.MAX_VALUE;
			float right = -Float.MAX_VALUE;
			float top = Float.MAX_VALUE;
			float bottom = -Float.MAX_VALUE;
			for (Corner corner : corners) {
				left = Math.min(left, corner.u * width);
				right = Math.max(right, corner.u * width);
				top = Math.min(top, corner.v * height);
				bottom = Math.max(bottom, corner.v * height);
			}
			for (int row = Math.max(Mth.floor(top), 0); row < Math.min(Mth.ceil(bottom), height); row++) {
				for (int column = Math.max(Mth.floor(left), 0); column < Math.min(Mth.ceil(right), width); column++) {
					float u = column + 0.5F - origin.u * width;
					float v = row + 0.5F - origin.v * height;
					float s = (u * downV - v * downU) / area;
					float t = (acrossU * v - acrossV * u) / area;
					if (s < 0.0F || t < 0.0F || s > 1.0F || t > 1.0F || corners.length == 3 && s + t > 1.0F) {
						continue;
					}
					Vector3f place = new Vector3f(origin.place).lerp(across.place, s)
							.add(new Vector3f(down.place).sub(origin.place).mul(t));
					add(row * width + column, part, plan.onSkin(part, place, STANDS_OFF));
				}
			}
		}
	}
}
