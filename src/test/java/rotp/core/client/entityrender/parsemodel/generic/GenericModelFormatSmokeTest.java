package rotp.core.client.entityrender.parsemodel.generic;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;

import org.joml.Vector3f;

import rotp.core.client.entityrender.parsemodel.ParseModEntityModel.UnbakedModelGeometry;
import rotp.core.client.entityrender.parsemodel.ParseModEntityModel.Utils.RotatedCubeCounter;
import rotp.core.client.entityrender.parsemodel.gecko.GeckoModelFormat;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;

public final class GenericModelFormatSmokeTest {
	private GenericModelFormatSmokeTest() {}

	public static void main(String[] args) throws Exception {
		run();
		for (String path : args) {
			ModelPart root = GenericModelFormat.parseGenericModel(
					JsonParser.parseString(Files.readString(Path.of(path)))).bakeRoot();
			int faces = 0;
			for (ModelPart part : root.getAllParts().toList()) {
				for (ModelPart.Cube cube : part.cubes) {
					for (ModelPart.Polygon polygon : cube.polygons) {
						check(polygon.vertices.length == 4, "non-quad output in " + path);
						check(Float.isFinite(polygon.normal.lengthSquared())
								&& Math.abs(polygon.normal.lengthSquared() - 1) < 0.0001F,
								"invalid normal in " + path);
						faces++;
					}
				}
			}
			System.out.println("Supplied model baked: faces=" + faces + ", path=" + path);
		}
		System.out.println("GenericModelFormat smoke tests passed: outliner, triangle/quad, "
				+ "convex/concave/tilted polygons, collinear quad boundary, The World helmet, UVs, finite unit normals, "
				+ "flat box sides and model-part attachment order");
	}

	public static void run() {
		verifyParentFirstGeometryAndReplacement();
		verifyChildBeforeParentGeometry();
		verifyMultipleOrphansPreserveNames();
		verifyNestedOutOfOrderGeometry();
		verifyLeafWithoutChildrenParses();
		verifyLeafWithNullChildrenParses();
		verifyNullChildEntryFailsWithPath();
		verifyUnexportedCycleIsPruned();
		verifyTriangleAndQuadBake();
		verifyConvexHexagonsBake();
		verifyConcaveHexagonBake();
		verifyTiltedHexagonSharesOrientation();
		verifyQuadWithCollinearBoundaryBake();
		verifyDirectQuadWithCollinearLeadingVertices();
		verifyTheWorldCollapsedQuad();
		verifyMeshyMeshIsNotMirrored();
		verifyRootParentWithoutRootBone();
		verifyRootBoneKeepsItsChildren();
		verifyBundledTheWorldMeshBakes();
		verifyTranslatedClosedMeshBoundsAndNormals();
		verifyRepeatedVertexIdPreservesOrder();
		verifyDegenerateNormalFails();
		verifyFlatBoxLeavesOutItsEmptySide();
		verifyFlatBoxSetsItsTwoPicturesApart();
		verifyOtherBoxesKeepEverySide();
		verifyConcurrentMeshParsingIsIsolated();
	}

