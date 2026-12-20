package rotp.core.client.rendertype;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;

import rotp.core.client.shader.SurfaceRange;

/**
 * A Stand's barrage fists share one render type per body material (one Iris batch, one upload, one shader setup), while
 * each fist keeps its own run of the mesh: sorted apart, its own group in the Stand queue, its own depth-then-colour pass
 * under a shader pack.
 */
public final class StandSurfaceFistBatchSmokeTest {
	private StandSurfaceFistBatchSmokeTest() {}

	public static void runChecks() {
		verifyRanges();
		verifyWriter();
		verifyWithinRanges();
		verifyBatchWiring();
	}

	private static void verifyRanges() {
		Object writerA = new Object();
		Object writerB = new Object();
		Object fistA = new Object();
		Object fistB = new Object();
		BarrageRanges ranges = new BarrageRanges();
		check(ranges.begin(writerA, fistA), "the first write starts a run");
		ranges.count(8);
		check(!ranges.begin(writerA, fistA), "the same fist writing on continues its run");
		ranges.count(4);
		check(ranges.begin(writerB, fistB), "another fist starts a run");
		ranges.count(4);
		check(ranges.begin(writerA, fistA), "a fist writing again after another starts a new run");
		ranges.count(4);
		List<SurfaceRange> taken = ranges.take(20, true);
		check(List.of(new SurfaceRange(fistA, 0, 12), new SurfaceRange(fistB, 12, 4), new SurfaceRange(fistA, 16, 4))
						.equals(taken), "runs must follow the writes: " + taken);
		check(taken.get(2).firstIndex() == 24 && taken.get(2).indexCount() == 6 && taken.get(0).indexCount() == 18,
				"a run's indices are six per quad from six times its first quad");

		check(ranges.begin(writerA, fistA), "after a draw the next write starts a run in a new mesh");
		ranges.count(4);
		check(List.of(new SurfaceRange(fistA, 0, 4)).equals(ranges.take(4, true)), "a new mesh counts from its own start");

		ranges.begin(writerA, fistA);
		ranges.count(8);
		check(ranges.take(12, true) == null, "runs that do not cover the mesh must not be used");
		ranges.begin(writerB, fistB);
		ranges.count(4);
		check(List.of(new SurfaceRange(fistB, 0, 4)).equals(ranges.take(4, true)), "a mismatch must not leak into the next mesh");
		ranges.begin(writerA, fistA);
		ranges.count(4);
		check(ranges.take(4, false) == null, "only quads can be split into runs");
		ranges.begin(writerA, fistA);
		ranges.count(3);
		check(ranges.take(3, true) == null, "a run must be whole quads");
		ranges.begin(writerA, fistA);
		ranges.count(4);
		ranges.reset();
		check(ranges.take(0, true) == null && ranges.begin(writerA, fistA), "a reset forgets every run and the last writer");
	}

	private static void verifyWriter() {
		for (Method method : VertexConsumer.class.getMethods()) {
			if (Modifier.isStatic(method.getModifiers())) {
				continue;
			}
			try {
				check(BarrageRangeWriter.class.getMethod(method.getName(), method.getParameterTypes()).getDeclaringClass()
						== BarrageRangeWriter.class, "the fist writer inherits " + method + ": its vertices would go uncounted");
			}
			catch (NoSuchMethodException error) {
				throw new AssertionError(error);
			}
		}
		int[] fetches = {0};
		List<String> calls = new ArrayList<>();
		Supplier<VertexConsumer> batch = () -> {
			fetches[0]++;
			return recording(calls);
		};
		BarrageRanges ranges = new BarrageRanges();
		Object fistA = new Object();
		Object fistB = new Object();
		BarrageRangeWriter first = new BarrageRangeWriter(ranges, batch, fistA);
		BarrageRangeWriter second = new BarrageRangeWriter(ranges, batch, fistB);
		quad(first);
		check(fetches[0] == 1, "a fist fetches the batch's buffer when it starts writing");
		for (int i = 0; i < 4; i++) {
			check(first.addVertex(i, 0, 0).setColor(1, 2, 3, 4).setUv(0, 0).setOverlay(0).setLight(0).setNormal(0, 1, 0) == first,
					"chaining must stay on the fist writer, not hand out the batch's builder");
		}
		check(fetches[0] == 1, "a fist writing on keeps its buffer");
		second.setColor(9, 9, 9, 9);
		quad(second);
		check(fetches[0] == 2, "another fist fetches the buffer again");
		quad(first);
		check(fetches[0] == 3, "a fist writing again after another fetches the buffer again: a vanilla source may have drawn it");
		List<SurfaceRange> taken = ranges.take(16, true);
		check(List.of(new SurfaceRange(fistA, 0, 8), new SurfaceRange(fistB, 8, 4), new SurfaceRange(fistA, 12, 4)).equals(taken),
				"the writer must count one vertex per vertex, attributes none: " + taken);
		quad(first);
		check(fetches[0] == 4, "after the batch was drawn the next write fetches its buffer again");
		check(calls.stream().filter(call -> call.startsWith("addVertex")).count() == 20,
				"every vertex must reach the batch's buffer");
	}

