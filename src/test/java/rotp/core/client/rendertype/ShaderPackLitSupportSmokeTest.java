package rotp.core.client.rendertype;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The pack-lit translucent Stand is automatic (the owner, 12-03: no setting that holds only in his setup). A pack lights the
 * Stand only when it says it blends translucent entities: TRANSLUCENT_ENTITY_SKY on and TRANSLUCENT_ENTITY_VERTEX_ALPHA at 1
 * or more, each at the user's value or else the pack's default (Iris keeps only the values the user changed). Iris
 * internals are read for that; a missing member backs the lit path off with the owner's hook-guard WARN.
 */
public final class ShaderPackLitSupportSmokeTest {
	private ShaderPackLitSupportSmokeTest() {}

	public static void main(String[] args) {
		runChecks();
		System.out.println("Shader pack lit-support checks passed");
	}

	public static void runChecks() {
		verifyDetection();
		verifyHookLookUp();
		verifyWiring();
	}

	private static final class Options implements ShaderPackLitSupport.PackOptions {
		private final Map<String, Object> set = new HashMap<>();
		private final Map<String, Object> defaults = new HashMap<>();

		Options pack(String name, Object defaultValue) {
			defaults.put(name, defaultValue);
			return this;
		}

		Options user(String name, Object value) {
			set.put(name, value);
			return this;
		}

		@Override
		public Boolean setBoolean(String name) {
			return set.get(name) instanceof Boolean value ? value : null;
		}

		@Override
		public Boolean defaultBoolean(String name) {
			return defaults.get(name) instanceof Boolean value ? value : null;
		}

		@Override
		public String setString(String name) {
			return set.get(name) instanceof String value ? value : null;
		}

		@Override
		public String defaultString(String name) {
			return defaults.get(name) instanceof String value ? value : null;
		}
	}

	private static Options t85() {
		return new Options().pack(ShaderPackLitSupport.SKY, true).pack(ShaderPackLitSupport.VERTEX_ALPHA, "2");
	}

	private static boolean supports(Options options) {
		return ShaderPackLitSupport.supports(options);
	}

	private static void verifyDetection() {
		String sky = ShaderPackLitSupport.SKY;
		String alpha = ShaderPackLitSupport.VERTEX_ALPHA;
		check(sky.equals("TRANSLUCENT_ENTITY_SKY") && alpha.equals("TRANSLUCENT_ENTITY_VERTEX_ALPHA"),
				"the option names are the agreement with ITRP and must not change");
		// Detected.
		check(supports(t85()), "a pack at its defaults (sky on, vertex alpha 2) must light the Stand; Iris stores no user value then");
		check(supports(new Options().pack(sky, true).pack(alpha, "1")),
				"vertex alpha 1 blends the marked Stand material, which the lit path uses: it must light the Stand");
		check(supports(new Options().pack(sky, false).pack(alpha, "0").user(sky, true).user(alpha, "2")),
				"the user's values must count over the pack's defaults");
		// Not detected.
		check(!supports(t85().user(sky, false)), "with the sky option off the pack applies no vertex alpha, even at level 2");
		check(!supports(t85().user(alpha, "0")), "vertex alpha 0 must keep the composited path");
		check(!supports(new Options().pack(sky, true).pack(alpha, "0")), "a default vertex alpha of 0 must keep the composited path");
		check(!supports(new Options().pack(sky, true)), "a pack with only the sky option must keep the composited path");
		check(!supports(new Options().pack(alpha, "2")), "a pack with only the vertex alpha option must keep the composited path");
		check(!supports(new Options()), "a pack without either option (author's iterationRP, Complementary, MakeUp) must keep the composited path");
		check(!supports(new Options().user(sky, true).user(alpha, "2")),
				"user values left from another pack, without the options in this one, must not count");
		check(!supports(new Options().pack(sky, true).pack(alpha, "high")), "an unreadable level must keep the composited path");
		check(ShaderPackLitSupport.alphaLevel(" 2 ") == 2 && ShaderPackLitSupport.alphaLevel("x") == 0,
				"the level is read as a whole number");
	}