	private static void verifyConcurrentMeshParsingIsIsolated() {
		// Vanilla submits every reload listener's prepare() to the same background executor, so the
		// three model loaders parse meshes on different worker threads at once. Scratch state shared
		// between those calls drops or duplicates a face's vertices instead of merely slowing it down.
		float[][] hexagon = {
				{ -2, 4, -2 }, { 2, 4, -2 }, { 3, 4, -1 },
				{ 3, 4, 2 }, { -3, 4, 2 }, { -3, 4, -1 }
		};
		float[][] quad = { { 1, 2, 5 }, { 3, 2, 5 }, { 3, 4, 5 }, { 1, 4, 5 } };
		JsonObject hexagonModel = meshModel(hexagon, new int[] { 0, 1, 2, 3, 4, 5 });
		JsonObject quadModel = meshModel(quad, new int[] { 0, 3, 2, 1 });
		String hexagonBaseline = describeCube(bakeModel(hexagonModel.deepCopy()));
		String quadBaseline = describeCube(bakeModel(quadModel.deepCopy()));

		int workerCount = 8;
		int iterations = 300;
		CyclicBarrier start = new CyclicBarrier(workerCount);
		List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
		List<Thread> workers = new ArrayList<>();
		for (int i = 0; i < workerCount; i++) {
			boolean bakesHexagon = i % 2 == 0;
			JsonObject source = bakesHexagon ? hexagonModel : quadModel;
			String expected = bakesHexagon ? hexagonBaseline : quadBaseline;
			// Each worker parses its own copy of the JSON, so the only state they can share is the parser's.
			Thread worker = new Thread(() -> {
				try {
					start.await();
					for (int pass = 0; pass < iterations; pass++) {
						check(describeCube(bakeModel(source.deepCopy())).equals(expected),
								"a concurrent bake disagrees with the single-threaded geometry");
					}
				}
				catch (Throwable error) {
					failures.add(error);
				}
			}, "mesh-parse-" + i);
			workers.add(worker);
			worker.start();
		}
		for (Thread worker : workers) {
			try {
				worker.join();
			}
			catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				throw new AssertionError("interrupted while waiting for a mesh parse worker", interrupted);
			}
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("mesh parsing is not thread-isolated: " + failures.get(0), failures.get(0));
		}
	}

	private static String describeCube(ModelPart.Cube cube) {
		StringBuilder geometry = new StringBuilder();
		for (ModelPart.Polygon polygon : cube.polygons) {
			geometry.append('[');
			for (ModelPart.Vertex vertex : polygon.vertices) {
				geometry.append(vertex.pos.x()).append(',').append(vertex.pos.y()).append(',').append(vertex.pos.z())
						.append('/').append(vertex.u).append(',').append(vertex.v).append(';');
			}
			geometry.append('|').append(polygon.normal.x()).append(',')
					.append(polygon.normal.y()).append(',').append(polygon.normal.z()).append(']');
		}
		return geometry.toString();
	}

	private static void verifyParentFirstGeometryAndReplacement() {
		UnbakedModelGeometry geometry = new UnbakedModelGeometry();
		PartDefinition parent = geometryPart(1);
		PartDefinition child = geometryPart(2);
		PartDefinition oldDetail = geometryPart(3);
		geometry.addModelPart("body", parent, null);
		geometry.addModelPart("head", child, "body");
		geometry.addModelPart("detail", oldDetail, "head");
		check(geometry.getGeometryDefinition().getRoot().getChild("body") == parent
				&& parent.getChild("head") == child && child.getChild("detail") == oldDetail,
				"parent-first attachment must retain the supplied parts and child names");

		PartDefinition replacement = geometryPart(4);
		PartDefinition newDetail = replacement.addOrReplaceChild("new_detail",
				CubeListBuilder.create(), PartPose.ZERO);
		replacement.addOrReplaceChild("detail", CubeListBuilder.create(), PartPose.ZERO);
		geometry.addModelPart("head", replacement, "body");
		check(parent.getChild("head") == replacement
				&& geometry.getNamedModelParts().get("head") == replacement,
				"same-name attachment must still replace the original part");
		check(replacement.getChild("detail") == oldDetail && replacement.getChild("new_detail") == newDetail,
				"replacement must preserve the existing child-merge precedence and new children");
		ModelPart baked = LayerDefinition.create(geometry.getGeometryDefinition(), 16, 16).bakeRoot()
				.getChild("body").getChild("head");
		check(baked.cubes.size() == 1 && baked.x == 4 && baked.getChild("detail").cubes.size() == 1,
				"replacement lost its geometry, pose or inherited child geometry during bake");
	}

	private static void verifyChildBeforeParentGeometry() {
		UnbakedModelGeometry geometry = new UnbakedModelGeometry();
		PartDefinition head = geometryPart(2);
		PartDefinition headRot = geometryPart(3);
		PartDefinition torso = geometryPart(1);
		geometry.addModelPart("head", head, "torso_bend");
		geometry.addModelPart("head_rot", headRot, "head");
		geometry.addModelPart("torso_bend", torso, null);
		check(torso.children.keySet().equals(Set.of("head")) && torso.getChild("head") == head,
				"a deferred head must retain its own name, not be renamed to torso_bend");
		check(head.getChild("head_rot") == headRot,
				"deferred attachment must preserve the original head subtree");
		ModelPart baked = LayerDefinition.create(geometry.getGeometryDefinition(), 16, 16).bakeRoot()
				.getChild("torso_bend").getChild("head").getChild("head_rot");
		check(baked.cubes.size() == 1 && baked.x == 3,
				"the deferred head geometry must remain reachable under the authored path");
	}

	private static void verifyMultipleOrphansPreserveNames() {
		UnbakedModelGeometry geometry = new UnbakedModelGeometry();
		PartDefinition left = geometryPart(1);
		PartDefinition right = geometryPart(2);
		PartDefinition leftDetail = geometryPart(3);
		PartDefinition rightDetail = geometryPart(4);
		PartDefinition body = geometryPart(0);
		geometry.addModelPart("left", left, "body");
		geometry.addModelPart("right", right, "body");
		geometry.addModelPart("left_detail", leftDetail, "left");
		geometry.addModelPart("right_detail", rightDetail, "right");
		geometry.addModelPart("body", body, null);
		check(body.children.keySet().equals(Set.of("left", "right"))
				&& body.getChild("left") == left && body.getChild("right") == right,
				"siblings awaiting one parent must not overwrite each other under the parent name");
		check(left.getChild("left_detail") == leftDetail && right.getChild("right_detail") == rightDetail,
				"sibling orphan subtrees must remain separate");
	}

	private static void verifyNestedOutOfOrderGeometry() {
		UnbakedModelGeometry geometry = new UnbakedModelGeometry();
		PartDefinition body = geometryPart(0);
		PartDefinition torso = geometryPart(1);
		PartDefinition head = geometryPart(2);
		PartDefinition headRot = geometryPart(3);
		geometry.addModelPart("head_rot", headRot, "head");
		geometry.addModelPart("head", head, "torso_bend");
		geometry.addModelPart("torso_bend", torso, "body");
		geometry.addModelPart("body", body, null);
		PartDefinition attachedBody = geometry.getGeometryDefinition().getRoot().getChild("body");
		check(attachedBody == body && body.getChild("torso_bend") == torso
				&& torso.getChild("head") == head && head.getChild("head_rot") == headRot,
				"nested deferred parts must retain every original identity and path component");
		ModelPart baked = LayerDefinition.create(geometry.getGeometryDefinition(), 16, 16).bakeRoot();
		check(baked.getAllParts().count() == 5
				&& baked.getChild("body").getChild("torso_bend").getChild("head").getChild("head_rot")
						.cubes.size() == 1,
				"nested attachment must bake the complete tree without renamed or missing parts");
	}

	private static PartDefinition geometryPart(float x) {
		return new MeshDefinition().getRoot().addOrReplaceChild("part",
				CubeListBuilder.create().texOffs(0, 0).addBox(0, 0, 0, 1, 1, 1), PartPose.offset(x, 0, 0));
	}

	private static void verifyTriangleAndQuadBake() {
		float[][] triangle = { { 0, 0, 2 }, { 3, 0, 2 }, { 0, 2, 2 } };
		ModelPart.Cube bakedTriangle = bakeFace(triangle, new int[] { 2, 0, 1 });
		verifyPolygons(bakedTriangle, triangle, 1, 3);
		ModelPart.Vertex[] vertices = bakedTriangle.polygons[0].vertices;
		check(vertices[2].pos.equals(vertices[3].pos)
				&& vertices[2].u == vertices[3].u && vertices[2].v == vertices[3].v,
				"triangle's fourth vertex must repeat the last position and UV");
		check(vertices[0].pos.distanceSquared(new Vector3f(0, -2, 2)) < 0.000001F,
				"triangle must retain its authored first vertex instead of HashSet iteration order");

		float[][] quad = { { 0, 0, 2 }, { 3, 0, 2 }, { 3, 2, 2 }, { 0, 2, 2 } };
		// Existing Blockbench quad order repair must still handle a crossed input order.
		verifyPolygons(bakeFace(quad, new int[] { 0, 2, 1, 3 }), quad, 1, 6);
	}

	private static void verifyTranslatedClosedMeshBoundsAndNormals() {
		float[][] points = {
				{ 1, 2, 5 }, { 3, 2, 5 }, { 3, 4, 5 }, { 1, 4, 5 },
				{ 1, 2, 7 }, { 3, 2, 7 }, { 3, 4, 7 }, { 1, 4, 7 }
		};
		JsonObject model = meshModel(points, new int[] { 0, 3, 2, 1 });
		JsonObject mesh = model.getAsJsonArray("elements").get(0).getAsJsonObject();
		JsonObject template = mesh.getAsJsonObject("faces").getAsJsonObject("face");
		JsonObject faces = new JsonObject();
		int[][] orders = {
				{ 0, 3, 2, 1 }, { 4, 5, 6, 7 }, { 0, 1, 5, 4 },
				{ 3, 7, 6, 2 }, { 0, 4, 7, 3 }, { 1, 2, 6, 5 }
		};
		for (int i = 0; i < orders.length; i++) {
			JsonObject face = template.deepCopy();
			JsonArray vertices = new JsonArray();
			for (int vertex : orders[i]) vertices.add("v" + vertex);
			face.add("vertices", vertices);
			faces.add("face" + i, face);
		}
		mesh.add("faces", faces);
		ModelPart.Cube cube = bakeModel(model);
		check(cube.minX == -3 && cube.maxX == -1 && cube.minY == -4 && cube.maxY == -2
				&& cube.minZ == 5 && cube.maxZ == 7, "mesh bounds incorrectly include the bone origin");
		check(cube.polygons.length == 6, "translated closed cube lost a face");
		Vector3f center = new Vector3f(-2, -3, 6);
		for (ModelPart.Polygon polygon : cube.polygons) {
			Vector3f faceCenter = new Vector3f();
			for (ModelPart.Vertex vertex : polygon.vertices) faceCenter.add(vertex.pos);
			faceCenter.mul(0.25F).sub(center);
			check(polygon.vertices.length == 4 && Math.abs(polygon.normal.lengthSquared() - 1) < 0.0001F,
					"translated cube emitted an invalid polygon");
			check(polygon.normal.dot(faceCenter) > 0.9999F,
					"translated closed mesh has an inward-facing surface from an origin-biased center");
		}
	}

	private static void verifyConvexHexagonsBake() {
		float[][] hexagon = {
				{ -2, 4, -2 }, { 2, 4, -2 }, { 3, 4, -1 },
				{ 3, 4, 2 }, { -3, 4, 2 }, { -3, 4, -1 }
		};
		verifyPolygons(bakeFace(hexagon, new int[] { 0, 1, 2, 3, 4, 5 }), hexagon, 4, 23);
		verifyPolygons(bakeFace(hexagon, new int[] { 5, 4, 3, 2, 1, 0 }), hexagon, 4, 23);

		JsonObject model = meshModel(hexagon, new int[] { 0, 1, 2, 3, 4, 5 });
		JsonObject faces = model.getAsJsonArray("elements").get(0).getAsJsonObject().getAsJsonObject("faces");
		JsonObject triangle = faces.getAsJsonObject("face").deepCopy();
		JsonArray order = new JsonArray();
		order.add("v0"); order.add("v1"); order.add("v2");
		triangle.add("vertices", order);
		faces.add("following_triangle", triangle);
		ModelPart.Cube mixed = bakeModel(model);
		check(mixed.polygons.length == 5, "hexagon followed by triangle must emit 4+1 quads");
		int submittedVertices = 0;
		for (ModelPart.Polygon polygon : mixed.polygons) {
			check(polygon.vertices.length == 4, "a six-vertex face can cross the QUADS packet boundary");
			submittedVertices += polygon.vertices.length;
		}
		check(submittedVertices == 20, "mixed mesh must submit exactly twenty vertices");
	}

	private static void verifyTiltedHexagonSharesOrientation() {
		float[][] hexagon = {
				{ 2, 0, 2 }, { 1, 4, 5 }, { -1, 4, 3 },
				{ -2, 0, -2 }, { -1, -4, -5 }, { 1, -4, -3 }
		};
		ModelPart.Cube cube = bakeFace(hexagon, new int[] { 0, 1, 2, 3, 4, 5 });
		verifyPolygons(cube, hexagon, 4, 24 * Math.sqrt(3));
		for (ModelPart.Polygon polygon : cube.polygons) {
			check(polygon.normal.equals(cube.polygons[0].normal),
					"one tilted polygon must use a single normal and orientation decision for every ear");
		}
	}

	private static void verifyQuadWithCollinearBoundaryBake() {
		float[][] quad = { { 0, 0, 2 }, { 1, 0, 2 }, { 2, 0, 2 }, { 0, 1, 2 } };
		ModelPart.Cube cube = bakeFace(quad, new int[] { 0, 1, 2, 3 });
		verifyPolygons(cube, quad, 1, 1);
		ModelPart.Vertex[] v = cube.polygons[0].vertices;
		Vector3f first = new Vector3f(v[1].pos).sub(v[0].pos).cross(new Vector3f(v[2].pos).sub(v[0].pos));
		Vector3f second = new Vector3f(v[2].pos).sub(v[0].pos).cross(new Vector3f(v[3].pos).sub(v[0].pos));
		check(first.lengthSquared() > 0 && second.lengthSquared() > 0,
				"quad diagonal must keep both triangles nondegenerate without dropping any UV vertex");
	}

	private static void verifyDirectQuadWithCollinearLeadingVertices() {
		float[][] points = { { 0, 0, 2 }, { 1, 0, 2 }, { 2, 0, 2 }, { 0, 1, 2 } };
		for (int[] order : List.of(new int[] { 0, 1, 2, 3 }, new int[] { 3, 2, 1, 0 })) {
			BlockbenchMeshDefinition.MeshBuilder builder = new BlockbenchMeshDefinition.MeshBuilder(false);
			var face = builder.startFaceCalcNormal();
			for (int index : order) {
				face.withVertex(points[index][0], points[index][1], points[index][2], index, index + 0.5F);
			}
			face.createFace();
			ModelPart.Cube cube = builder.buildCube().bake(16, 16);
			check(cube.polygons.length == 1, "valid leading-collinear quad was omitted");
			ModelPart.Polygon polygon = cube.polygons[0];
			check(polygon.vertices.length == 4 && Math.abs(polygon.normal.lengthSquared() - 1) < 0.0001F,
					"leading-collinear quad needs a finite unit normal");
			for (int i = 0; i < order.length; i++) {
				int index = order[i];
				ModelPart.Vertex vertex = polygon.vertices[i];
				check(vertex.pos.equals(new Vector3f(points[index][0], points[index][1], points[index][2]))
						&& vertex.u == index / 16F && vertex.v == (index + 0.5F) / 16F,
						"normal fallback changed authored quad winding, positions or UVs");
			}
			Vector3f a = polygon.vertices[0].pos;
			Vector3f first = new Vector3f(polygon.vertices[1].pos).sub(a)
					.cross(new Vector3f(polygon.vertices[2].pos).sub(a));
			Vector3f second = new Vector3f(polygon.vertices[2].pos).sub(a)
					.cross(new Vector3f(polygon.vertices[3].pos).sub(a));
			check(first.dot(polygon.normal) >= 0 && second.dot(polygon.normal) >= 0
					&& Math.abs((first.length() + second.length()) * 0.5F - 1) < 0.0001F,
					"normal fallback changed visible quad coverage or disagrees with its winding");
		}
	}

	private static void verifyTheWorldCollapsedQuad() {
		// helmet.poly_mesh.polys[9] uses position indices [15, 14, 15, 15].
		BlockbenchMeshDefinition.MeshBuilder builder = new BlockbenchMeshDefinition.MeshBuilder(false);
		builder.startFaceCalcNormal()
				.withVertex(0.41728, 26, -3.97344, 75, 100)
				.withVertex(0.4173, 32.4, -3.97344, 75, 106)
				.withVertex(0.41728, 26, -3.97344, 75, 100)
				.withVertex(0.41728, 26, -3.97344, 75, 100).createFace();
		check(builder.buildCube() == null, "two-position Meshy quad must not emit invented geometry or normals");

		builder.startFaceCalcNormal()
				.withVertex(0.41728, 26, -3.97344, 75, 100)
				.withVertex(0.4173, 32.4, -3.97344, 75, 106)
				.withVertex(0.41728, 26, -3.97344, 75, 100)
				.withVertex(Double.NaN, 26, -3.97344, 75, 100).createFace();
		try {
			builder.buildCube().bake(128, 128);
			throw new AssertionError("non-finite positions must not be hidden as a collapsed quad");
		}
		catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("non-finite"), "non-finite vertex needs an actionable error");
		}
	}

	// R775 live re-check CLOTHES-1: as in official, a Meshy mesh lands where a cube at the same place does, not mirrored.
	private static void verifyMeshyMeshIsNotMirrored() {
		ModelPart bone = GeckoModelFormat.parseGeckoModel(JsonParser.parseString("""
				{"format_version": "1.12.0", "minecraft:geometry": [{
					"description": {"identifier": "geometry.meshy_side", "texture_width": 16, "texture_height": 16},
					"bones": [{"name": "bone", "pivot": [1, 24, 0],
						"cubes": [{"origin": [2, 24, 0], "size": [2, 2, 1], "uv": [0, 0]}],
						"poly_mesh": {"normalized_uvs": false,
							"positions": [[2, 24, 0], [4, 24, 0], [2, 26, 0]],
							"normals": [[0, 0, 1]],
							"uvs": [[0, 0], [2, 0], [0, 2]],
							"polys": [[[0, 0, 0], [1, 0, 1], [2, 0, 2]]]}}]}]}
				""")).bakeRoot().getChild("bone");
		check(bone.cubes.size() == 2, "the test bone must bake its cube and its mesh");
		float[] cube = bounds(bone.cubes.get(0));
		float[] mesh = bounds(bone.cubes.get(1));
		check(mesh[0] == cube[0] && mesh[1] == cube[1],
				"a Meshy mesh must land on the same X side of its bone as a cube at the same place, not mirrored: mesh x "
				+ mesh[0] + ".." + mesh[1] + ", cube x " + cube[0] + ".." + cube[1]);
		check(mesh[2] == cube[2] && mesh[3] == cube[3],
				"a Meshy mesh must keep the height of a cube at the same place: mesh y " + mesh[2] + ".." + mesh[3]
				+ ", cube y " + cube[2] + ".." + cube[3]);
	}

	// R775 live re-check CLOTHES-1: official reads the parent "root" as the model root; a model with its own "root" bone keeps it.
	private static void verifyRootParentWithoutRootBone() {
		String message = "a bone parented to \"root\" in a model without a root bone must hang from the model root";
		ModelPart root;
		try {
			root = GeckoModelFormat.parseGeckoModel(JsonParser.parseString("""
					{"format_version": "1.12.0", "minecraft:geometry": [{
						"description": {"identifier": "geometry.root_parent", "texture_width": 16, "texture_height": 16},
						"bones": [
							{"name": "body", "parent": "root", "pivot": [0, 12, 0],
								"cubes": [{"origin": [-1, 12, -1], "size": [2, 2, 2], "uv": [0, 0]}]},
							{"name": "arm", "parent": "body", "pivot": [3, 12, 0],
								"cubes": [{"origin": [2, 10, -1], "size": [2, 2, 2], "uv": [0, 0]}]}]}]}
					""")).bakeRoot();
		}
		catch (RuntimeException error) {
			throw new AssertionError(message, error);
		}
		check(root.hasChild("body") && root.getChild("body").hasChild("arm"), message);
		ModelPart body = root.getChild("body");
		ModelPart arm = body.getChild("arm");
		check(body.x == 0 && body.y == 12 && body.z == 0 && arm.x == 3 && arm.y == 0 && arm.z == 0,
				"a bone hanging from the model root must sit where a top-level bone sits: body " + body.x + "," + body.y + ","
				+ body.z + ", arm " + arm.x + "," + arm.y + "," + arm.z);
	}

	private static void verifyRootBoneKeepsItsChildren() {
		String logo;
		try (InputStream input = GenericModelFormatSmokeTest.class.getResourceAsStream("/assets/jojo_ripples/geo/rotp/mod_logo.geo.json")) {
			check(input != null, "the mod logo model resource is missing");
			logo = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException error) {
			throw new AssertionError("Cannot read the mod logo model", error);
		}
		check(logo.contains("\"name\": \"root\"") && logo.contains("\"parent\": \"root\""),
				"the mod logo model no longer has a root bone with children; pick another model for this check");
		check(sameGeometry(logo, logo.replace("\"root\"", "\"logo_root\"")),
				"a model with its own \"root\" bone must keep its children under it: the mod logo moved");
		String addonStyle = """
				{"format_version": "1.12.0", "minecraft:geometry": [{
					"description": {"identifier": "geometry.root_bone", "texture_width": 16, "texture_height": 16},
					"bones": [
						{"name": "body_rot", "pivot": [0, 24, 0], "rotation": [0, 30, 0]},
						{"name": "root", "parent": "body_rot", "pivot": [1, 14, 2], "rotation": [10, 0, -20]},
						{"name": "head", "parent": "root", "pivot": [0, 24, 0],
							"cubes": [{"origin": [-2, 24, -2], "size": [4, 4, 4], "uv": [0, 0]}]},
						{"name": "tail", "parent": "root", "pivot": [0, 12, 3], "rotation": [-45, 0, 0],
							"cubes": [{"origin": [-1, 11, 3], "size": [2, 2, 5], "uv": [0, 0]}]}]}]}
				""";
		check(sameGeometry(addonStyle, addonStyle.replace("\"root\"", "\"model_root\"")),
				"a model with its own \"root\" bone must keep its children under it: an add-on style model moved");
	}

	private static boolean sameGeometry(String model, String renamed) {
		List<String> expected = bakedVertices(renamed);
		check(!expected.isEmpty(), "the reference model baked no vertices");
		return expected.equals(bakedVertices(model));
	}

	private static List<String> bakedVertices(String model) {
		List<String> vertices = new ArrayList<>();
		GeckoModelFormat.parseGeckoModel(JsonParser.parseString(model)).bakeRoot().visit(new PoseStack(),
				(pose, path, index, cube) -> {
					for (ModelPart.Polygon polygon : cube.polygons) {
						for (ModelPart.Vertex vertex : polygon.vertices) {
							Vector3f at = pose.pose().transformPosition(
									vertex.pos.x() / 16.0F, vertex.pos.y() / 16.0F, vertex.pos.z() / 16.0F, new Vector3f());
							vertices.add(String.format(Locale.ROOT, "%.4f %.4f %.4f", at.x(), at.y(), at.z()));
						}
					}
				});
		Collections.sort(vertices);
		return vertices;
	}

	private static float[] bounds(ModelPart.Cube cube) {
		float[] bounds = { Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE };
		for (ModelPart.Polygon polygon : cube.polygons) {
			for (ModelPart.Vertex vertex : polygon.vertices) {
				bounds[0] = Math.min(bounds[0], vertex.pos.x());
				bounds[1] = Math.max(bounds[1], vertex.pos.x());
				bounds[2] = Math.min(bounds[2], vertex.pos.y());
				bounds[3] = Math.max(bounds[3], vertex.pos.y());
			}
		}
		return bounds;
	}

	private static void verifyBundledTheWorldMeshBakes() {
		String resource = "/assets/jojo_ripples/stand_skins/the_world/assets/jojo_ripples/geo/the_world.geo.json";
		try (InputStream input = GenericModelFormatSmokeTest.class.getResourceAsStream(resource)) {
			check(input != null, "bundled The World model resource is missing");
			ModelPart root = GeckoModelFormat.parseGeckoModel(
					JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8))).bakeRoot();
			ModelPart helmet = root.getAllParts().filter(part -> part.hasChild("helmet")).findFirst()
					.orElseThrow(() -> new AssertionError("The World helmet bone is missing")).getChild("helmet");
			check(helmet.cubes.size() == 1 && helmet.cubes.get(0).polygons.length == 14,
					"The World helmet must preserve all fourteen non-collapsed mesh faces");
			for (ModelPart part : root.getAllParts().toList()) {
				for (ModelPart.Cube cube : part.cubes) {
					for (ModelPart.Polygon polygon : cube.polygons) {
						check(polygon.vertices.length == 4 && Float.isFinite(polygon.normal.lengthSquared())
								&& Math.abs(polygon.normal.lengthSquared() - 1) < 0.0001F,
								"bundled The World model emitted an invalid polygon normal");
					}
				}
			}
		}
		catch (IOException error) {
			throw new AssertionError("Cannot read bundled The World model", error);
		}
	}

	private static void verifyConcaveHexagonBake() {
		float[][] concave = {
				{ 0, 0, 3 }, { 3, 0, 3 }, { 3, 1, 3 },
				{ 1, 1, 3 }, { 1, 3, 3 }, { 0, 3, 3 }
		};
		// Starting at the outer corner makes a naive fan cross the missing top-right region.
		for (int[] order : List.of(new int[] { 1, 2, 3, 4, 5, 0 },
				new int[] { 0, 5, 4, 3, 2, 1 })) {
			ModelPart.Cube cube = bakeFace(concave, order);
			verifyPolygons(cube, concave, 4, 5);
			for (ModelPart.Polygon polygon : cube.polygons) {
				Vector3f a = polygon.vertices[0].pos;
				Vector3f b = polygon.vertices[1].pos;
				Vector3f c = polygon.vertices[2].pos;
				// Barycentric samples must stay within the authored L-shaped surface.
				for (int i = 1; i < 8; i++) {
					for (int j = 1; j < 8 - i; j++) {
						float u = i / 8.0F, v = j / 8.0F, w = 1 - u - v;
						float x = -(a.x * u + b.x * v + c.x * w);
						float y = -(a.y * u + b.y * v + c.y * w);
						check(x >= -0.0001F && y >= -0.0001F && x <= 3.0001F && y <= 3.0001F
								&& (x <= 1.0001F || y <= 1.0001F), "triangulation filled a concave notch");
					}
				}
			}
		}
	}

	private static void verifyRepeatedVertexIdPreservesOrder() {
		float[][] points = { { 0, 0, 2 }, { 3, 0, 2 }, { 0, 2, 2 } };
		ModelPart.Cube cube = bakeFace(points, new int[] { 2, 0, 1, 2 });
		verifyPolygons(cube, points, 1, 3);
		check(cube.polygons[0].vertices[0].pos.distanceSquared(new Vector3f(0, -2, 2)) < 0.000001F,
				"deduplication changed the original polygon order");
	}

	private static void verifyDegenerateNormalFails() {
		try {
			bakeFace(new float[][] { { 0, 0, 0 }, { 1, 0, 0 }, { 2, 0, 0 } }, new int[] { 0, 1, 2 });
			throw new AssertionError("collinear triangle must not emit a NaN normal");
		}
		catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("normal"), "degenerate face needs an actionable error");
		}
		BlockbenchMeshDefinition.MeshBuilder builder = new BlockbenchMeshDefinition.MeshBuilder(false);
		builder.startFace(new Vector3f(Float.NaN, 0, 1))
				.withVertex(0, 0, 0, 0, 0).withVertex(1, 0, 0, 1, 0).withVertex(0, 1, 0, 0, 1).createFace();
		try {
			builder.buildCube().bake(16, 16);
			throw new AssertionError("explicit non-finite normal must not reach the vertex consumer");
		}
		catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("normal"), "non-finite normal needs an actionable error");
		}
	}

	private record BoxSide(Direction looks, float... xyzuv) {}

	private static void verifyFlatBoxLeavesOutItsEmptySide() {
		// The star Mark1 and a bar of eye2 from D4C's second look. A baked box has x and y of the file negated.
		verifyBox("D4C's star", "[7.275, 14.75, -1]", "[7.275, 15.75, 1]", 0, """
				"north": {"uv": [0, 0, 0, 4], "texture": 0}, "east": {"uv": [156, 68, 164, 72], "texture": 0},
				"south": {"uv": [0, 0, 0, 4], "texture": 0}, "west": {"uv": [0, 0, 0, 4], "texture": 0},
				"up": {"uv": [0, 8, 0, 0], "texture": 0}, "down": {"uv": [0, 0, 0, 8], "texture": 0}""",
				new float[] { -7.275F, -15.75F, -1, -7.275F, -14.75F, 1 },
				new BoxSide(Direction.DOWN, -7.275F, -15.75F, 1, 0, 0, -7.275F, -15.75F, 1, 0, 0,
						-7.275F, -15.75F, -1, 0, 8, -7.275F, -15.75F, -1, 0, 8),
				new BoxSide(Direction.UP, -7.275F, -14.75F, -1, 0, 8, -7.275F, -14.75F, -1, 0, 8,
						-7.275F, -14.75F, 1, 0, 0, -7.275F, -14.75F, 1, 0, 0),
				new BoxSide(Direction.NORTH, -7.275F, -15.75F, -1, 0, 0, -7.275F, -15.75F, -1, 0, 0,
						-7.275F, -14.75F, -1, 0, 4, -7.275F, -14.75F, -1, 0, 4),
				new BoxSide(Direction.SOUTH, -7.275F, -15.75F, 1, 0, 0, -7.275F, -15.75F, 1, 0, 0,
						-7.275F, -14.75F, 1, 0, 4, -7.275F, -14.75F, 1, 0, 4),
				new BoxSide(Direction.WEST, -7.275F, -15.75F, -1, 164, 68, -7.275F, -15.75F, 1, 156, 68,
						-7.275F, -14.75F, 1, 156, 72, -7.275F, -14.75F, -1, 164, 72));
		verifyBox("D4C's eye bar", "[0.9, 28, -3.995]", "[1.15, 31, -3.995]", 0, """
				"north": {"uv": [132, 164, 134, 176], "texture": 0}, "east": {"uv": [0, 0, 0, 12], "texture": 0},
				"south": {"uv": [0, 0, 0, 12], "texture": 0}, "west": {"uv": [0, 0, 0, 12], "texture": 0},
				"up": {"uv": [2, 0, 0, 0], "texture": 0}, "down": {"uv": [2, 0, 0, 0], "texture": 0}""",
				new float[] { -1.15F, -31, -3.995F, -0.9F, -28, -3.995F },
				new BoxSide(Direction.DOWN, -0.9F, -31, -3.995F, 2, 0, -1.15F, -31, -3.995F, 0, 0,
						-1.15F, -31, -3.995F, 0, 0, -0.9F, -31, -3.995F, 2, 0),
				new BoxSide(Direction.UP, -0.9F, -28, -3.995F, 2, 0, -1.15F, -28, -3.995F, 0, 0,
						-1.15F, -28, -3.995F, 0, 0, -0.9F, -28, -3.995F, 2, 0),
				new BoxSide(Direction.NORTH, -0.9F, -31, -3.995F, 134, 164, -1.15F, -31, -3.995F, 132, 164,
						-1.15F, -28, -3.995F, 132, 176, -0.9F, -28, -3.995F, 134, 176),
				new BoxSide(Direction.WEST, -1.15F, -31, -3.995F, 0, 0, -1.15F, -31, -3.995F, 0, 0,
						-1.15F, -28, -3.995F, 0, 12, -1.15F, -28, -3.995F, 0, 12),
				new BoxSide(Direction.EAST, -0.9F, -31, -3.995F, 0, 0, -0.9F, -31, -3.995F, 0, 0,
						-0.9F, -28, -3.995F, 0, 12, -0.9F, -28, -3.995F, 0, 12));

		float[] lying = { -5, -2, 3, -1, -2, 9 };
		verifyBox("lying box with an empty down side", "[1, 2, 3]", "[5, 2, 9]", 0, """
				"up": {"uv": [10, 20, 14, 26]}, "down": {"uv": [7, 7, 7, 7]}""", lying,
				new BoxSide(Direction.DOWN, -1, -2, 9, 10, 26, -5, -2, 9, 14, 26, -5, -2, 3, 14, 20, -1, -2, 3, 10, 20));
		verifyBox("lying box with an empty up side", "[1, 2, 3]", "[5, 2, 9]", 0, """
				"up": {"uv": [7, 7, 9, 7]}, "down": {"uv": [30, 40, 34, 46]}""", lying,
				new BoxSide(Direction.UP, -1, -2, 3, 30, 46, -5, -2, 3, 34, 46, -5, -2, 9, 34, 40, -1, -2, 9, 30, 40));
	}

	private static void verifyFlatBoxSetsItsTwoPicturesApart() {
		// Tusk's bone27 of ACT2 with all its faces, and the two sides of a finger, bone24 of ACT3, that show one picture twice.
		verifyBox("Tusk ACT2's strip", "[-1.20345, 2.44078, 2.7073]", "[-1.20345, 3.94078, 3.7073]", 0, """
				"north": {"uv": [78, 51, 78, 52], "texture": 0}, "east": {"uv": [79, 51, 78, 52], "texture": 0},
				"south": {"uv": [79, 51, 79, 52], "texture": 0}, "west": {"uv": [78, 51, 77, 52], "texture": 0},
				"up": {"uv": [78, 51, 78, 50], "texture": 0}, "down": {"uv": [78, 50, 78, 51], "texture": 0}""",
				new float[] { 1.20345F, -3.94078F, 2.7073F, 1.20345F, -2.44078F, 3.7073F },
				new BoxSide(Direction.DOWN, 1.20345F, -3.94078F, 3.7073F, 78, 50, 1.20345F, -3.94078F, 3.7073F, 78, 50,
						1.20345F, -3.94078F, 2.7073F, 78, 51, 1.20345F, -3.94078F, 2.7073F, 78, 51),
				new BoxSide(Direction.UP, 1.20345F, -2.44078F, 2.7073F, 78, 51, 1.20345F, -2.44078F, 2.7073F, 78, 51,
						1.20345F, -2.44078F, 3.7073F, 78, 50, 1.20345F, -2.44078F, 3.7073F, 78, 50),
				new BoxSide(Direction.NORTH, 1.20345F, -3.94078F, 2.7073F, 78, 51, 1.20345F, -3.94078F, 2.7073F, 78, 51,
						1.20345F, -2.44078F, 2.7073F, 78, 52, 1.20345F, -2.44078F, 2.7073F, 78, 52),
				new BoxSide(Direction.SOUTH, 1.20345F, -3.94078F, 3.7073F, 79, 51, 1.20345F, -3.94078F, 3.7073F, 79, 51,
						1.20345F, -2.44078F, 3.7073F, 79, 52, 1.20345F, -2.44078F, 3.7073F, 79, 52),
				new BoxSide(Direction.WEST, 1.19345F, -3.94078F, 2.7073F, 78, 51, 1.19345F, -3.94078F, 3.7073F, 79, 51,
						1.19345F, -2.44078F, 3.7073F, 79, 52, 1.19345F, -2.44078F, 2.7073F, 78, 52),
				new BoxSide(Direction.EAST, 1.21345F, -3.94078F, 3.7073F, 77, 51, 1.21345F, -3.94078F, 2.7073F, 78, 51,
						1.21345F, -2.44078F, 2.7073F, 78, 52, 1.21345F, -2.44078F, 3.7073F, 77, 52));
		verifyBox("Tusk ACT3's finger", "[-1.56779, 0.90248, 0.52012]", "[-1.56779, 3.40248, 1.12012]", 0, """
				"east": {"uv": [102, 56.95, 102.5, 58.95], "texture": 0},
				"west": {"uv": [102, 56.95, 102.5, 58.95], "texture": 0}""",
				new float[] { 1.56779F, -3.40248F, 0.52012F, 1.56779F, -0.90248F, 1.12012F },
				new BoxSide(Direction.WEST, 1.55779F, -3.40248F, 0.52012F, 102.5F, 56.95F,
						1.55779F, -3.40248F, 1.12012F, 102, 56.95F, 1.55779F, -0.90248F, 1.12012F, 102, 58.95F,
						1.55779F, -0.90248F, 0.52012F, 102.5F, 58.95F),
				new BoxSide(Direction.EAST, 1.57779F, -3.40248F, 1.12012F, 102.5F, 56.95F,
						1.57779F, -3.40248F, 0.52012F, 102, 56.95F, 1.57779F, -0.90248F, 0.52012F, 102, 58.95F,
						1.57779F, -0.90248F, 1.12012F, 102.5F, 58.95F));
		verifyBox("lying box with two pictures", "[1, 2, 3]", "[5, 2, 9]", 0, """
				"up": {"uv": [10, 20, 14, 26]}, "down": {"uv": [30, 40, 34, 46]}""",
				new float[] { -5, -2, 3, -1, -2, 9 },
				new BoxSide(Direction.DOWN, -1, -2.01F, 9, 10, 26, -5, -2.01F, 9, 14, 26,
						-5, -2.01F, 3, 14, 20, -1, -2.01F, 3, 10, 20),
				new BoxSide(Direction.UP, -1, -1.99F, 3, 30, 46, -5, -1.99F, 3, 34, 46,
						-5, -1.99F, 9, 34, 40, -1, -1.99F, 9, 30, 40));
		verifyBox("upright box with two pictures", "[1, 2, 3]", "[5, 4, 3]", 0, """
				"north": {"uv": [10, 20, 14, 22]}, "south": {"uv": [30, 20, 34, 22]}""",
				new float[] { -5, -4, 3, -1, -2, 3 },
				new BoxSide(Direction.NORTH, -1, -4, 2.99F, 14, 20, -5, -4, 2.99F, 10, 20,
						-5, -2, 2.99F, 10, 22, -1, -2, 2.99F, 14, 22),
				new BoxSide(Direction.SOUTH, -5, -4, 3.01F, 34, 20, -1, -4, 3.01F, 30, 20,
						-1, -2, 3.01F, 30, 22, -5, -2, 3.01F, 34, 22));
	}

	private static void verifyOtherBoxesKeepEverySide() {
		float[] lying = { -5, -2, 3, -1, -2, 9 };
		verifyBox("flat box with one side listed", "[1, 2, 3]", "[5, 2, 9]", 0, """
				"up": {"uv": [10, 20, 14, 26]}""", lying,
				new BoxSide(Direction.DOWN, -1, -2, 9, 10, 26, -5, -2, 9, 14, 26, -5, -2, 3, 14, 20, -1, -2, 3, 10, 20));
		verifyBox("flat box with two empty sides", "[1, 2, 3]", "[5, 2, 9]", 0, """
				"up": {"uv": [7, 7, 7, 7]}, "down": {"uv": [0, 0, 0, 6]}""", lying,
				new BoxSide(Direction.DOWN, -1, -2, 9, 7, 7, -5, -2, 9, 7, 7, -5, -2, 3, 7, 7, -1, -2, 3, 7, 7),
				new BoxSide(Direction.UP, -1, -2, 3, 0, 6, -5, -2, 3, 0, 6, -5, -2, 9, 0, 0, -1, -2, 9, 0, 0));
		verifyBox("flat box with inflate", "[1, 2, 3]", "[5, 2, 9]", 0.5F, """
				"up": {"uv": [10, 20, 14, 26]}, "down": {"uv": [0, 0, 0, 0]}""", lying,
				new BoxSide(Direction.DOWN, -0.5F, -2.5F, 9.5F, 10, 26, -5.5F, -2.5F, 9.5F, 14, 26,
						-5.5F, -2.5F, 2.5F, 14, 20, -0.5F, -2.5F, 2.5F, 10, 20),
				new BoxSide(Direction.UP, -0.5F, -1.5F, 2.5F, 0, 0, -5.5F, -1.5F, 2.5F, 0, 0,
						-5.5F, -1.5F, 9.5F, 0, 0, -0.5F, -1.5F, 9.5F, 0, 0));
		verifyBox("full box with an empty side", "[1, 2, 3]", "[5, 4, 9]", 0, """
				"north": {"uv": [10, 20, 14, 22]}, "east": {"uv": [20, 0, 26, 2]}, "south": {"uv": [0, 0, 0, 0]},
				"west": {"uv": [30, 0, 36, 2]}, "up": {"uv": [40, 0, 44, 6]}, "down": {"uv": [50, 0, 54, 6]}""",
				new float[] { -5, -4, 3, -1, -2, 9 },
				new BoxSide(Direction.DOWN, -1, -4, 9, 40, 6, -5, -4, 9, 44, 6, -5, -4, 3, 44, 0, -1, -4, 3, 40, 0),
				new BoxSide(Direction.UP, -1, -2, 3, 50, 6, -5, -2, 3, 54, 6, -5, -2, 9, 54, 0, -1, -2, 9, 50, 0),
				new BoxSide(Direction.NORTH, -1, -4, 3, 14, 20, -5, -4, 3, 10, 20, -5, -2, 3, 10, 22, -1, -2, 3, 14, 22),
				new BoxSide(Direction.SOUTH, -5, -4, 9, 0, 0, -1, -4, 9, 0, 0, -1, -2, 9, 0, 0, -5, -2, 9, 0, 0),
				new BoxSide(Direction.WEST, -5, -4, 3, 26, 0, -5, -4, 9, 20, 0, -5, -2, 9, 20, 2, -5, -2, 3, 26, 2),
				new BoxSide(Direction.EAST, -1, -4, 9, 36, 0, -1, -4, 3, 30, 0, -1, -2, 3, 30, 2, -1, -2, 9, 36, 2));
	}

	/**
	 * @param bounds the cube's own bounds without inflate: minX, minY, minZ, maxX, maxY, maxZ
	 * @param sides every baked face in its order, each corner as x, y, z in model pixels and u, v in texture pixels
	 */
	private static void verifyBox(String what, String from, String to, float inflate, String faces, float[] bounds,
			BoxSide... sides) {
		int texturePx = 256;
		ModelPart.Cube cube = bakeModel(JsonParser.parseString("""
				{"resolution": {"width": %1$d, "height": %1$d},
				"elements": [{"type": "cube", "uuid": "00000000-0000-0000-0000-000000000001",
				"from": %2$s, "to": %3$s, "inflate": %4$s, "faces": {%5$s}}],
				"outliner": [{"name": "root", "origin": [0, 0, 0], "children": ["00000000-0000-0000-0000-000000000001"]}]}
				""".formatted(texturePx, from, to, Float.toString(inflate), faces)).getAsJsonObject());
		float[] cubeBounds = { cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ };
		for (int i = 0; i < bounds.length; i++) {
			check(Math.abs(cubeBounds[i] - bounds[i]) < 0.00001F, what + ": the cube's own bounds moved");
		}
		check(cube.polygons.length == sides.length, what + ": baked " + cube.polygons.length + " faces, not " + sides.length);
		for (int i = 0; i < sides.length; i++) {
			ModelPart.Polygon polygon = cube.polygons[i];
			Direction looks = sides[i].looks();
			check(polygon.normal.equals(looks.step()), what + ": face " + i + " does not look " + looks);
			for (int corner = 0; corner < 4; corner++) {
				ModelPart.Vertex vertex = polygon.vertices[corner];
				float[] baked = { vertex.pos.x(), vertex.pos.y(), vertex.pos.z(), vertex.u * texturePx, vertex.v * texturePx };
				for (int value = 0; value < baked.length; value++) {
					float expected = sides[i].xyzuv()[corner * baked.length + value];
					check(Math.abs(baked[value] - expected) < 0.00001F, what + ": " + looks + " corner " + corner + " has "
							+ baked[value] + " for " + "xyzuv".charAt(value) + ", not " + expected);
				}
			}
		}
	}

	private static ModelPart.Cube bakeFace(float[][] points, int[] order) {
		return bakeModel(meshModel(points, order));
	}

	private static ModelPart.Cube bakeModel(JsonObject json) {
		ModelPart root = GenericModelFormat.parseGenericModel(json).bakeRoot();
		ModelPart part = root.getChild("root");
		check(part.cubes.size() == 1, "fixture must bake one real mesh cube");
		return part.cubes.get(0);
	}

	private static JsonObject meshModel(float[][] points, int[] order) {
		JsonObject model = new JsonObject();
		JsonObject resolution = new JsonObject();
		resolution.addProperty("width", 16); resolution.addProperty("height", 16);
		model.add("resolution", resolution);
		JsonObject vertices = new JsonObject();
		JsonObject uv = new JsonObject();
		for (int i = 0; i < points.length; i++) {
			vertices.add("v" + i, numbers(points[i]));
			uv.add("v" + i, numbers(new float[] { i + 0.25F, i + 0.75F }));
		}
		JsonArray faceVertices = new JsonArray();
		for (int i : order) faceVertices.add("v" + i);
		JsonObject face = new JsonObject();
		face.add("vertices", faceVertices); face.add("uv", uv); face.addProperty("texture", 0);
		JsonObject faces = new JsonObject(); faces.add("face", face);
		JsonObject element = new JsonObject();
		element.addProperty("type", "mesh"); element.addProperty("name", "test_mesh");
		element.addProperty("uuid", "00000000-0000-0000-0000-000000000001");
		element.addProperty("visibility", true);
		element.add("origin", numbers(new float[] { 0, 0, 0 }));
		element.add("vertices", vertices); element.add("faces", faces);
		JsonArray elements = new JsonArray(); elements.add(element); model.add("elements", elements);
		JsonObject group = new JsonObject(); group.addProperty("name", "root");
		group.add("origin", numbers(new float[] { 0, 0, 0 })); group.addProperty("visibility", true);
		JsonArray children = new JsonArray(); children.add("00000000-0000-0000-0000-000000000001");
		group.add("children", children);
		JsonArray outliner = new JsonArray(); outliner.add(group); model.add("outliner", outliner);
		return model;
	}

	private static JsonArray numbers(float[] values) {
		JsonArray array = new JsonArray();
		for (float value : values) array.add(value);
		return array;
	}

	private static void verifyPolygons(ModelPart.Cube cube, float[][] source, int expectedPolygons, double expectedArea) {
		check(cube.polygons.length == expectedPolygons, "unexpected number of baked polygons");
		Set<Integer> used = new HashSet<>();
		double area = 0;
		Vector3f firstNormal = cube.polygons[0].normal;
		for (ModelPart.Polygon polygon : cube.polygons) {
			check(polygon.vertices.length == 4, "every emitted polygon must be a four-vertex QUADS packet");
			Vector3f normal = polygon.normal;
			check(Float.isFinite(normal.x) && Float.isFinite(normal.y) && Float.isFinite(normal.z)
					&& Math.abs(normal.lengthSquared() - 1) < 0.0001F, "baked normal is not finite and unit length");
			check(normal.dot(firstNormal) > 0.9999F, "coplanar triangles disagree on their normal");
			for (ModelPart.Vertex vertex : polygon.vertices) {
				int found = -1;
				for (int i = 0; i < source.length; i++) {
					if (vertex.pos.distanceSquared(new Vector3f(-source[i][0], -source[i][1], source[i][2])) < 0.000001F) {
						found = i; break;
					}
				}
				check(found >= 0, "triangulation introduced or moved a source vertex");
				used.add(found);
				check(Math.abs(vertex.u - (found + 0.25F) / 16) < 0.00001F
						&& Math.abs(vertex.v - (found + 0.75F) / 16) < 0.00001F,
						"source position lost its per-vertex UV during triangulation");
			}
			ModelPart.Vertex[] v = polygon.vertices;
			Vector3f first = new Vector3f(v[1].pos).sub(v[0].pos).cross(new Vector3f(v[2].pos).sub(v[0].pos));
			Vector3f second = new Vector3f(v[2].pos).sub(v[0].pos).cross(new Vector3f(v[3].pos).sub(v[0].pos));
			check(first.dot(normal) > 0 && (second.lengthSquared() == 0 || second.dot(normal) > 0),
					"QUADS winding does not agree with its face normal");
			area += (first.length() + second.length()) * 0.5;
		}
		check(used.size() == source.length, "triangulation dropped a boundary vertex and its UV");
		check(Math.abs(area - expectedArea) < 0.0001, "triangulation overlaps or loses source polygon area: " + area);
	}

	private static void verifyLeafWithoutChildrenParses() {
		assertLeafParses("""
				{
				  "resolution": {"width": 16, "height": 16},
				  "elements": [],
				  "outliner": [{
				    "name": "root",
				    "origin": [0, 0, 0],
				    "children": [{
				      "name": "leaf",
				      "origin": [0, 0, 0]
				    }]
				  }]
				}
				""", "missing children");
	}

	private static void verifyLeafWithNullChildrenParses() {
		assertLeafParses("""
				{
				  "resolution": {"width": 16, "height": 16},
				  "elements": [],
				  "outliner": [{
				    "name": "root",
				    "origin": [0, 0, 0],
				    "children": [{
				      "name": "leaf",
				      "origin": [0, 0, 0],
				      "children": null
				    }]
				  }]
				}
				""", "null children");
	}

	private static void verifyNullChildEntryFailsWithPath() {
		try {
			GenericModelFormat.parseGenericModel(JsonParser.parseString("""
					{
					  "resolution": {"width": 16, "height": 16},
					  "elements": [],
					  "outliner": [{
					    "name": "root",
					    "origin": [0, 0, 0],
					    "children": [null]
					  }]
					}
					"""));
			throw new AssertionError("null outliner child must fail");
		}
		catch (JsonParseException error) {
			check(error.getMessage().contains("root[0]"),
					"null child error must include its outliner path");
		}
	}

	private static void verifyUnexportedCycleIsPruned() {
		GenericModelFormat.GroupParsed root =
				group("root", true);
		GenericModelFormat.GroupParsed hidden =
				group("hidden", false);
		root.children().add(hidden);
		hidden.children().add(root);

		GenericModelFormat.recursiveVisitChildren(
				root, Map.of(), new RotatedCubeCounter());
		check(root.children().isEmpty(),
				"unexported group remained in the model tree");
	}

	private static GenericModelFormat.GroupParsed group(
			String name, boolean exported) {
		return new GenericModelFormat.GroupParsed(
				name,
				new Vector3f(),
				null,
				null,
				exported,
				false,
				true,
				0,
				new ArrayList<>());
	}

	private static void assertLeafParses(String json, String caseName) {
		LayerDefinition definition = GenericModelFormat.parseGenericModel(JsonParser.parseString(json));
		PartDefinition root = definition.mesh.getRoot().getChild("root");
		check(root != null, caseName + " model lost its root group");
		check(root.getChild("leaf") != null, caseName + " model lost its leaf group");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
