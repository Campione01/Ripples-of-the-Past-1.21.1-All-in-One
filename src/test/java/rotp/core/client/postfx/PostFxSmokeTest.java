package rotp.core.client.postfx;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Function;

/**
 * The post pass helpers' pure parts: include splicing and the depth copies' plan; and, from their sources, the GL state
 * the steps keep. No GL.
 */
public final class PostFxSmokeTest {
	private static final long SECOND = 1_000_000_000L;

	private PostFxSmokeTest() {}

	public static void run() {
		includes();
		depthPlan();
		glState();
	}

	public static void main(String[] args) {
		run();
		System.out.println("post pass includes, depth copy plan and GL state kept checked");
	}

	private static void includes() {
		Map<String, String> files = Map.of(
				"main.fsh", "#version 330 core\n#include \"a.glsl\"\n#include \"a.glsl\"\n  #include \"b.glsl\"\nvoid main() {}",
				"include/a.glsl", "float shared_a() { return 1.0; }",
				"include/b.glsl", "#include \"a.glsl\"\nfloat only_b() { return shared_a(); }",
				"missing.fsh", "#include \"gone.glsl\"",
				"bad.fsh", "#include <a.glsl>");
		Function<String, String> read = path -> {
			String text = files.get(path);
			if (text == null) {
				throw new IllegalStateException("no shader file " + path);
			}
			return text;
		};
		String expanded = PostFxProgram.expand("main.fsh", read);
		check(count(expanded, "float shared_a()") == 1, "an include must be spliced exactly once:\n" + expanded);
		check(count(expanded, "float only_b()") == 1 && expanded.indexOf("shared_a()") < expanded.indexOf("only_b()"),
				"a nested include must be spliced before its user:\n" + expanded);
		check(!expanded.contains("#include") && expanded.startsWith("#version 330 core\n") && expanded.contains("void main() {}"),
				"the file around its includes must be kept:\n" + expanded);
		try {
			PostFxProgram.expand("missing.fsh", read);
			throw new AssertionError("a missing include must throw");
		}
		catch (IllegalStateException expected) {
			check(expected.getMessage().contains("include/gone.glsl"), "a missing include must be named: " + expected.getMessage());
		}
		try {
			PostFxProgram.expand("bad.fsh", read);
			throw new AssertionError("a malformed include must throw");
		}
		catch (IllegalStateException expected) {
			check(expected.getMessage().startsWith("bad include"), "a malformed include must say so: " + expected.getMessage());
		}
		check(PostFxProgram.normalize("shaders/rain/../common/./x.glsl").equals("shaders/common/x.glsl"),
				"a path's steps must be taken");
	}

	private static void depthPlan() {
		SceneDepth.Plan plan = new SceneDepth.Plan();
		check(plan.beginFrame(false, 800, 600, 0) == SceneDepth.Plan.Targets.NONE, "no ask: no targets");
		for (SceneDepth.Plan.Stage stage : SceneDepth.Plan.Stage.values()) {
			check(!plan.due(stage, true) && !plan.due(stage, false), "no ask: no copy at " + stage);
		}

		check(plan.beginFrame(true, 800, 600, SECOND) == SceneDepth.Plan.Targets.MAKE, "the first ask makes the targets");
		check(plan.width() == 800 && plan.height() == 600, "the targets take the frame's size");
		check(plan.due(SceneDepth.Plan.Stage.OPAQUE, true), "an ask: copy A at the opaque scene");
		plan.taken(SceneDepth.Plan.Stage.OPAQUE);
		check(!plan.due(SceneDepth.Plan.Stage.OPAQUE, true) && plan.hasA(), "copy A is taken once a frame");
		check(plan.due(SceneDepth.Plan.Stage.BEFORE_COMPOSITES, true), "with a pack: copy B before its composites");
		plan.taken(SceneDepth.Plan.Stage.BEFORE_COMPOSITES);
		check(!plan.due(SceneDepth.Plan.Stage.AFTER_LEVEL, true) && plan.hasB(), "with a pack: copy B is not taken again");

		check(plan.beginFrame(true, 800, 600, 2 * SECOND) == SceneDepth.Plan.Targets.KEEP, "a same-size ask keeps the targets");
		check(!plan.hasA() && !plan.hasB(), "a new frame starts with no copy");
		check(!plan.due(SceneDepth.Plan.Stage.BEFORE_COMPOSITES, false), "without a pack nothing runs before composites");
		check(plan.due(SceneDepth.Plan.Stage.AFTER_LEVEL, false), "without a pack: copy B at the end of the level");

		check(plan.beginFrame(false, 800, 600, 3 * SECOND) == SceneDepth.Plan.Targets.KEEP, "an unasked frame keeps the targets");
		for (SceneDepth.Plan.Stage stage : SceneDepth.Plan.Stage.values()) {
			check(!plan.due(stage, true) && !plan.due(stage, false), "an unasked frame takes no copy at " + stage);
		}
		check(plan.beginFrame(false, 800, 600, 2 * SECOND + 99 * SECOND / 10)
				== SceneDepth.Plan.Targets.KEEP, "targets unasked for 9.9 s are kept");
		check(plan.beginFrame(false, 800, 600, 2 * SECOND + 10 * SECOND) == SceneDepth.Plan.Targets.RELEASE,
				"targets unasked for 10 s are released");
		check(!plan.made() && plan.beginFrame(false, 800, 600, 13 * SECOND) == SceneDepth.Plan.Targets.NONE,
				"released targets stay gone while unasked");

		check(plan.beginFrame(true, 800, 600, 14 * SECOND) == SceneDepth.Plan.Targets.MAKE, "an ask after release remakes the targets");
		check(plan.beginFrame(true, 1024, 768, 15 * SECOND) == SceneDepth.Plan.Targets.REMAKE
				&& plan.width() == 1024 && plan.height() == 768, "a size change remakes the targets at the new size");

		// a resource reload releases the targets outside the plan: the next ask makes them again
		plan.taken(SceneDepth.Plan.Stage.OPAQUE);
		plan.reset();
		check(!plan.made() && !plan.hasA() && !plan.due(SceneDepth.Plan.Stage.OPAQUE, false) && plan.width() == 0,
				"a reset plan has nothing made, taken or due");
		check(plan.beginFrame(true, 1024, 768, 16 * SECOND) == SceneDepth.Plan.Targets.MAKE,
				"the first ask after a reset makes the targets, though the size is the same");
		String depth = read("src/main/java/rotp/core/client/postfx/SceneDepth.java");
		String reload = between(depth, "private static void reload()", "@SubscribeEvent(priority = EventPriority.LOWEST)");
		check(depth.contains("event.registerReloadListener((ResourceManagerReloadListener) resources -> reload());")
				&& reload.contains("PostFxGl.saving(SceneDepth::release);") && reload.contains("PLAN.reset();")
				&& reload.contains("failed = false;"),
				"a resource reload must release the depth copies, reset their plan and try them again after a failure");
	}

