package rotp.core.client.entityrender.parsemodel;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

import org.joml.Vector3f;

import rotp.core.client.entityrender.parsemodel.ParseModEntityModel.ModelFormat;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;

/**
 * Bakes small models of every box format as the game does and lays each face beside vanilla's own cube of the same place and
 * size: the two sides of a flat box stand 0.02 px apart, each on the side it looks to, and all else is where it was.
 */
public final class FlatBoxSidesSmokeTest {
	private enum BoxFormat { GECKO_BOX, GECKO_BOX_MIRRORED, GECKO_PER_FACE, GENERIC }

	private static final int TEXTURE_PX = 64;
	private static final float[] ORIGIN = {3, 5, -7};
	private static final float[] SIZE = {4, 6, 2};
	private static final int BOX_U = 8;
	private static final int BOX_V = 16;
	private static final float HALF_GAP_PX = 0.01F;
	private static final Set<Direction> ALL = EnumSet.allOf(Direction.class);
	private static int checks;

	private FlatBoxSidesSmokeTest() {}

	public static void main(String[] args) {
		for (BoxFormat format : BoxFormat.values()) {
			verify(format, SIZE, 0, ALL, -1);
			for (Direction.Axis axis : Direction.Axis.values()) {
				float[] flat = SIZE.clone();
				flat[axis.ordinal()] = 0;
				verify(format, flat, 0, ALL, axis.ordinal());
				verify(format, flat, 0.25F, ALL, -1);
				float[] line = flat.clone();
				line[(axis.ordinal() + 1) % 3] = 0;
				verify(format, line, 0, ALL, -1);
				if (format == BoxFormat.GECKO_PER_FACE || format == BoxFormat.GENERIC) {
					Set<Direction> sides = EnumSet.noneOf(Direction.class);
					for (Direction direction : Direction.values()) {
						if (direction.getAxis() == axis) {
							sides.add(direction);
							verify(format, flat, 0, EnumSet.complementOf(EnumSet.of(direction)), -1);
						}
					}
					verify(format, flat, 0, sides, axis.ordinal());
				}
			}
		}
		System.out.println("Flat box sides smoke test passed (" + checks + " checks)");
	}

	/** @param movedAxis the axis, 0 to 2, whose two sides stand apart, or -1 where nothing moves */
	private static void verify(BoxFormat format, float[] size, float inflate, Set<Direction> listed, int movedAxis) {
		String what = String.format(Locale.ROOT, "%s %.0fx%.0fx%.0f inflate %.2f faces %s: ", format, size[0], size[1], size[2],
				inflate, listed);
		boolean generic = format == BoxFormat.GENERIC;
		boolean mirrored = format == BoxFormat.GECKO_BOX_MIRRORED;
		ModelPart.Cube baked = ParseModEntityModel.parse(generic ? genericModel(size, inflate, listed) : geckoModel(format, size, inflate, listed),
				generic ? ModelFormat.GENERIC : ModelFormat.GECKO).bakeRoot().getChild("bone").cubes.getFirst();
		ModelPart.Cube vanilla = new ModelPart.Cube(BOX_U, BOX_V, generic ? -ORIGIN[0] - size[0] : ORIGIN[0], -ORIGIN[1] - size[1],
				ORIGIN[2], size[0], size[1], size[2], inflate, inflate, inflate, mirrored, TEXTURE_PX, TEXTURE_PX, ALL);
		check(baked.minX == vanilla.minX && baked.minY == vanilla.minY && baked.minZ == vanilla.minZ && baked.maxX == vanilla.maxX
				&& baked.maxY == vanilla.maxY && baked.maxZ == vanilla.maxZ, what + "the cube's own bounds changed");
		check(baked.polygons.length == listed.size(), what + "baked " + baked.polygons.length + " faces");

		Vector3f[] sides = new Vector3f[2];
		for (ModelPart.Polygon face : baked.polygons) {
			Direction looks = Direction.getNearest(face.normal.x(), face.normal.y(), face.normal.z());
			Direction name = looks.getAxis() == Direction.Axis.Z ? looks : looks.getOpposite();
			check(listed.contains(name), what + "a face nobody listed looks " + looks);
			ModelPart.Polygon still = faceTo(vanilla, looks);
			boolean moved = looks.getAxis().ordinal() == movedAxis;
			for (int corner = 0; corner < 4; corner++) {
				ModelPart.Vertex at = face.vertices[corner];
				Vector3f expected = new Vector3f(still.vertices[corner].pos);
				if (moved) {
					expected.add(looks.getStepX() * HALF_GAP_PX, looks.getStepY() * HALF_GAP_PX, looks.getStepZ() * HALF_GAP_PX);
				}
				check(moved ? at.pos.equals(expected, 1.0E-6F) : at.pos.equals(expected),
						what + looks + " corner " + corner + " at " + at.pos + ", not at " + expected);
				float u = still.vertices[corner].u;
				float v = still.vertices[corner].v;
				if (format == BoxFormat.GECKO_PER_FACE || generic) {
					float[] uv = uv(name);
					// a file's up and down faces are written turned round in the generic format
					boolean turned = generic && looks.getAxis() == Direction.Axis.Y;
					u = (corner == 0 || corner == 3) != turned ? uv[2] / TEXTURE_PX : uv[0] / TEXTURE_PX;
					v = corner < 2 != turned ? uv[1] / TEXTURE_PX : uv[3] / TEXTURE_PX;
				}
				check(at.u == u && at.v == v, what + looks + " corner " + corner + " shows another texel: " + at.u + ", " + at.v);
			}
			if (moved) {
				sides[looks.getAxisDirection().ordinal()] = face.vertices[0].pos;
			}
		}
		if (movedAxis >= 0) {
			float apart = sides[Direction.AxisDirection.POSITIVE.ordinal()].get(movedAxis)
					- sides[Direction.AxisDirection.NEGATIVE.ordinal()].get(movedAxis);
			check(Math.abs(apart - 0.02F) < 2.0E-6F, what + "the sides stand " + apart + " px apart");
		}
	}

