package rotp.core.client.shader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The barrage fists of one Stand body share one upload in the Stand queue: it must outlive every fist's draw and be deleted
 * exactly once, also when queuing or draining fails part-way (ac81's review of d2).
 */
public final class StandSurfaceSharedMeshSmokeTest {
	private StandSurfaceSharedMeshSmokeTest() {}

	public static void runChecks() {
		verifySharedUpload();
		verifyFailurePaths();
		verifyQueueWiring();
	}

	private static final class Upload implements AutoCloseable {
		private int closes;

		@Override
		public void close() {
			closes++;
		}
	}

	private record View(StandSurfaceDraw.SharedMesh shared, boolean[] closed) implements AutoCloseable {
		@Override
		public void close() {
			if (!closed[0]) {
				closed[0] = true;
				shared.release();
			}
		}
	}

	private static void verifySharedUpload() {
		Upload upload = new Upload();
		StandSurfaceDraw.SharedMesh shared = new StandSurfaceDraw.SharedMesh(upload);
		List<View> views = StandSurfaceDraw.shareAmong(shared, 3, index -> new View(shared, new boolean[1]));
		check(views.size() == 3 && upload.closes == 0, "the upload must outlive the capture while its draws wait");
		views.get(0).close();
		views.get(0).close();
		views.get(2).close();
		check(upload.closes == 0 && !shared.isClosed(), "the upload must outlive every draw still waiting");
		views.get(1).close();
		check(upload.closes == 1 && shared.isClosed(), "the last draw to close must delete the upload, once");

		Upload unused = new Upload();
		StandSurfaceDraw.SharedMesh none = new StandSurfaceDraw.SharedMesh(unused);
		check(StandSurfaceDraw.shareAmong(none, 0, index -> new View(none, new boolean[1])).isEmpty() && unused.closes == 1,
				"an upload no draw took must be deleted at once");
	}

	private static void verifyFailurePaths() {
		Upload upload = new Upload();
		StandSurfaceDraw.SharedMesh shared = new StandSurfaceDraw.SharedMesh(upload);
		List<View> made = new ArrayList<>();
		try {
			StandSurfaceDraw.shareAmong(shared, 3, index -> {
				if (index == 2) {
					throw new IllegalStateException("capture failed");
				}
				View view = new View(shared, new boolean[1]);
				made.add(view);
				return view;
			});
			throw new AssertionError("a failed capture must not be swallowed");
		}
		catch (IllegalStateException expected) {
			check("capture failed".equals(expected.getMessage()), "the capture's own failure must reach the caller");
		}
		check(made.size() == 2 && made.stream().allMatch(view -> view.closed()[0]),
				"the draws made before a failure must be closed");
		check(upload.closes == 1 && shared.isClosed(), "a failure part-way must still delete the upload, once");

		// A drain that throws closes every queued draw in clearPendingSurfaces: the upload goes with the last one.
		Upload drained = new Upload();
		StandSurfaceDraw.SharedMesh queued = new StandSurfaceDraw.SharedMesh(drained);
		List<View> pending = StandSurfaceDraw.shareAmong(queued, 2, index -> new View(queued, new boolean[1]));
		RuntimeException failure = new RuntimeException("drain failed");
		for (View view : pending) {
			try {
				view.close();
			}
			catch (RuntimeException error) {
				failure.addSuppressed(error);
			}
		}
		check(drained.closes == 1 && failure.getSuppressed().length == 0, "closing the queue after a failed drain must free the upload");
		try {
			queued.release();
			throw new AssertionError("a shared upload released too often must say so");
		}
		catch (IllegalStateException expected) {
			// the count never goes below zero, so it can never be deleted twice
		}
	}

	private static void verifyQueueWiring() {
		Path root = Path.of(System.getProperty("user.dir"));
		String draw = read(root.resolve("src/main/java/rotp/core/client/shader/StandSurfaceDraw.java"));
		String capture = between(draw, "public static List<StandSurfaceDraw> captureRanges(", "static <T extends AutoCloseable> List<T> shareAmong(");
		ordered(capture, "try (meshData) {", "boxes.add(positionBounds(meshData, range.firstVertex(), range.vertexCount()));",
				"SharedMesh shared = new SharedMesh(vertexBuffer);", "vertexBuffer.upload(meshData);", "shared.release();",
				"return shareAmong(shared, ranges.size(), index -> {",
				"geometryViewDepth(box, snapshot.modelView(), viewDepth)", "range.groupKey()",
				"SurfaceScreenRect.ndcBounds(box, snapshot.projection(), snapshot.modelView())");
		String share = between(draw, "static <T extends AutoCloseable> List<T> shareAmong(", "static final class SharedMesh {");
		ordered(share, "shared.retain();", "catch (RuntimeException | Error failure) {", "shared.release();",
				"catch (RuntimeException | Error failure) {", "made.close();", "finally {", "shared.release();");
		String close = between(draw, "public void close() {", "private record Snapshot(");
		ordered(close, "if (!closed) {", "closed = true;", "if (shared != null) {", "shared.release();", "vertexBuffer.close();");
		String replay = between(draw, "public void draw() {", "public void close() {");
		ordered(replay, "if (range == null) {", "vertexBuffer.draw();",
				"VertexFormat.IndexType indexType = sortedIndices != null ? sortedIndices",
				": RenderSystem.getSequentialBuffer(mode).type();",
				"GlStateManager._drawElements(mode.asGLMode, range.indexCount(), indexType.asGLType,",
				"(long) range.firstIndex() * indexType.bytes);");
		String framebuffer = read(root.resolve("src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java"));
		String queue = between(framebuffer, "public void drawBodySurfaceRanges(", "private void queueBodySurface(");
		ordered(queue, "StandSurfaceDraw.captureRanges(meshData, surfaceMaterial,", "pendingSurfaces.add(draw);", "queued++;",
				"catch (Throwable error) {", "for (int i = queued; i < draws.size(); i++) {", "draws.get(i).close();", "throw error;");
		String drain = between(framebuffer, "private void drainBodySurfaces(", "private static int[] groupBox(");
		check(drain.lastIndexOf("finally {") < drain.lastIndexOf("clearPendingSurfaces();"),
				"a failed drain must still close every queued draw");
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
			check(next > at, "missing or out of order shared upload step: " + token);
			at = next;
		}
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
