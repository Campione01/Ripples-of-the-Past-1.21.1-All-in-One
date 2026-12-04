package rotp.core.client.shader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import rotp.core.client.shader.StandDrainProfile.Step;

/** The opt-in Stand drain profile: off unless asked for, its per-frame sums, and where the Stand queue reports to it. */
public final class StandDrainProfileSmokeTest {
	private StandDrainProfileSmokeTest() {}

	public static void runChecks() {
		verifyOffUnlessAskedFor();
		verifySums();
		verifyHooks();
	}

	private static void verifyOffUnlessAskedFor() {
		check(System.getProperty("rotp.standDrainProfile") != null || !StandDrainProfile.ENABLED,
				"the Stand drain profile must stay off unless -Drotp.standDrainProfile=true asks for it");
	}

	private static void verifySums() {
		StandDrainProfile.Stats stats = new StandDrainProfile.Stats();
		// Frame 1 drains twice (before translucent terrain, then after the level): 5 groups in that frame. Group shares of the
		// target: 0.5, 0.4 and one skipped; 0.1 and 0.2; 1, 0.5, 0.5 and one skipped.
		stats.drain(1, 3, 5, 2, 0.9, 1, 1_000_000);
		stats.drain(1, 2, 2, 1, 0.3, 0, 1_000_000);
		stats.litDraw(1, 250_000);
		stats.drain(2, 4, 4, 1, 2.0, 1, 2_000_000);
		stats.litDraw(2, 250_000);
		List<Step> steps = Arrays.asList(null, Step.PREPARE, Step.SEED, Step.DRAW, Step.RESOLVE, Step.SEED, Step.DRAW,
				Step.RESOLVE, Step.RESTORE, Step.COMPOSITE);
		long[] gaps = {0, 100_000, 10_000, 20_000, 300_000, 10_000, 20_000, 300_000, 5_000, 400_000};
		long[] timestamps = new long[gaps.length];
		long time = 7_000_000_000L;
		for (int i = 0; i < gaps.length; i++) {
			time += gaps[i];
			timestamps[i] = time;
		}
		stats.gpu(steps, timestamps);
		check(!stats.due(), "two frames must not be due for a report");
		String report = stats.report(60);
		check(report.equals("Stand drain profile over 2 frames: per frame 1.50 drains, 4.50 groups (max 5, 1.00 skipped off screen, "
						+ "35.6% of the target each), 5.50 surface draws, "
						+ "1.00 lit draws; 1.33 Stands per drain; CPU ms per frame: drain 2.0000, lit 0.2500; "
						+ "GPU ms per drain (1 read): prepare 0.1000, seed 0.0200, draw 0.0400, resolve 0.6000, restore 0.0050, "
						+ "composite 0.4000; client fps 60"),
				"the profile's per-frame sums are wrong: " + report);

		stats.drain(3, 1, 1, 1, 1.0, 0, 0);
		check(stats.report(60).startsWith("Stand drain profile over 1 frames: per frame 1.00 drains, 1.00 groups (max 1, "
						+ "0.00 skipped off screen, 100.0% of the target each),"),
				"a report must start the next one from zero");
		for (int frame = 0; frame < StandDrainProfile.REPORT_FRAMES - 1; frame++) {
			stats.litDraw(frame, 0);
		}
		check(!stats.due(), "a report is due only after REPORT_FRAMES frames");
		stats.litDraw(-1, 0);
		check(stats.due(), "a report is due after REPORT_FRAMES frames");
	}

	private static void verifyHooks() {
		Path root = Path.of(System.getProperty("user.dir"));
		String framebuffer = read(root.resolve("src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java"));
		String composite = between(framebuffer, "private void compositeAndReset(", "private record DepthSource(");
		ordered(composite, "StandDrainProfile.beginDrain();", "drainBodySurfaces(earlyWorld);",
				"StandDrainProfile.mark(StandDrainProfile.Step.RESTORE);", "compositeToTarget(earlyWorld, earlyTarget);",
				"StandDrainProfile.mark(StandDrainProfile.Step.COMPOSITE);", "finally {", "StandDrainProfile.endDrain();");
		String drain = between(framebuffer, "private void drainBodySurfaces(", "private void clearPendingSurfaces()");
		ordered(drain, "copySceneDepthFrom(buffer, sourceFramebuffer", "StandDrainProfile.mark(StandDrainProfile.Step.PREPARE);",
				"for (List<StandSurfaceDraw> group : groups) {", "StandDrainProfile.group(group.size(), group.getFirst().ownerId(),",
				"copySceneDepthFrom(surfaceBuffer, sourceFramebuffer", "StandDrainProfile.mark(StandDrainProfile.Step.SEED);",
				"draw.draw();", "StandDrainProfile.mark(StandDrainProfile.Step.DRAW);", "resolveBodySurface();",
				"StandDrainProfile.mark(StandDrainProfile.Step.RESOLVE);");
		String types = read(root.resolve("src/main/java/rotp/core/client/rendertype/ModRenderTypes.java"));
		ordered(between(types, "public void draw(MeshData meshData) {", "private record StandTranslucentState("),
				"long profileStart = StandDrainProfile.ENABLED ? System.nanoTime() : 0L;", "if (drawsShaderLit()) {",
				"StandShaderLitSurface.draw(meshData, shaderLitMaterial);\n\t\t\t\tStandDrainProfile.litDraw(profileStart);", "return;");
		String profile = read(root.resolve("src/main/java/rotp/core/client/shader/StandDrainProfile.java"));
		check(profile.contains("public static final boolean ENABLED = Boolean.getBoolean(\"rotp.standDrainProfile\");"),
				"the Stand drain profile must be opted into by its system property");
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
			check(next > at, "missing or out of order Stand drain profile hook: " + token);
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