	private static ModelPart.Polygon faceTo(ModelPart.Cube cube, Direction looks) {
		for (ModelPart.Polygon face : cube.polygons) {
			if (face.normal.dot(looks.getStepX(), looks.getStepY(), looks.getStepZ()) > 0.5F) {
				return face;
			}
		}
		throw new AssertionError("vanilla's cube has no face that looks " + looks);
	}

	/** A texture area of its own for each face, {u0, v0, u1, v1} in texture pixels. */
	private static float[] uv(Direction name) {
		float start = 8 * name.ordinal();
		return new float[] {start, start + 1, start + 5, start + 4};
	}

	private static JsonObject geckoModel(BoxFormat format, float[] size, float inflate, Set<Direction> listed) {
		JsonObject cube = new JsonObject();
		cube.add("origin", numbers(ORIGIN));
		cube.add("size", numbers(size));
		cube.addProperty("inflate", inflate);
		cube.addProperty("mirror", format == BoxFormat.GECKO_BOX_MIRRORED);
		if (format == BoxFormat.GECKO_PER_FACE) {
			JsonObject faces = new JsonObject();
			for (Direction name : listed) {
				float[] uv = uv(name);
				JsonObject face = new JsonObject();
				face.add("uv", numbers(uv[0], uv[1]));
				face.add("uv_size", numbers(uv[2] - uv[0], uv[3] - uv[1]));
				faces.add(name.getName(), face);
			}
			cube.add("uv", faces);
		}
		else {
			JsonArray uv = new JsonArray();
			uv.add(BOX_U);
			uv.add(BOX_V);
			cube.add("uv", uv);
		}
		JsonObject bone = new JsonObject();
		bone.addProperty("name", "bone");
		bone.add("pivot", numbers(0, 0, 0));
		bone.add("cubes", array(cube));
		JsonObject description = new JsonObject();
		description.addProperty("texture_width", TEXTURE_PX);
		description.addProperty("texture_height", TEXTURE_PX);
		JsonObject geometry = new JsonObject();
		geometry.add("description", description);
		geometry.add("bones", array(bone));
		JsonObject model = new JsonObject();
		model.add("minecraft:geometry", array(geometry));
		return model;
	}

	private static JsonObject genericModel(float[] size, float inflate, Set<Direction> listed) {
		String uuid = "00000000-0000-0000-0000-000000000001";
		JsonObject cube = new JsonObject();
		cube.addProperty("type", "cube");
		cube.addProperty("uuid", uuid);
		cube.add("from", numbers(ORIGIN));
		cube.add("to", numbers(ORIGIN[0] + size[0], ORIGIN[1] + size[1], ORIGIN[2] + size[2]));
		cube.addProperty("inflate", inflate);
		JsonObject faces = new JsonObject();
		for (Direction name : listed) {
			JsonObject face = new JsonObject();
			face.add("uv", numbers(uv(name)));
			face.addProperty("texture", 0);
			faces.add(name.getName(), face);
		}
		cube.add("faces", faces);
		JsonArray children = new JsonArray();
		children.add(uuid);
		JsonObject group = new JsonObject();
		group.addProperty("name", "bone");
		group.add("origin", numbers(0, 0, 0));
		group.add("children", children);
		JsonObject resolution = new JsonObject();
		resolution.addProperty("width", TEXTURE_PX);
		resolution.addProperty("height", TEXTURE_PX);
		JsonObject model = new JsonObject();
		model.add("resolution", resolution);
		model.add("elements", array(cube));
		model.add("outliner", array(group));
		return model;
	}

	private static JsonArray array(JsonObject only) {
		JsonArray array = new JsonArray();
		array.add(only);
		return array;
	}

	private static JsonArray numbers(float... values) {
		JsonArray array = new JsonArray();
		for (float value : values) {
			array.add(value);
		}
		return array;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
		checks++;
	}
}
