package rotp.core.client.shader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R773 (owner, 12-03: optimisations must reach every setting): each queued Stand group seeded its scratch with the world's
 * depth by a depth blit, and a depth blit copies the whole target whatever the scissor, so a barrage of about thirty fists
 * paid about thirty whole 4K copies (3.5-4.3 ms GPU without a shader pack). The drain now copies the world's depth once and
 * each group takes its depth from that copy with a depth-only pass kept to its screen box. The earlier drawing, for a
 * measuring client only (StandSurfaceComparison), keeps the blit per group.
 */
public final class StandDepthSeedSmokeTest {
	private StandDepthSeedSmokeTest() {}

	public static void main(String[] args) {
		runChecks();
		System.out.println("Stand depth seed checks passed");
	}

	public static void runChecks() {
		Path root = Path.of(System.getProperty("user.dir"));
		String framebuffer = read(root.resolve("src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java"));
		String drain = between(framebuffer, "private void drainBodySurfaces(", "private static int[] groupBox(");
		ordered(drain, "boolean scissorGroups = !StandSurfaceComparison.earlierDrawing();",
				"boolean seedFromCopy = scissorGroups && depthSeedShader != null;", "if (seedFromCopy) {",
				"ensureSize(seedDepth, width, height);",
				"copySceneDepthFrom(seedDepth, sourceFramebuffer, world.x(), world.y(), width, height);",
				"StandDrainProfile.mark(StandDrainProfile.Step.PREPARE);",
				"for (List<StandSurfaceDraw> group : groups) {",
				"RenderSystem.enableScissor(box[0], box[1], box[2], box[3]);", "surfaceBuffer.clear(Minecraft.ON_OSX);",
				"if (seedFromCopy) {", "seedGroupDepth();", "else {",
				"copySceneDepthFrom(surfaceBuffer, sourceFramebuffer, world.x(), world.y(), width, height);",
				"StandDrainProfile.mark(StandDrainProfile.Step.SEED);", "draw.draw();");
		check(drain.split("copySceneDepthFrom\\(seedDepth,", -1).length == 2
						&& drain.indexOf("copySceneDepthFrom(seedDepth,") < drain.indexOf("for (List<StandSurfaceDraw> group : groups) {"),
				"the world's depth must be copied once per drain, before the groups");

		String seed = between(framebuffer, "private void seedGroupDepth() {", "private boolean ensureSize(");
		ordered(seed, "surfaceBuffer.bindWrite(true);",
				"depthSeedShader.setSampler(\"SceneDepthSampler\", seedDepth.getDepthTextureId());", "depthSeedShader.apply();",
				"RenderSystem.colorMask(false, false, false, false);", "RenderSystem.enableDepthTest();",
				"RenderSystem.depthFunc(GL11.GL_ALWAYS);", "RenderSystem.depthMask(true);", "drawSurfaceQuad();",
				"finally {", "depthSeedShader.clear();");
		check(!seed.contains("disableScissor") && !seed.contains("enableScissor"),
				"the seed pass must stay within the group's scissor box");

		ordered(between(framebuffer, "public void loadCoreShaders(", "public void resize("),
				"JojoMod.resLoc(\"stand_depth_seed\")", "shader -> depthSeedShader = shader);");
		ordered(between(framebuffer, "public void close() {", "public void beginFrame() {"),
				"if (seedDepth != null) {", "seedDepth.destroyBuffers();", "seedDepth = null;");

		Path shaders = root.resolve("src/main/resources/assets/jojo_ripples/shaders/core");
		String fragment = read(shaders.resolve("stand_depth_seed.fsh"));
		require(fragment, "gl_FragDepth = texelFetch(SceneDepthSampler, ivec2(gl_FragCoord.xy), 0).r;");
		check(!fragment.contains("discard"), "the seed must write every texel of the box");
		String program = read(shaders.resolve("stand_depth_seed.json"));
		require(program, "\"vertex\": \"blit_screen\"");
		require(program, "\"fragment\": \"jojo_ripples:stand_depth_seed\"");
		require(program, "{ \"name\": \"SceneDepthSampler\" }");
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
			check(next > at, "missing or out of order depth seed step: " + token);
			at = next;
		}
	}

	private static void require(String source, String expected) {
		check(source.contains(expected), "missing depth seed contract: " + expected);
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