	private static void verifyHookLookUp() {
		List<ShaderPackLitSupport.Hook> hooks = ShaderPackLitSupport.HOOKS;
		check(hooks.size() == 16, "the hook table changed size: update the indices and the hooks manifest");
		String[][] named = {
				{"LEVEL_BEGINS", "beginLevelRendering"}, {"HAND_BEGINS", "beginHand"}, {"CURRENT_PACK", "getCurrentPack"},
				{"PACK_OPTIONS", "getShaderPackOptions"}, {"OPTION_SET", "getOptionSet"}, {"OPTION_VALUES", "getOptionValues"},
				{"BOOLEAN_VALUE", "getBooleanValue"}, {"STRING_VALUE", "getStringValue"},
				{"BOOLEAN_OPTIONS", "getBooleanOptions"}, {"STRING_OPTIONS", "getStringOptions"},
				{"BOOLEAN_OPTION", "getOption"}, {"BOOLEAN_DEFAULT", "getDefaultValue"},
				{"STRING_OPTION", "getOption"}, {"STRING_DEFAULT", "getDefaultValue"}, {"SET_TRUE", "TRUE"}, {"SET_FALSE", "FALSE"}};
		for (String[] pair : named) {
			int index = constant(pair[0]);
			check(hooks.get(index).name().equals(pair[1]), "hook index " + pair[0] + " must name " + pair[1]);
		}
		check(hooks.get(constant("BOOLEAN_OPTION")).owner().endsWith("/MergedBooleanOption")
						&& hooks.get(constant("STRING_OPTION")).owner().endsWith("/MergedStringOption")
						&& hooks.get(constant("BOOLEAN_DEFAULT")).desc().equals("()Z")
						&& hooks.get(constant("STRING_DEFAULT")).desc().equals("()Ljava/lang/String;"),
				"the option default hooks must read the merged option's own default");

		// Hook missing: Iris is not there (a loader without it), so the first hook point names its class.
		ClassLoader withoutIris = new ClassLoader(ClassLoader.getPlatformClassLoader()) {};
		String warning = missing(hooks, withoutIris);
		check(warning.equals("[jojo_ripples] hook unavailable: stand-shader-lit-order -> "
						+ "net/irisshaders/iris/pipeline/IrisRenderingPipeline#beginLevelRendering()V "
						+ "(class net/irisshaders/iris/pipeline/IrisRenderingPipeline)"),
				"a missing hook point must be reported in the owner's fixed format, got: " + warning);

		// The look-up matches the name and the whole descriptor, and a static field's type.
		ClassLoader loader = ShaderPackLitSupportSmokeTest.class.getClassLoader();
		ShaderPackLitSupport.Hook present = ShaderPackLitSupport.Hook.method("test", "java/util/Optional", "empty",
				"()Ljava/util/Optional;");
		ShaderPackLitSupport.Hook constant = new ShaderPackLitSupport.Hook("test", "java/lang/Boolean", "TRUE",
				"Ljava/lang/Boolean;", true);
		try {
			Object[] found = ShaderPackLitSupport.lookUp(List.of(present, constant), loader);
			check(found[0] instanceof Method method && method.getName().equals("empty") && found[1] == Boolean.TRUE,
					"present members must be found: a method as its Method, a constant as its value");
		}
		catch (ShaderPackLitSupport.HookMissing error) {
			throw new AssertionError("present members must be found", error);
		}
		check(missing(List.of(present, ShaderPackLitSupport.Hook.method("test", "java/util/Optional", "empty",
						"()Ljava/lang/Object;")), loader).endsWith("java/util/Optional#empty()Ljava/lang/Object; (method)"),
				"a method whose descriptor changed must count as missing");
		check(missing(List.of(ShaderPackLitSupport.Hook.method("test", "java/util/Optional", "emptied",
						"()Ljava/util/Optional;")), loader).endsWith("(method)"),
				"a renamed method must count as missing");
		check(missing(List.of(new ShaderPackLitSupport.Hook("test", "java/lang/Boolean", "TRUE", "Ljava/lang/Object;", true)),
						loader).endsWith("java/lang/Boolean#TRUELjava/lang/Object; (field)"),
				"a constant whose type changed must count as missing");
	}

