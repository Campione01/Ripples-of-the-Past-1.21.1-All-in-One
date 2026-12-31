package rotp.core.impl.powers.hamon.sunburst.client;

import java.io.IOException;
import java.io.Reader;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.core.core.JojoMod;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.Util;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;

/**
 * Where an undead body cracks and into what it breaks: one plan per arm width, the same for the cracks on the skin and for the
 * pieces that fly at the end. The skin's boxes are cut into plates (the cells of "seeds"); plates of one group are parted by
 * hairlines, groups by long cracks. Places are in skin texels with y up and the face towards +z, the right arm at -x; what
 * they are on the model says {@link #onModel}.
 */
final class SunburstPlan {
	/** Crack pixels along one skin texel. */
	static final int SUB = 4;
	/** Skin texels along the picture. */
	static final int SKIN = 64;
	static final int SIZE = SKIN * SUB;
	/** What was worked out for a worn model is kept so long after it was last asked for. */
	private static final Duration WORN_KEPT = Duration.ofMinutes(5);

	enum Part {
		HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG;

		static final Part[] ALL = values();
	}

	/** A side of a box: its upper left corner as the picture lies on it, the ways across and down, and its place in the skin. */
	record Face(Vector3f corner, Vector3f across, Vector3f down, Vector3f normal, int width, int height, int u, int v) {
		Vector3f point(float a, float b) {
			return new Vector3f(across).mul(a).add(down.x * b, down.y * b, down.z * b).add(corner);
		}
	}

	/** One box of the body with its six faces (right, front, left, back, top, bottom). {@code u2, v2}: its outer layer. */
	record Box(Vector3f low, Vector3f high, int u, int v, int u2, int v2, List<Face> faces) {}

	/** A place where light breaks out of the body. */
	record Site(Part part, Face face, Vector3f place, float opensAt, float holeTexels, float aside, float up, float thickness, int strands) {}

	/** One side of a piece: a polygon on a face of the box; {@code walls}: which of its edges are the piece's own outline. */
	record Sheet(Face face, float[] corners, boolean[] walls) {
		int count() {
			return walls.length;
		}
	}

	/** {@code chance}: nine numbers from -1 to 1 that make its flight its own. */
	record Piece(Part part, boolean large, float area, Vector3f centre, Vector3f normal, Vector3f point, float[] chance, List<Sheet> sheets) {}

	/** A corner where cracks meet: a thin beam can come out of it. */
	record Corner(Part part, Face face, float a, float b) {}

	private record Plates(int hashSeed, float stretch, float[] seeds, int[] groups) {}

	private static final Vector3f[] PIVOTS = {
			new Vector3f(0, 24, 0), new Vector3f(0, 24, 0), new Vector3f(-5, 22, 0), new Vector3f(5, 22, 0),
			new Vector3f(-2, 12, 0), new Vector3f(2, 12, 0) };
	/** The heights of the waist, the elbows and the knees; a head has no joint. */
	private static final float[] JOINT_HEIGHTS = { Float.NEGATIVE_INFINITY, 18, 18, 18, 6, 6 };

	final Box[] boxes;
	final Site[] sites;
	final List<Piece> pieces = new ArrayList<>();
	final List<Corner> corners = new ArrayList<>();
	private final Plates[] plates = new Plates[Part.ALL.length];
	private final Cache<HumanoidModel<?>, CompletableFuture<CrackField>> worn =
			CacheBuilder.newBuilder().weakKeys().expireAfterAccess(WORN_KEPT).build();
	@Nullable
	private CompletableFuture<CrackField> skin;

	private SunburstPlan(boolean slim, JsonObject json) {
		boxes = boxes(slim);
		sites = sites(boxes);
		for (int i = 0; i < plates.length; i++) {
			JsonObject part = json.getAsJsonArray("plates").get(i).getAsJsonObject();
			float[] groups = floats(part.getAsJsonArray("groups"));
			int[] group = new int[groups.length];
			for (int k = 0; k < group.length; k++) {
				group[k] = (int) groups[k];
			}
			plates[i] = new Plates(part.get("hash_seed").getAsInt(), part.get("stretch").getAsFloat(),
					floats(part.getAsJsonArray("seeds")), group);
		}
		for (JsonElement element : json.getAsJsonArray("pieces")) {
			JsonObject piece = element.getAsJsonObject();
			Part part = Part.ALL[piece.get("part").getAsInt()];
			List<Sheet> sheets = new ArrayList<>();
			for (JsonElement side : piece.getAsJsonArray("sheets")) {
				JsonObject sheet = side.getAsJsonObject();
				float[] walls = floats(sheet.getAsJsonArray("walls"));
				boolean[] wall = new boolean[walls.length];
				for (int k = 0; k < wall.length; k++) {
					wall[k] = walls[k] != 0.0F;
				}
				sheets.add(new Sheet(boxes[part.ordinal()].faces.get(sheet.get("face").getAsInt()),
						floats(sheet.getAsJsonArray("corners")), wall));
			}
			pieces.add(new Piece(part, piece.get("large").getAsBoolean(), piece.get("area").getAsFloat(), vector(piece, "centre"),
					vector(piece, "normal"), vector(piece, "point"), floats(piece.getAsJsonArray("chance")), sheets));
		}
		for (JsonElement element : json.getAsJsonArray("corners")) {
			float[] corner = floats(element.getAsJsonArray());
			Part part = Part.ALL[(int) corner[0]];
			corners.add(new Corner(part, boxes[part.ordinal()].faces.get((int) corner[1]), corner[2], corner[3]));
		}
	}

