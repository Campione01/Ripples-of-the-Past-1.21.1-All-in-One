package rotp.core.client.shader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.joml.Matrix4f;

/**
 * Each queued Stand surface group keeps its clear, depth seed and resolve to the box its geometry can reach; outside it the
 * resolve discards every texel anyway, so the picture is the same.
 */
public final class SurfaceScreenRectSmokeTest {
	private SurfaceScreenRectSmokeTest() {}

	public static void runChecks() {
		verifyPixels();
		verifyUnion();
		verifyNdcBounds();
		verifyDrainKeepsGroupsToTheirBoxes();
	}

	private static void verifyPixels() {
		int margin = margin();
		check(margin == 2, "the box margin must cover rounding and the TAA/upscaler jitter: 2 px, not " + margin);
		expect(SurfaceScreenRect.pixels(new float[] {-0.5F, -0.75F, 0.5F, 0.25F}, 1000, 500, margin),
				new int[] {248, 60, 504, 255}, "a box in front of the camera");
		expect(SurfaceScreenRect.pixels(null, 1000, 500, margin), new int[] {0, 0, 1000, 500},
				"unknown bounds must keep the whole target");
		expect(SurfaceScreenRect.pixels(new float[] {-1.0F, -1.0F, 1.0F, 1.0F}, 1000, 500, margin), new int[] {0, 0, 1000, 500},
				"the margin must stay within the target");
		expect(SurfaceScreenRect.pixels(new float[] {-2.0F, -0.25F, 0.125F, 0.375F}, 1000, 500, margin),
				new int[] {0, 185, 565, 161}, "a box past the left edge");
		expect(SurfaceScreenRect.pixels(new float[] {-1.0E30F, -1.0E30F, 1.0E30F, 1.0E30F}, 1000, 500, margin),
				new int[] {0, 0, 1000, 500}, "huge bounds");
		check(SurfaceScreenRect.isEmpty(SurfaceScreenRect.pixels(new float[] {1.5F, 0.0F, 2.0F, 0.5F}, 1000, 500, margin)),
				"a box right of the screen touches nothing");
		check(SurfaceScreenRect.isEmpty(SurfaceScreenRect.pixels(new float[] {-0.5F, -3.0F, 0.5F, -1.1F}, 1000, 500, margin)),
				"a box below the screen touches nothing");
		check(!SurfaceScreenRect.isEmpty(SurfaceScreenRect.pixels(new float[] {1.001F, 0.0F, 1.5F, 0.5F}, 1000, 500, margin)),
				"a box within the margin of the edge must keep its edge pixels");
	}

	private static void verifyUnion() {
		int[] empty = {0, 0, 0, 0};
		int[] a = {0, 0, 10, 10};
		int[] b = {20, 30, 10, 5};
		expect(SurfaceScreenRect.union(empty, a), a, "an empty box adds nothing");
		expect(SurfaceScreenRect.union(a, empty), a, "an empty box adds nothing");
		expect(SurfaceScreenRect.union(a, b), new int[] {0, 0, 30, 35}, "two boxes join into the box holding both");
		expect(SurfaceScreenRect.union(b, a), new int[] {0, 0, 30, 35}, "the union does not depend on the order");
	}