	// what the steps keep of the GL state, read from their sources as no GL runs here
	private static void glState() {
		String gl = read("src/main/java/rotp/core/client/postfx/PostFxGl.java");
		String saved = between(gl, "public static final class Saved", "/** Runs a step");
		int plainMask = saved.indexOf("glColorMask(");
		check(plainMask >= 0 && plainMask == saved.lastIndexOf("glColorMask(") && plainMask < saved.indexOf("glColorMaski("),
				"the one plain colour mask must come before the masks of the single draw buffers, or it covers them all");
		check(saved.contains("blends[b] = glIsEnabledi(GL_BLEND, b);")
				&& saved.contains("glGetBooleani_v(GL_COLOR_WRITEMASK, b, m);") && saved.contains("glEnablei(GL_BLEND, b);")
				&& saved.contains("glColorMaski(b, colorMasks[b][0], colorMasks[b][1], colorMasks[b][2], colorMasks[b][3]);")
				&& saved.contains("bufferBlends[b][0] = glGetIntegeri(GL_BLEND_SRC_RGB, b);")
				&& saved.contains("blendBuffer(b, bufferBlends[b]);") && !saved.contains("toggle(GL_BLEND"),
				"a saved step must put back each draw buffer's blend switch and colour mask, and its blend function where"
						+ " the GL keeps one a buffer, not draw buffer 0's over all of them");
		String depth = read("src/main/java/rotp/core/client/postfx/SceneDepth.java");
		String copy = between(depth, "private static void copy(", "private static void build()");
		check(copy.contains("glDisablei(GL_BLEND, 0);") && copy.contains("glColorMaski(0, true, true, true, true);")
				&& copy.contains("glIsEnabledi(GL_BLEND, 0)") && copy.contains("glGetBooleani_v(GL_COLOR_WRITEMASK, 0, colorMask)")
				&& !copy.contains("glDisable(GL_BLEND)") && !copy.contains("glColorMask(") && !copy.contains("toggle(GL_BLEND"),
				"the depth copy must change and put back draw buffer 0's blend and mask alone");
		String texture = between(gl, "public static int texture2d(", "glTexImage2D");
		check(texture.contains("glActiveTexture(GL_TEXTURE0);") && texture.contains("glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);"),
				"a texture must be made on unit 0, which is saved, with no unpack buffer bound to be read from");
		String framebuffer = between(gl, "public static int framebuffer(", "glCheckFramebufferStatus");
		check(framebuffer.contains("read = buffers[i];") && framebuffer.contains("glReadBuffer(read);"),
				"a framebuffer must read from its first attachment, not from an empty attachment 0");
	}

	private static String read(String path) {
		try {
			return Files.readString(Path.of(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String between(String text, String from, String to) {
		int start = text.indexOf(from);
		int end = start < 0 ? -1 : text.indexOf(to, start);
		if (end < 0) {
			throw new AssertionError("no " + from + " ... " + to + " in the source");
		}
		return text.substring(start, end);
	}

	private static int count(String text, String part) {
		int found = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
			found++;
		}
		return found;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