	private static void verifyWiring() {
		Path root = Path.of(System.getProperty("user.dir"));
		String support = read(root.resolve("src/main/java/rotp/core/client/rendertype/ShaderPackLitSupport.java"));
		String supports = between(support, "static boolean currentPackSupports() {", "private static PackOptions irisOptions(");
		ordered(supports, "if (unavailable) {", "return false;", "members = lookUp(HOOKS, ShaderPackLitSupport.class.getClassLoader());",
				"if (pack != lastPack) {", "lastSupport = supports(irisOptions(pack));", "return lastSupport;",
				"catch (HookMissing missing) {", "unavailable = true;", "JojoMod.getLogger().warn(missing.getMessage());",
				"return false;");
		String options = between(support, "private static PackOptions irisOptions(", "private static <T> T call(");
		ordered(options, "Object skyValue = call(Object.class, BOOLEAN_VALUE, values, SKY);",
				"skyValue == members[SET_TRUE] ? Boolean.TRUE : skyValue == members[SET_FALSE] ? Boolean.FALSE : null;",
				"call(Optional.class, STRING_VALUE, values, VERTEX_ALPHA);",
				"call(Map.class, BOOLEAN_OPTIONS, optionSet);", "call(Boolean.class, BOOLEAN_DEFAULT, call(Object.class, BOOLEAN_OPTION, skyOption));",
				"call(Map.class, STRING_OPTIONS, optionSet);", "call(String.class, STRING_DEFAULT, call(Object.class, STRING_OPTION, alphaOption));");

		// The order hooks are the methods IrisLitStandOrderMixin injects into.
		String mixin = read(root.resolve("src/main/java/rotp/core/mixin/client/render/IrisLitStandOrderMixin.java"));
		for (int i = 0; i < 2; i++) {
			ShaderPackLitSupport.Hook hook = ShaderPackLitSupport.HOOKS.get(i);
			check(hook.branch().equals(ShaderPackLitSupport.ORDER_BRANCH)
							&& mixin.contains("@Inject(method = \"" + hook.name() + hook.desc() + "\"")
							&& mixin.contains("targets = \"" + hook.owner().replace('/', '.') + "\""),
					"the order hook table must match IrisLitStandOrderMixin: " + hook.name());
		}

		// Every hook is in the shipped manifest that the owner's hook_check.py reads after an Iris update.
		String manifest = read(root.resolve("src/main/resources/META-INF/hooks/jojo_ripples.json"));
		check(manifest.contains("\"modId\": \"iris\""), "the hooks manifest must have an iris host");
		for (ShaderPackLitSupport.Hook hook : ShaderPackLitSupport.HOOKS) {
			check(manifest.contains("\"branch\": \"" + hook.branch() + "\"") && manifest.contains("\"owner\": \"" + hook.owner() + "\"")
							&& manifest.contains("\"name\": \"" + hook.name() + "\"") && manifest.contains("\"desc\": \"" + hook.desc() + "\""),
					"the hooks manifest must list " + hook.owner() + "#" + hook.name() + hook.desc());
		}
	}

	private static int constant(String name) {
		try {
			return ShaderPackLitSupport.class.getDeclaredField(name).getInt(null);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("missing hook index " + name, error);
		}
	}

	private static String missing(List<ShaderPackLitSupport.Hook> hooks, ClassLoader loader) {
		try {
			ShaderPackLitSupport.lookUp(hooks, loader);
		}
		catch (ShaderPackLitSupport.HookMissing missing) {
			return missing.getMessage();
		}
		throw new AssertionError("a missing hook point must stop the look-up: " + hooks.get(hooks.size() - 1));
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
			check(next > at, "missing or out of order lit-support step: " + token);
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