	static SunburstPlan load(ResourceProvider resources, boolean slim) throws IOException {
		ResourceLocation path = JojoMod.resLoc("sunburst/plan_" + (slim ? "slim" : "wide") + ".json");
		try (Reader reader = resources.openAsReader(path)) {
			return new SunburstPlan(slim, JsonParser.parseReader(reader).getAsJsonObject());
		}
	}

	/** A few crumbs of the trunk and the limbs that come off before the rest. */
	List<Piece> firstPieces() {
		List<Piece> out = new ArrayList<>();
		for (int k = 1; k < pieces.size(); k += 14) {
			if (pieces.get(k).part != Part.HEAD) {
				out.add(pieces.get(k));
			}
		}
		return out;
	}

	// ------------------------------------------------------------------------------------------------ places

	/** The place in the space of the part's own model (its pivot the origin, blocks, y down, the face towards -z). */
	static Vector3f onModel(Part part, Vector3f place) {
		Vector3f pivot = PIVOTS[part.ordinal()];
		return new Vector3f((place.x - pivot.x) / 16.0F, (pivot.y - place.y) / 16.0F, (pivot.z - place.z) / 16.0F);
	}

	static Vector3f directionOnModel(Vector3f direction) {
		return new Vector3f(direction.x, -direction.y, -direction.z);
	}

	static Vector3f pivot(Part part) {
		return PIVOTS[part.ordinal()];
	}

	/** What is lower than this belongs to the half of the part below its joint. */
	static float jointHeight(Part part) {
		return JOINT_HEIGHTS[part.ordinal()];
	}

	/**
	 * The place of what sits on the model at {@code texels} from the part's pivot.
	 *
	 * @param reach how far off the box, in texels, it is still taken for a cover of the skin under it
	 */
	Vector3f onSkin(Part part, Vector3f texels, float reach) {
		Vector3f pivot = PIVOTS[part.ordinal()];
		Box box = boxes[part.ordinal()];
		return new Vector3f(pulled(pivot.x + texels.x, box.low.x, box.high.x, reach), pulled(pivot.y - texels.y, box.low.y, box.high.y, reach),
				pulled(pivot.z - texels.z, box.low.z, box.high.z, reach));
	}

	private static float pulled(float at, float low, float high, float reach) {
		return at + Math.clamp(Math.clamp(at, low, high) - at, -reach, reach);
	}

	/** The pixel of the skin's picture under a place on or a little off the body's box, -1 for one farther away. */
	int skinPixel(Part part, float x, float y, float z) {
		Box box = boxes[part.ordinal()];
		float[] apart = { x - box.low.x, box.high.z - z, box.high.x - x, z - box.low.z, box.high.y - y, y - box.low.y };
		int nearest = 0;
		for (int k = 0; k < apart.length; k++) {
			if (apart[k] < -0.3F) {
				return -1;
			}
			nearest = apart[k] < apart[nearest] ? k : nearest;
		}
		Face face = box.faces.get(nearest);
		Vector3f from = new Vector3f(x, y, z).sub(face.corner);
		int a = Math.clamp((int) (from.dot(face.across) * SUB), 0, face.width * SUB - 1);
		int b = Math.clamp((int) (from.dot(face.down) * SUB), 0, face.height * SUB - 1);
		return apart[nearest] > 0.3F ? -1 : (face.v * SUB + b) * SIZE + face.u * SUB + a;
	}

	// ------------------------------------------------------------------------------------------------ cracks

	/** What the cracks need of the skin's own picture; worked out when it is first asked for. Render thread. */
	CompletableFuture<CrackField> skinField() {
		if (skin == null) {
			skin = CompletableFuture.supplyAsync(() -> CrackField.ofSkin(this), Util.backgroundExecutor());
		}
		return skin;
	}

	/** The same of a model that is worn on the body. Render thread. */
	CompletableFuture<CrackField> wornField(HumanoidModel<?> model, CrackField.Size size) {
		CompletableFuture<CrackField> field = worn.getIfPresent(model);
		if (field == null) {
			field = CompletableFuture.supplyAsync(() -> CrackField.ofWorn(this, model, size), Util.backgroundExecutor());
			worn.put(model, field);
		}
		return field;
	}

