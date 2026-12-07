package rotp.core.client.cosmos;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.lwjgl.opengl.GL45C;
import org.lwjgl.opengl.GLCapabilities;

import rotp.core.client.cosmos.CosmosGlSupport.Failures;
import rotp.core.client.cosmos.CosmosGlSupport.Feature;
import rotp.core.client.cosmos.CosmosGlSupport.Snapshot;

/**
 * Which OpenGL contexts run the cosmos depth mask, its GPU readback and the void atlas: OpenGL 4.5, or a context that offers every
 * extension and entry point their code calls, which is what a 3.2 core context on a driver that reports 3.2.0 does. Judged from a
 * snapshot, with the lists checked against the code that calls, a driver's refusal of a shader checked to stick and to be news once,
 * and the core checked to ask for OpenGL 4.5 nowhere else.
 */
public final class CosmosGlSupportSmokeTest {
	private static final Path CORE_SOURCES = Path.of("src/main/java");
	private static final Path COSMOS = CORE_SOURCES.resolve("rotp/core/client/cosmos");
	private static final Path SHARED_JUDGEMENT = COSMOS.resolve("CosmosGlSupport.java");
	private static final Pattern GL_CALL = Pattern.compile("\\b(gl[A-Z][A-Za-z0-9]*)\\s*\\(");
	private static final Pattern COMMENT = Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n]*");
	private static final Pattern DECLARED_IN = Pattern.compile("GL(\\d)(\\d)C");
	private static final Pattern OPENGL_4X = Pattern.compile("\\bOpenGL4\\d\\b");
	private static final Pattern INFO_LOG = Pattern.compile("\\bgl(?:GetShaderInfoLog|GetProgramInfoLog)\\s*\\(");
	private static final Pattern REFUSAL_HOOK = Pattern.compile("\\bCosmosGlSupport\\.failed\\s*\\(");
	private static final Pattern SUPPORT_ASKED = Pattern.compile("\\bCosmosGlSupport\\.supported\\s*\\(");

	/** The contract of the lists, written out: an extension flag, or an entry point as its pointer in LWJGL's capabilities. */
	private static final List<String> MASK = List.of(
			"GL_ARB_direct_state_access", "glGetTextureLevelParameteriv", "glCreateTextures", "glTextureParameteri",
			"glCreateFramebuffers", "glNamedFramebufferTexture", "glNamedFramebufferDrawBuffer", "glNamedFramebufferReadBuffer",
			"glCheckNamedFramebufferStatus", "glCreateVertexArrays", "GL_ARB_texture_storage", "glTextureStorage2D",
			"GL_ARB_copy_image", "glCopyImageSubData", "GL_ARB_clear_texture", "glClearTexImage", "GL_ARB_sampler_objects",
			"glBindSampler", "GL_ARB_separate_shader_objects", "glProgramUniform2i", "glProgramUniform1f");
	private static final List<String> READBACK_EXTRA = List.of(
			"glCreateBuffers", "glNamedBufferData", "glGetNamedBufferParameteriv", "glNamedBufferSubData",
			"glGetNamedBufferSubData", "GL_ARB_compute_shader", "glDispatchCompute", "GL_ARB_shader_storage_buffer_object",
			"GL_ARB_shader_image_load_store", "glMemoryBarrier", "glProgramUniform1i");
	private static final List<String> ATLAS = List.of(
			"GL_ARB_direct_state_access", "glCreateTextures", "glTextureParameteri", "glCreateFramebuffers",
			"glNamedFramebufferTexture", "glNamedFramebufferDrawBuffer", "glCheckNamedFramebufferStatus",
			"glClearNamedFramebufferfv", "glCreateVertexArrays", "glCreateBuffers", "glEnableVertexArrayAttrib",
			"GL_ARB_texture_storage", "glTextureStorage2D", "GL_ARB_buffer_storage", "glNamedBufferStorage",
			"GL_ARB_vertex_attrib_binding", "glVertexArrayVertexBuffer", "glVertexArrayAttribFormat",
			"glVertexArrayAttribBinding", "glVertexArrayBindingDivisor", "GL_ARB_separate_shader_objects",
			"glProgramUniform4f");

	private static int checks;

	private CosmosGlSupportSmokeTest() {}

	/** Stands in for LWJGL's capabilities: public fields of the same names and types. */
	public static final class Stand {
		public final boolean GL_ARB_copy_image = true;
		public final boolean GL_ARB_texture_storage = false;
		public final long glCopyImageSubData = 0x1234L;
		public final long glClearTexImage = 0L;
		public final long glBindSampler = 0x8000000000000010L;
	}

	public static void main(String[] args) throws IOException {
		contexts();
		oneMissingNameSwitchesTheFeatureOff();
		listsAreTheContract();
		namesAreCapabilityFields();
		readerReadsFlagsAndPointers();
		listsAreWhatTheCodeCalls();
		eachEntryAsksItsOwnFeature();
		refusalsStick();
		openGl45IsAskedNowhereElse();
		System.out.println("Cosmos GL support smoke test passed (" + checks + " checks).");
	}

	private static List<String> expected(Feature feature) {
		return switch (feature) {
			case DEPTH_MASK -> MASK;
			case DEPTH_READBACK -> concat(MASK, READBACK_EXTRA);
			case SHELL_ATLAS -> ATLAS;
		};
	}

	private static List<String> concat(List<String> first, List<String> second) {
		List<String> all = new ArrayList<>(first);
		all.addAll(second);
		return all;
	}

	private static Set<String> everything() {
		Set<String> all = new LinkedHashSet<>(MASK);
		all.addAll(READBACK_EXTRA);
		all.addAll(ATLAS);
		return all;
	}

	private static void contexts() {
		Snapshot core45 = new Snapshot(true, Set.of());
		Snapshot arb32 = new Snapshot(false, everything());
		Snapshot bare32 = new Snapshot(false, Set.of());
		Snapshot copyOnly32 = new Snapshot(false, new HashSet<>(MASK));
		Snapshot atlasOnly32 = new Snapshot(false, new HashSet<>(ATLAS));
		for (Feature feature : Feature.values()) {
			check(CosmosGlSupport.supports(feature, core45), "OpenGL 4.5 must run " + feature + " whatever it lists");
			check(CosmosGlSupport.supports(feature, arb32),
					"a 3.2 context that offers every extension and entry point must run " + feature);
			check(!CosmosGlSupport.supports(feature, bare32), "a 3.2 context that offers none of them must not run " + feature);
			check(CosmosGlSupport.missing(feature, core45).isEmpty(), "OpenGL 4.5 lacks nothing of " + feature);
			check(CosmosGlSupport.missing(feature, arb32).isEmpty(), "a full 3.2 context lacks nothing of " + feature);
			check(CosmosGlSupport.missing(feature, bare32).equals(feature.required()),
					"a bare 3.2 context lacks every name of " + feature + ", in the order listed");
		}
		check(CosmosGlSupport.supports(Feature.DEPTH_MASK, copyOnly32) && !CosmosGlSupport.supports(Feature.DEPTH_READBACK, copyOnly32),
				"a context without compute shaders must still run the depth copy and rewrite: only the readback needs them");
		check(!CosmosGlSupport.supports(Feature.SHELL_ATLAS, copyOnly32),
				"the atlas needs buffer storage and vertex attribute binding, which the depth copy does not");
		check(CosmosGlSupport.supports(Feature.SHELL_ATLAS, atlasOnly32) && !CosmosGlSupport.supports(Feature.DEPTH_MASK, atlasOnly32),
				"the depth copy needs image copying and clearing, which the atlas does not");
		check(CosmosGlSupport.describe(core45).equals(
				"DEPTH_MASK: OpenGL 4.5; DEPTH_READBACK: OpenGL 4.5; SHELL_ATLAS: OpenGL 4.5"),
				"the log line must say OpenGL 4.5 for each feature: " + CosmosGlSupport.describe(core45));
		check(CosmosGlSupport.describe(arb32).equals(
				"DEPTH_MASK: ARB extensions; DEPTH_READBACK: ARB extensions; SHELL_ATLAS: ARB extensions"),
				"the log line must say ARB extensions for each feature: " + CosmosGlSupport.describe(arb32));
		String partial = CosmosGlSupport.describe(copyOnly32);
		check(partial.startsWith("DEPTH_MASK: ARB extensions; DEPTH_READBACK: missing [glCreateBuffers, ")
				&& partial.contains("SHELL_ATLAS: missing ["), "the log line must name what is missing: " + partial);
	}

	private static void oneMissingNameSwitchesTheFeatureOff() {
		for (Feature feature : Feature.values()) {
			for (String name : expected(feature)) {
				Set<String> offered = everything();
				offered.remove(name);
				Snapshot without = new Snapshot(false, offered);
				check(!CosmosGlSupport.supports(feature, without), feature + " must not run on a context without " + name);
				check(CosmosGlSupport.missing(feature, without).equals(List.of(name)),
						"the missing name of " + feature + " must be " + name + " alone");
				check(CosmosGlSupport.supports(feature, new Snapshot(true, offered)),
						"OpenGL 4.5 must run " + feature + " without " + name);
			}
		}
	}

	private static void listsAreTheContract() {
		for (Feature feature : Feature.values()) {
			List<String> listed = feature.required();
			check(listed.size() == new HashSet<>(listed).size(), feature + " lists a name twice");
			check(listed.size() == expected(feature).size() && new HashSet<>(listed).equals(new HashSet<>(expected(feature))),
					feature + " must list exactly " + expected(feature) + ", not " + listed);
		}
		check(Feature.DEPTH_READBACK.required().containsAll(Feature.DEPTH_MASK.required()),
				"the readback must need what the copy needs");
	}

	private static void namesAreCapabilityFields() {
		for (String name : everything()) {
			Field field;
			try {
				field = GLCapabilities.class.getField(name);
			} catch (NoSuchFieldException missing) {
				throw new AssertionError(name + " is not a field of LWJGL's GLCapabilities", missing);
			}
			check(Modifier.isPublic(field.getModifiers()) && Modifier.isFinal(field.getModifiers()),
					name + " must be a public final field");
			check(field.getType() == (name.startsWith("GL_") ? boolean.class : long.class),
					name + " must be a flag when it names an extension and a pointer when it names an entry point");
		}
	}

	private static void readerReadsFlagsAndPointers() {
		Snapshot read = CosmosGlSupport.read(new Stand(), false);
		check(!read.openGl45(), "the reader must not make a context OpenGL 4.5 by itself");
		check(read.offered().equals(Set.of("GL_ARB_copy_image", "glCopyImageSubData", "glBindSampler")),
				"the reader must offer the flags that are set and the pointers that are not zero, and nothing else: "
						+ read.offered());
		check(CosmosGlSupport.read(new Stand(), true).openGl45(), "the reader must keep what it is told about OpenGL 4.5");
	}

	private static void listsAreWhatTheCodeCalls() throws IOException {
		Map<String, Integer> declared = declaredVersions();
		String mask = code("CosmosDepthMask.java");
		String readbackMethods = methodText(mask, "public int[] measure(") + methodText(mask, "private void ensureReadbackResources(");
		String copyMethods = mask.replace(methodText(mask, "public int[] measure("), "")
				.replace(methodText(mask, "private void ensureReadbackResources("), "");
		Set<String> copyCalls = beyondThreeTwo(copyMethods, declared);
		Set<String> readbackCalls = beyondThreeTwo(readbackMethods, declared);
		Set<String> atlasCalls = beyondThreeTwo(code("CosmosShellAtlas.java"), declared);
		check(copyCalls.size() >= 15 && readbackCalls.size() >= 6 && atlasCalls.size() >= 15,
				"the scan must still see the calls: " + copyCalls.size() + ", " + readbackCalls.size() + ", " + atlasCalls.size());
		Set<String> maskPointers = pointers(Feature.DEPTH_MASK);
		Set<String> readbackPointers = pointers(Feature.DEPTH_READBACK);
		Set<String> atlasPointers = pointers(Feature.SHELL_ATLAS);
		for (String call : copyCalls) {
			check(listed(maskPointers, call), "DEPTH_MASK must list " + call + ", which the copy and rewrite call");
		}
		for (String call : readbackCalls) {
			check(listed(readbackPointers, call), "DEPTH_READBACK must list " + call + ", which the readback calls");
		}
		for (String call : atlasCalls) {
			check(listed(atlasPointers, call), "SHELL_ATLAS must list " + call + ", which the atlas calls");
		}
		for (String pointer : maskPointers) {
			check(called(copyCalls, pointer), "DEPTH_MASK lists " + pointer + ", which the copy and rewrite do not call");
		}
		Set<String> readbackOnly = new TreeSet<>(readbackPointers);
		readbackOnly.removeAll(maskPointers);
		for (String pointer : readbackOnly) {
			check(called(readbackCalls, pointer), "DEPTH_READBACK lists " + pointer + ", which the readback does not call");
		}
		for (String pointer : atlasPointers) {
			check(called(atlasCalls, pointer), "SHELL_ATLAS lists " + pointer + ", which the atlas does not call");
		}
	}

	/** What the callers pass is not in the lists: a wrong feature would be a silent bug, so each entry's choice is pinned. */
	private static void eachEntryAsksItsOwnFeature() throws IOException {
		for (String file : List.of("CosmosDepthMask.java", "CosmosShellAtlas.java")) {
			String text = code(file);
			check(SUPPORT_ASKED.matcher(text).find(), file + " must ask CosmosGlSupport whether it can run");
			check(count(INFO_LOG, text) > 0 && count(INFO_LOG, text) == count(REFUSAL_HOOK, text),
					file + " must hand every shader compile and link failure it reads a log for to CosmosGlSupport.failed");
		}
		String mask = code("CosmosDepthMask.java");
		String drawing = methodText(mask, "private void ensureDrawResources(");
		String readback = methodText(mask, "private void ensureReadbackResources(");
		contains(methodText(mask, "public static boolean supported("), "CosmosGlSupport.supported(Feature.DEPTH_MASK)",
				"CosmosDepthMask.supported must ask for the copy and rewrite");
		contains(methodText(mask, "public int[] measure("), "CosmosGlSupport.supported(Feature.DEPTH_READBACK)",
				"the readback must ask for itself before it runs");
		contains(drawing, "compile(Feature.DEPTH_MASK, GL_VERTEX_SHADER", "the rewrite's vertex shader is the copy and rewrite's");
		contains(drawing, "compile(Feature.DEPTH_MASK, GL_FRAGMENT_SHADER", "the rewrite's fragment shader is the copy and rewrite's");
		contains(drawing, "CosmosGlSupport.failed(Feature.DEPTH_MASK,", "a failed link of the rewrite switches it off");
		check(!drawing.contains("DEPTH_READBACK"), "the rewrite must not depend on the readback");
		contains(readback, "compile(Feature.DEPTH_READBACK, GL_COMPUTE_SHADER", "the readback's compute shader is the readback's");
		contains(readback, "CosmosGlSupport.failed(Feature.DEPTH_READBACK,", "a failed link of the readback switches it off");
		check(!readback.contains("DEPTH_MASK"), "a failed readback must not switch the copy and rewrite off");
		contains(methodText(mask, "private static int compile("), "CosmosGlSupport.failed(feature,",
				"a failed compile switches off the feature the shader was for");
		String atlas = code("CosmosShellAtlas.java");
		contains(methodText(atlas, "private void create("), "CosmosGlSupport.supported(Feature.SHELL_ATLAS)",
				"the atlas must ask for itself before it is created");
		contains(methodText(atlas, "private static int createProgram("), "CosmosGlSupport.failed(Feature.SHELL_ATLAS,",
				"a failed link of the atlas program switches the atlas off");
		contains(methodText(atlas, "private static int compile("), "CosmosGlSupport.failed(Feature.SHELL_ATLAS,",
				"a failed compile of an atlas shader switches the atlas off");
	}

	private static void refusalsStick() {
		Failures failures = new Failures();
		Snapshot arb32 = new Snapshot(false, everything());
		for (Feature feature : Feature.values()) {
			check(CosmosGlSupport.usable(feature, arb32, failures), feature + " must run on a full 3.2 context before a refusal");
			check(!failures.refused(feature), feature + " must not start refused");
		}
		check(failures.refuse(Feature.DEPTH_MASK), "the first refusal of a feature must be news");
		check(!failures.refuse(Feature.DEPTH_MASK), "a second refusal of the same feature must not be news again");
		check(!failures.refuse(Feature.DEPTH_MASK), "a third refusal of the same feature must not be news either");
		check(failures.refused(Feature.DEPTH_MASK), "a refused feature must read as refused");
		check(!CosmosGlSupport.usable(Feature.DEPTH_MASK, arb32, failures),
				"a feature the driver refused must stay off, even on a context that offers everything");
		check(!CosmosGlSupport.usable(Feature.DEPTH_MASK, new Snapshot(true, Set.of()), failures),
				"a feature the driver refused must stay off on OpenGL 4.5 too");
		check(CosmosGlSupport.usable(Feature.DEPTH_READBACK, arb32, failures)
				&& CosmosGlSupport.usable(Feature.SHELL_ATLAS, arb32, failures),
				"one feature's refusal must not switch another off");
		check(failures.refuse(Feature.SHELL_ATLAS) && !failures.refuse(Feature.SHELL_ATLAS),
				"each feature must be news once of its own");
	}

	private static void openGl45IsAskedNowhereElse() throws IOException {
		List<String> asking = new ArrayList<>();
		int scanned = 0;
		try (Stream<Path> files = Files.walk(CORE_SOURCES)) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
				scanned++;
				if (file.equals(SHARED_JUDGEMENT)) continue;
				if (OPENGL_4X.matcher(Files.readString(file, StandardCharsets.UTF_8)).find()) {
					asking.add(CORE_SOURCES.relativize(file).toString().replace('\\', '/'));
				}
			}
		}
		check(scanned > 1000, "the scan must see the core's sources, saw " + scanned);
		check(asking.isEmpty(), "OpenGL 4.x is judged in CosmosGlSupport alone, but these ask for it themselves: " + asking);
		check(OPENGL_4X.matcher(Files.readString(SHARED_JUDGEMENT, StandardCharsets.UTF_8)).find(),
				"CosmosGlSupport must still read the context's OpenGL 4.5 flag");
	}

	private static Map<String, Integer> declaredVersions() {
		Map<String, Integer> versions = new HashMap<>();
		for (Method method : GL45C.class.getMethods()) {
			if (!Modifier.isStatic(method.getModifiers())) continue;
			Matcher declaredIn = DECLARED_IN.matcher(method.getDeclaringClass().getSimpleName());
			if (declaredIn.matches()) {
				versions.merge(method.getName(), Integer.parseInt(declaredIn.group(1) + declaredIn.group(2)), Math::min);
			}
		}
		check(versions.getOrDefault("glCopyImageSubData", 0) == 43 && versions.getOrDefault("glDrawArrays", 0) == 11,
				"the scan must read the OpenGL version a call arrived in from LWJGL");
		return versions;
	}

	/** The calls of {@code code} that OpenGL 3.2 core does not have. */
	private static Set<String> beyondThreeTwo(String code, Map<String, Integer> declared) {
		Set<String> calls = new TreeSet<>();
		Matcher call = GL_CALL.matcher(code);
		while (call.find()) {
			if (declared.getOrDefault(call.group(1), 0) >= 33) calls.add(call.group(1));
		}
		return calls;
	}

	private static Set<String> pointers(Feature feature) {
		Set<String> pointers = new TreeSet<>();
		for (String name : feature.required()) {
			if (name.startsWith("gl")) pointers.add(name);
		}
		return pointers;
	}

	/** A call's pointer is its own name, or that name with the v of the vector form the integer getters use. */
	private static boolean listed(Set<String> pointers, String call) {
		return pointers.contains(call) || pointers.contains(call + "v");
	}

	private static boolean called(Set<String> calls, String pointer) {
		return calls.contains(pointer) || pointer.endsWith("v") && calls.contains(pointer.substring(0, pointer.length() - 1));
	}

	private static String code(String file) throws IOException {
		return COMMENT.matcher(Files.readString(COSMOS.resolve(file), StandardCharsets.UTF_8)).replaceAll("");
	}

	private static String methodText(String code, String signature) {
		int start = code.indexOf(signature);
		check(start >= 0 && code.indexOf(signature, start + 1) < 0, signature + " must be in the source exactly once");
		int depth = 0;
		for (int i = code.indexOf('{', start); i < code.length(); i++) {
			char c = code.charAt(i);
			if (c == '{') depth++;
			else if (c == '}' && --depth == 0) return code.substring(start, i + 1);
		}
		throw new AssertionError("unbalanced braces after " + signature);
	}

	private static void contains(String text, String expected, String why) {
		check(text.contains(expected), why + ": " + expected);
	}

	private static int count(Pattern pattern, String text) {
		int count = 0;
		Matcher match = pattern.matcher(text);
		while (match.find()) count++;
		return count;
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