	private static void verifyNdcBounds() {
		// 90 degrees vertically at aspect 1: a point lands at x / -z, y / -z.
		Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(90.0), 1.0F, 0.05F, 100.0F);
		float[] box = {-1.0F, -1.0F, -4.0F, 1.0F, 0.5F, -2.0F};
		float[] bounds = SurfaceScreenRect.ndcBounds(box, projection, new Matrix4f());
		close(bounds, new float[] {-0.5F, -0.5F, 0.5F, 0.25F}, "a box in front of the camera");
		float[] moved = SurfaceScreenRect.ndcBounds(new float[] {-1.0F, -1.0F, 6.0F, 1.0F, 0.5F, 8.0F}, projection,
				new Matrix4f().translation(0.0F, 0.0F, -10.0F));
		close(moved, new float[] {-0.5F, -0.5F, 0.5F, 0.25F}, "the model-view transform must place the box first");
		check(SurfaceScreenRect.ndcBounds(new float[] {-1.0F, -1.0F, -4.0F, 1.0F, 1.0F, 1.0F}, projection, new Matrix4f()) == null,
				"a box reaching the camera plane must keep the whole target");
		check(SurfaceScreenRect.ndcBounds(new float[] {-1.0F, -1.0F, 2.0F, 1.0F, 1.0F, 4.0F}, projection, new Matrix4f()) == null,
				"a box behind the camera must keep the whole target");
		check(SurfaceScreenRect.ndcBounds(null, projection, new Matrix4f()) == null, "unreadable positions must keep the whole target");
	}

	private static void verifyDrainKeepsGroupsToTheirBoxes() {
		Path root = Path.of(System.getProperty("user.dir"));
		String framebuffer = read(root.resolve("src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java"));
		String drain = between(framebuffer, "private void drainBodySurfaces(", "private static int[] groupBox(");
		ordered(drain, "boolean scissorGroups = !StandSurfaceComparison.earlierDrawing();",
				"GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBefore);", "RenderSystem.disableScissor();",
				"for (List<StandSurfaceDraw> group : groups) {", "int[] box = scissorGroups ? groupBox(group, width, height) : null;",
				"if (box != null && SurfaceScreenRect.isEmpty(box)) {", "continue;",
				"RenderSystem.enableScissor(box[0], box[1], box[2], box[3]);", "surfaceBuffer.clear(",
				"copySceneDepthFrom(surfaceBuffer, sourceFramebuffer", "draw.draw();", "resolveBodySurface();", "finally {",
				"if (box != null) {", "RenderSystem.disableScissor();", "usedThisFrame = true;", "finally {",
				"GlStateManager._scissorBox(scissorBefore[0], scissorBefore[1], scissorBefore[2], scissorBefore[3]);",
				"RenderSystem.restoreGlState(glState);");
		String groupBox = between(framebuffer, "private static int[] groupBox(", "private void clearPendingSurfaces()");
		check(groupBox.contains("SurfaceScreenRect.union(box,")
						&& groupBox.contains("SurfaceScreenRect.pixels(draw.ndcBounds(), width, height, SurfaceScreenRect.MARGIN)"),
				"a group's box must hold every one of its surfaces, in the drain's target size");
		String queue = between(framebuffer, "public void drawBodySurface(", "private void drainBodySurfaces(");
		ordered(queue, "drawStandSurface(meshData, surfaceMaterial, ModShaders.getInstance().coreStandTranslucent,",
				"queueBodySurface(meshData, surfaceMaterial, program, true,",
				"queueBodySurface(meshData, surfaceMaterial, replayShader, false,",
				"replayShader, viewDepth, ownerId, groupKey, emissionOrder, bodyPass, knownTransform);");
		String draw = read(root.resolve("src/main/java/rotp/core/client/shader/StandSurfaceDraw.java"));
		check(draw.contains("float[] ndcBounds = knownTransform\n"
						+ "                    ? SurfaceScreenRect.ndcBounds(box, snapshot.projection(), snapshot.modelView()) : null;"),
				"only a surface drawn with the vanilla entity vertex stage may be kept to its box");
		// Outside a group's box the resolve writes nothing: it discards every texel the group left transparent.
		String resolve = read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/stand_surface_resolve.fsh"));
		check(resolve.contains("if (surfaceColor.a <= 0.0) {\n        discard;"), "the resolve must discard what a group left empty");
		String program = read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/stand_translucent.json"));
		check(program.contains("\"vertex\": \"rendertype_entity_translucent\""),
				"the queued surface shader must place vertices with vanilla's entity vertex stage");
		String unlit = read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/stand_translucent_unlit.vsh"));
		check(unlit.contains("gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);"),
				"the unlit queued surface shader must place vertices as vanilla's entity vertex stage does");
	}

	// Read from the class as loaded: javac copies a constant into every class that names it.
	private static int margin() {
		try {
			return SurfaceScreenRect.class.getDeclaredField("MARGIN").getInt(null);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("the box margin cannot be read", error);
		}
	}

	private static void expect(int[] actual, int[] expected, String what) {
		check(Arrays.equals(actual, expected), what + ": expected " + Arrays.toString(expected) + ", got " + Arrays.toString(actual));
	}

	private static void close(float[] actual, float[] expected, String what) {
		check(actual != null, what + ": no bounds");
		for (int i = 0; i < expected.length; i++) {
			check(Math.abs(actual[i] - expected[i]) < 1.0E-5F,
					what + ": expected " + Arrays.toString(expected) + ", got " + Arrays.toString(actual));
		}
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
			check(next > at, "missing or out of order Stand group scissor step: " + token);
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