	private static void verifyWithinRanges() {
		// Distances from the origin: fist A 1, 5, 3; fist B 4, 2. Each fist's far quads come first, the fists stay in order.
		Vector3f[] centroids = {new Vector3f(1, 0, 0), new Vector3f(5, 0, 0), new Vector3f(3, 0, 0),
				new Vector3f(4, 0, 0), new Vector3f(2, 0, 0)};
		List<SurfaceRange> fists = List.of(new SurfaceRange(new Object(), 0, 12), new SurfaceRange(new Object(), 12, 8));
		int[] order = BarrageRanges.withinRanges(fists, VertexSorting.DISTANCE_TO_ORIGIN).sort(centroids);
		check(Arrays.equals(order, new int[] {1, 2, 0, 3, 4}),
				"each fist's quads must be sorted apart, as its own mesh was: " + Arrays.toString(order));
		check(!Arrays.equals(order, VertexSorting.DISTANCE_TO_ORIGIN.sort(centroids)),
				"the example must tell a per-fist sort from a whole-batch sort");
		try {
			BarrageRanges.withinRanges(List.of(new SurfaceRange(new Object(), 0, 12)), VertexSorting.DISTANCE_TO_ORIGIN)
					.sort(centroids);
			throw new AssertionError("runs that leave quads out must not be drawn");
		}
		catch (IllegalStateException expected) {
			// the quads outside every run would keep index 0
		}
		try {
			new SurfaceRange(new Object(), 0, 6);
			throw new AssertionError("a run of part of a quad must be refused");
		}
		catch (IllegalArgumentException expected) {
			// six vertices are a quad and a half
		}
	}