	Borders borders(Part part) {
		return new Borders(plates[part.ordinal()]);
	}

	/** The plate a point lies on and how far it is to the next long crack and the next hairline. For one thread. */
	static final class Borders {
		private final Plates plates;
		private final int count;
		private final float[] squared;
		int plate;
		float crack;
		float hairline;
		float strong;

		private Borders(Plates plates) {
			this.plates = plates;
			count = plates.groups.length;
			squared = new float[count];
		}

		void find(float x, float y, float z) {
			float[] seeds = plates.seeds;
			plate = 0;
			for (int i = 0; i < count; i++) {
				float dx = x - seeds[i * 3];
				float dy = (y - seeds[i * 3 + 1]) * plates.stretch;
				float dz = z - seeds[i * 3 + 2];
				squared[i] = dx * dx + dy * dy + dz * dz;
				if (squared[i] < squared[plate]) {
					plate = i;
				}
			}
			crack = 99.0F;
			hairline = 99.0F;
			int beyond = plate;
			for (int i = 0; i < count; i++) {
				if (i == plate) {
					continue;
				}
				float dx = seeds[plate * 3] - seeds[i * 3];
				float dy = (seeds[plate * 3 + 1] - seeds[i * 3 + 1]) * plates.stretch;
				float dz = seeds[plate * 3 + 2] - seeds[i * 3 + 2];
				float gap = (squared[i] - squared[plate]) / (2.0F * (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
				if (plates.groups[i] == plates.groups[plate]) {
					hairline = Math.min(hairline, gap);
				}
				else if (gap < crack) {
					crack = gap;
					beyond = i;
				}
			}
			int one = plates.groups[plate];
			int other = plates.groups[beyond];
			strong = 0.14F + 0.86F * hash(Math.min(one, other), Math.max(one, other), 0, plates.hashSeed + 7);
		}
	}

	static float hash(int x, int y, int z, int seed) {
		long h = (x * 374761393L + y * 668265263L + z * 2147483647L + seed * 144665L) & 0xFFFFFFFFL;
		h = ((h ^ h >>> 13) * 1274126177L) & 0xFFFFFFFFL;
		h ^= h >>> 16;
		return (h & 0xFFFF) / 65535.0F;
	}

	/** Smooth noise from 0 to 1 with a grain of one unit. */
	static float noise(float x, float y, float z, int seed) {
		int ix = (int) Math.floor(x);
		int iy = (int) Math.floor(y);
		int iz = (int) Math.floor(z);
		float fx = ease(x - ix);
		float fy = ease(y - iy);
		float fz = ease(z - iz);
		float out = 0.0F;
		for (int corner = 0; corner < 8; corner++) {
			int dx = corner & 1;
			int dy = corner >> 1 & 1;
			int dz = corner >> 2;
			out += (dx == 1 ? fx : 1.0F - fx) * (dy == 1 ? fy : 1.0F - fy) * (dz == 1 ? fz : 1.0F - fz)
					* hash(ix + dx, iy + dy, iz + dz, seed);
		}
		return out;
	}

	private static float ease(float t) {
		return t * t * (3.0F - 2.0F * t);
	}

	// ------------------------------------------------------------------------------------------------ the body

	private static Vector3f vector(JsonObject json, String name) {
		float[] v = floats(json.getAsJsonArray(name));
		return new Vector3f(v[0], v[1], v[2]);
	}

	private static float[] floats(JsonArray json) {
		float[] out = new float[json.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = json.get(i).getAsFloat();
		}
		return out;
	}

	private static Box[] boxes(boolean slim) {
		int arm = slim ? 3 : 4;
		return new Box[] {
				box(-4, 24, -4, 8, 8, 8, 0, 0, 32, 0),
				box(-4, 12, -2, 8, 12, 4, 16, 16, 16, 32),
				box(-4 - arm, 12, -2, arm, 12, 4, 40, 16, 40, 32),
				box(4, 12, -2, arm, 12, 4, 32, 48, 48, 48),
				box(-4, 0, -2, 4, 12, 4, 0, 16, 0, 32),
				box(0, 0, -2, 4, 12, 4, 16, 48, 0, 48) };
	}

	private static Box box(float x, float y, float z, int w, int h, int d, int u, int v, int u2, int v2) {
		float x1 = x + w;
		float y1 = y + h;
		float z1 = z + d;
		List<Face> faces = List.of(
				face(x, y1, z, 0, 0, 1, 0, -1, 0, -1, 0, 0, d, h, u, v + d),
				face(x, y1, z1, 1, 0, 0, 0, -1, 0, 0, 0, 1, w, h, u + d, v + d),
				face(x1, y1, z1, 0, 0, -1, 0, -1, 0, 1, 0, 0, d, h, u + d + w, v + d),
				face(x1, y1, z, -1, 0, 0, 0, -1, 0, 0, 0, -1, w, h, u + 2 * d + w, v + d),
				face(x, y1, z, 1, 0, 0, 0, 0, 1, 0, 1, 0, w, d, u + d, v),
				face(x, y, z, 1, 0, 0, 0, 0, 1, 0, -1, 0, w, d, u + d + w, v));
		return new Box(new Vector3f(x, y, z), new Vector3f(x1, y1, z1), u, v, u2, v2, faces);
	}

	private static Face face(float x, float y, float z, float sx, float sy, float sz, float tx, float ty, float tz,
			float nx, float ny, float nz, int w, int h, int u, int v) {
		return new Face(new Vector3f(x, y, z), new Vector3f(sx, sy, sz), new Vector3f(tx, ty, tz), new Vector3f(nx, ny, nz), w, h, u, v);
	}

	private static final int RIGHT = 0;
	private static final int FRONT = 1;
	private static final int LEFT = 2;
	private static final int BACK = 3;
	private static final int TOP = 4;

	/** One after the other, as in the original: a flank, a shoulder, the breast ... each opens at its share of the breath. */
	private static Site[] sites(Box[] boxes) {
		return new Site[] {
				site(boxes, Part.BODY, LEFT, 2.6F, 7.4F, 0.03F, 1.6F, 0.35F, -0.38F, 1.0F, 1),
				site(boxes, Part.RIGHT_ARM, TOP, 2.7F, 1.7F, 0.13F, 1.2F, -0.62F, 0.0F, 0.8F, 3),
				site(boxes, Part.BODY, FRONT, 1.9F, 3.6F, 0.19F, 1.7F, -1.25F, -0.22F, 1.1F, 1),
				site(boxes, Part.BODY, LEFT, 2.9F, 2.4F, 0.30F, 1.3F, 0.12F, 0.10F, 0.9F, 1),
				site(boxes, Part.BODY, FRONT, 2.4F, 9.4F, 0.35F, 1.4F, -0.75F, -0.55F, 0.8F, 1),
				site(boxes, Part.HEAD, FRONT, 7.2F, 4.0F, 0.39F, 3.7F, 0.95F, 0.10F, 0.60F, 1),
				site(boxes, Part.BODY, BACK, 3.0F, 3.6F, 0.41F, 1.8F, 0.3F, 0.4F, 1.1F, 1),
				site(boxes, Part.RIGHT_ARM, RIGHT, 2.2F, 2.6F, 0.43F, 1.5F, 0.3F, 0.55F, 0.8F, 2),
				site(boxes, Part.BODY, FRONT, 6.0F, 6.2F, 0.50F, 1.6F, 0.8F, 0.35F, 0.9F, 1),
				site(boxes, Part.RIGHT_ARM, RIGHT, 1.9F, 7.2F, 0.62F, 2.4F, 0.5F, 0.2F, 0.8F, 1),
				site(boxes, Part.LEFT_ARM, LEFT, 1.8F, 6.6F, 0.56F, 2.2F, 0.4F, 0.5F, 0.9F, 2),
				site(boxes, Part.LEFT_LEG, FRONT, 2.3F, 3.4F, 0.62F, 1.6F, 0.8F, -0.1F, 0.8F, 1),
				site(boxes, Part.RIGHT_LEG, RIGHT, 1.8F, 5.4F, 0.66F, 1.5F, 0.2F, -0.2F, 0.8F, 1),
				site(boxes, Part.HEAD, TOP, 3.0F, 4.6F, 0.68F, 1.4F, -0.3F, 0.2F, 0.8F, 1),
				site(boxes, Part.LEFT_ARM, FRONT, 1.4F, 9.0F, 0.72F, 1.4F, 0.8F, -0.3F, 0.7F, 1),
				site(boxes, Part.BODY, BACK, 5.6F, 8.2F, 0.76F, 1.6F, -0.4F, -0.4F, 0.9F, 1),
				site(boxes, Part.RIGHT_LEG, FRONT, 1.6F, 8.8F, 0.80F, 1.4F, -0.7F, -0.2F, 0.8F, 1),
				site(boxes, Part.LEFT_LEG, LEFT, 2.0F, 8.2F, 0.84F, 1.3F, 0.2F, -0.3F, 0.8F, 1) };
	}

	private static Site site(Box[] boxes, Part part, int faceIndex, float a, float b, float opensAt, float hole, float aside, float up,
			float thickness, int strands) {
		Face face = boxes[part.ordinal()].faces.get(faceIndex);
		return new Site(part, face, face.point(Math.min(a, face.width - 0.6F), b), opensAt, hole, aside, up, thickness, strands);
	}
}
