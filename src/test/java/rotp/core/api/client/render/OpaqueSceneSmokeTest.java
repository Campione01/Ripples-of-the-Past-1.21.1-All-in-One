package rotp.core.api.client.render;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** When a copy of the opaque scene's depth is run, and, from the sources, where the level's drawing calls it. No GL. */
public final class OpaqueSceneSmokeTest {
	private static final String HOOKS = "src/main/java/rotp/core/mixin/client/standshader/";

	private OpaqueSceneSmokeTest() {}

	public static void run() {
		int[] taken = {0};
		OpaqueScene.beginFrame();
		OpaqueScene.whenDrawn(false, () -> taken[0]++);
		check(taken[0] == 1, "with nothing held back the copy is taken at once");
		OpaqueScene.beforeTranslucents();
		check(taken[0] == 1, "a copy taken at once is not taken again");
		OpaqueScene.whenDrawn(true, () -> taken[0]++);
		check(taken[0] == 1, "while the bodies are held back no copy is taken");
		OpaqueScene.beforeTranslucents();
		OpaqueScene.beforeTranslucents();
		check(taken[0] == 2, "the copy is taken once the bodies are drawn, and once");
		OpaqueScene.whenDrawn(true, () -> taken[0]++);
		OpaqueScene.beginFrame();
		OpaqueScene.beforeTranslucents();
		check(taken[0] == 2, "a copy left by a frame that was broken off is not taken in the next");

		String head = read(HOOKS + "AddRenderStageLevelRendererMixin.java");
		int begin = head.indexOf("OpaqueScene.beginFrame();");
		check(begin > head.indexOf("@Inject(method = \"renderLevel\", at = @At(\"HEAD\"))")
				&& begin < head.indexOf("@Inject(method = \"doEntityOutline\""),
				"what a broken frame left must be dropped at the head of every level render");
		String terrain = read(HOOKS + "StandTranslucencyLevelRendererMixin.java");
		int copies = terrain.indexOf("OpaqueScene.beforeTranslucents();");
		check(copies > terrain.indexOf("if (renderType == RenderType.translucent()) {")
				&& copies < terrain.indexOf("standTranslucencyFramebuffer.beforeTranslucentTerrain();"),
				"the depth must be copied just before the translucent terrain, before the Stands join the world");
	}

	private static String read(String path) {
		try {
			return Files.readString(Path.of(System.getProperty("user.dir"), path), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