	private static void verifyBatchWiring() {
		Path root = Path.of(System.getProperty("user.dir"));
		String types = read(root.resolve("src/main/java/rotp/core/client/rendertype/ModRenderTypes.java"));
		String funnel = between(types, "public static MultiBufferSource separateSurfaceBarrage(", "static final class SurfaceBodyState");
		// No setting (the owner, 12-03: optimisations that keep the picture apply everywhere). surfaceFastPaths is false only
		// while a measuring client compares the earlier drawing (StandSurfaceComparison); an overlay with its own replay shader
		// keeps a type per fist.
		check(!funnel.contains("ClientModSettings"), "the fist batch must not depend on any setting");
		ordered(funnel, "FistBatch batch = surfaceFastPaths && surface.replayShader == null",
				"return new BarrageVertexConsumer(body, swing -> {", "if (batch != null) {", "return batch.writer(fistGroup);",
				"StandSurfaceRenderType fist = surfaceType(");
		require(types, "body.emissionOrder, body.bodyPass, body.nearestSurface, false, null, false, true);");
		require(types, "batchType.shaderLitMaterial = body.shaderLitMaterial;");
		require(types, "!shape.barrageBatch() && shape.surfaceMaterial().sortOnUpload(), () -> {}, () -> {});");
		require(types, "this.ranges = shape.barrageBatch() ? new BarrageRanges() : null;");
		ordered(between(types, "private StandSurfaceRenderType use(", "private RenderType resolveQueuedBody("),
				"if (ranges != null) {", "ranges.reset();", "return this;");
		ordered(between(types, "public void draw(MeshData meshData) {", "private void drawFistBatch("),
				"if (ranges != null) {", "drawFistBatch(meshData, profileStart);", "return;", "if (drawsShaderLit()) {");
		ordered(between(types, "private void drawFistBatch(", "private static ByteBufferBuilder fistIndexStorage()"),
				"ranges.take(state.vertexCount(), state.mode() == Mode.QUADS);", "if (surfaceMaterial.sortOnUpload()) {",
				"meshData.sortQuads(fistIndexStorage(), BarrageRanges.withinRanges(fists, RenderSystem.getVertexSorting()));",
				"if (drawsShaderLit()) {", "StandShaderLitSurface.drawRanges(meshData, shaderLitMaterial, fists);",
				"StandDrainProfile.litDraw(profileStart);",
				"framebuffer.drawBodySurfaceRanges(meshData, surfaceMaterial, program, viewDepth, ownerId, emissionOrder, bodyPass,"
						+ " fists);");

		// The pack-lit fist batch goes through the same held-back queue as a body (ShaderLitOrder: after Accelerated Rendering's
		// opaque entities): uploaded once at the flush with its fists' runs, then drawn with one shader setup.
		String lit = read(root.resolve("src/main/java/rotp/core/client/rendertype/StandShaderLitSurface.java"));
		require(lit, "static void drawRanges(MeshData meshData, RenderType material, List<SurfaceRange> fists) {\n"
				+ "		submit(meshData, material, List.copyOf(fists));");
		require(lit, "static void draw(MeshData meshData, RenderType material) {\n		submit(meshData, material, null);");
		String submit = between(lit, "private static void submit(", "static void levelBegins() {");
		check(submit.split("buffer\\.upload\\(meshData\\);", -1).length == 2 && !submit.contains("getSequentialBuffer"),
				"a fist batch must be uploaded once at the flush, and the shared sequential index type must not be fixed then");
		ordered(submit, "VertexFormat.IndexType sortedIndices = meshData.indexBuffer() != null ? meshData.drawState().indexType() : null;",
				"buffer.upload(meshData);",
				"LitBody body = new LitBody(buffer, material, modelView, projection, fists, mode, sortedIndices);",
				"HELD_BACK.add(body);", "drawUploaded(body);");
		String uploaded = between(lit, "private static void drawUploaded(LitBody body) {", "private static void drawFists(");
		ordered(uploaded, "material.setupRenderState();", "TIMER.begin();", "buffer.bind();", "if (body.fists() != null) {",
				"drawFists(body, shader);", "return;", "buffer.drawWithShader(modelView, projection, shader);",
				"finally {", "TIMER.end();", "VertexBuffer.unbind();", "material.clearRenderState();");
		String fists = between(lit, "private static void drawFists(", "private static void drawRange(");
		require(fists, "VertexFormat.IndexType indexType = body.sortedIndices() != null ? body.sortedIndices()\n"
				+ "				: RenderSystem.getSequentialBuffer(mode).type();");
		int loop = fists.indexOf("for (SurfaceRange range : body.fists()) {");
		check(loop > 0 && fists.split("shader\\.apply\\(\\);", -1).length == 2 && fists.indexOf("shader.apply();") < loop
						&& fists.indexOf("shader.setDefaultUniforms(mode, body.modelView(), body.projection(),") < fists.indexOf("shader.apply();")
						&& fists.indexOf("shader.clear();") > loop,
				"a fist batch must be set up once, outside its fists' loop, and its shader cleared after it");
		String body = fists.substring(loop);
		ordered(body, "RenderSystem.colorMask(false, false, false, false);", "RenderSystem.depthMask(true);",
				"drawRange(mode, indexType, range);", "RenderSystem.colorMask(true, true, true, true);", "RenderSystem.depthMask(false);",
				"drawRange(mode, indexType, range);");
		check(body.substring(0, body.indexOf("finally {")).split("drawRange\\(", -1).length == 3,
				"each fist must be drawn twice, depth alone and then colour");
		require(lit, "GlStateManager._drawElements(mode.asGLMode, range.indexCount(), indexType.asGLType,\n"
				+ "				(long) range.firstIndex() * indexType.bytes);");
	}

	private static void quad(VertexConsumer consumer) {
		for (int i = 0; i < 4; i++) {
			consumer.addVertex(i, 0, 0, 0xFFFFFFFF, 0, 0, 0, 0xF000F0, 0, 1, 0);
		}
	}

	private static VertexConsumer recording(List<String> calls) {
		return (VertexConsumer) java.lang.reflect.Proxy.newProxyInstance(
				VertexConsumer.class.getClassLoader(), new Class<?>[] {VertexConsumer.class},
				(proxy, method, args) -> {
					calls.add(method.getName());
					return method.getReturnType() == void.class ? null : proxy;
				});
	}

	private static String between(String source, String start, String end) {
		int from = source.indexOf(start);
		int to = source.indexOf(end, Math.max(0, from));
		check(from >= 0 && to > from, "missing source scope: " + start);
		return source.substring(from, to);
	}

	private static void ordered(String source, String... tokens) {
		int at = -1;
		for (String token : tokens) {
			int next = source.indexOf(token, at + 1);
			check(next > at, "missing or out of order fist batch step: " + token);
			at = next;
		}
	}

	private static void require(String source, String expected) {
		check(source.contains(expected), "missing fist batch contract: " + expected);
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + path, error);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
