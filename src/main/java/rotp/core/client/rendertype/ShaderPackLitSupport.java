package rotp.core.client.rendertype;

import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;

/**
 * Whether the Iris shader pack in use lights a translucent Stand body itself (StandShaderLitSurface). Only a pack that blends
 * the body's vertex alpha into its entity colour can: any other pack draws the lit body opaque or wrongly blended, so the
 * Stand keeps the core's composited path there. A pack says so through two options, an agreement with ITRP (t85 on):
 * TRANSLUCENT_ENTITY_SKY on, and TRANSLUCENT_ENTITY_VERTEX_ALPHA at 1 (only the lit Stand material, whose blend factors
 * 770 771 773 1 mark it) or 2 (any blended material). The lit path always draws with that material, so both levels serve.
 * The options are read through Iris internals; when a member read here, or a method IrisLitStandOrderMixin hooks, is gone,
 * the lit path backs off for the session with one WARN.
 */
final class ShaderPackLitSupport {
	static final String SKY = "TRANSLUCENT_ENTITY_SKY";
	static final String VERTEX_ALPHA = "TRANSLUCENT_ENTITY_VERTEX_ALPHA";
	static final String SUPPORT_BRANCH = "stand-shader-lit-support";
	static final String ORDER_BRANCH = "stand-shader-lit-order";

	/** A pack's options as Iris holds them: the user's value (null: left at the default) and the pack's default (null: no such option). */
	interface PackOptions {
		@Nullable
		Boolean setBoolean(String name);

		@Nullable
		Boolean defaultBoolean(String name);

		@Nullable
		String setString(String name);

		@Nullable
		String defaultString(String name);
	}

	/** Both options must exist; each counts at the user's value, or at the pack's default when the user left it alone. */
	static boolean supports(PackOptions options) {
		Boolean skyDefault = options.defaultBoolean(SKY);
		String alphaDefault = options.defaultString(VERTEX_ALPHA);
		if (skyDefault == null || alphaDefault == null) {
			return false;
		}
		Boolean skySet = options.setBoolean(SKY);
		String alphaSet = options.setString(VERTEX_ALPHA);
		boolean sky = skySet != null ? skySet : skyDefault;
		String alpha = alphaSet != null ? alphaSet : alphaDefault;
		return sky && alphaLevel(alpha) >= 1;
	}

	static int alphaLevel(String value) {
		try {
			return Integer.parseInt(value.trim());
		}
		catch (NumberFormatException error) {
			return 0;
		}
	}

	/** One Iris member read here or hooked by IrisLitStandOrderMixin; META-INF/hooks/jojo_ripples.json lists the same. */
	record Hook(String branch, String owner, String name, String desc, boolean field) {
		static Hook method(String branch, String owner, String name, String desc) {
			return new Hook(branch, owner, name, desc, false);
		}

		String warning(String missing) {
			return "[" + JojoMod.MOD_ID + "] hook unavailable: " + branch + " -> " + owner + "#" + name + desc + " (" + missing + ")";
		}
	}

	private static final String PIPELINE = "net/irisshaders/iris/pipeline/IrisRenderingPipeline";
	private static final String OPTION = "net/irisshaders/iris/shaderpack/option/";
	private static final String OPTIONAL_BOOLEAN = "net/irisshaders/iris/helpers/OptionalBoolean";
	static final int LEVEL_BEGINS = 0;
	static final int HAND_BEGINS = 1;
	static final int CURRENT_PACK = 2;
	static final int PACK_OPTIONS = 3;
	static final int OPTION_SET = 4;
	static final int OPTION_VALUES = 5;
	static final int BOOLEAN_VALUE = 6;
	static final int STRING_VALUE = 7;
	static final int BOOLEAN_OPTIONS = 8;
	static final int STRING_OPTIONS = 9;
	static final int BOOLEAN_OPTION = 10;
	static final int BOOLEAN_DEFAULT = 11;
	static final int STRING_OPTION = 12;
	static final int STRING_DEFAULT = 13;
	static final int SET_TRUE = 14;
	static final int SET_FALSE = 15;
	static final List<Hook> HOOKS = List.of(
			Hook.method(ORDER_BRANCH, PIPELINE, "beginLevelRendering", "()V"),
			Hook.method(ORDER_BRANCH, PIPELINE, "beginHand", "()V"),
			Hook.method(SUPPORT_BRANCH, "net/irisshaders/iris/Iris", "getCurrentPack", "()Ljava/util/Optional;"),
			Hook.method(SUPPORT_BRANCH, "net/irisshaders/iris/shaderpack/ShaderPack", "getShaderPackOptions",
					"()L" + OPTION + "ShaderPackOptions;"),
			Hook.method(SUPPORT_BRANCH, OPTION + "ShaderPackOptions", "getOptionSet", "()L" + OPTION + "OptionSet;"),
			Hook.method(SUPPORT_BRANCH, OPTION + "ShaderPackOptions", "getOptionValues", "()L" + OPTION + "values/OptionValues;"),
			Hook.method(SUPPORT_BRANCH, OPTION + "values/OptionValues", "getBooleanValue",
					"(Ljava/lang/String;)L" + OPTIONAL_BOOLEAN + ";"),
			Hook.method(SUPPORT_BRANCH, OPTION + "values/OptionValues", "getStringValue", "(Ljava/lang/String;)Ljava/util/Optional;"),
			Hook.method(SUPPORT_BRANCH, OPTION + "OptionSet", "getBooleanOptions", "()Lcom/google/common/collect/ImmutableMap;"),
			Hook.method(SUPPORT_BRANCH, OPTION + "OptionSet", "getStringOptions", "()Lcom/google/common/collect/ImmutableMap;"),
			Hook.method(SUPPORT_BRANCH, OPTION + "MergedBooleanOption", "getOption", "()L" + OPTION + "BooleanOption;"),
			Hook.method(SUPPORT_BRANCH, OPTION + "BooleanOption", "getDefaultValue", "()Z"),
			Hook.method(SUPPORT_BRANCH, OPTION + "MergedStringOption", "getOption", "()L" + OPTION + "StringOption;"),
			Hook.method(SUPPORT_BRANCH, OPTION + "StringOption", "getDefaultValue", "()Ljava/lang/String;"),
			new Hook(SUPPORT_BRANCH, OPTIONAL_BOOLEAN, "TRUE", "L" + OPTIONAL_BOOLEAN + ";", true),
			new Hook(SUPPORT_BRANCH, OPTIONAL_BOOLEAN, "FALSE", "L" + OPTIONAL_BOOLEAN + ";", true));

	/** A hook point that is not there, or no longer behaves as read. */
	static final class HookMissing extends Exception {
		HookMissing(Hook hook, String missing) {
			super(hook.warning(missing), null, false, false);
		}
	}

	/** The members of a hook table, in its order: the Method for a method, the constant's value for a static field. */
	static Object[] lookUp(List<Hook> hooks, ClassLoader loader) throws HookMissing {
		Object[] found = new Object[hooks.size()];
		for (int i = 0; i < hooks.size(); i++) {
			Hook hook = hooks.get(i);
			Class<?> owner;
			try {
				owner = Class.forName(hook.owner().replace('/', '.'), false, loader);
			}
			catch (ClassNotFoundException | LinkageError error) {
				throw new HookMissing(hook, "class " + hook.owner());
			}
			found[i] = hook.field() ? constant(hook, owner) : method(hook, owner);
		}
		return found;
	}

	private static Method method(Hook hook, Class<?> owner) throws HookMissing {
		try {
			for (Method method : owner.getMethods()) {
				if (method.getName().equals(hook.name())
						&& MethodType.methodType(method.getReturnType(), method.getParameterTypes())
								.toMethodDescriptorString().equals(hook.desc())) {
					return method;
				}
			}
		}
		catch (LinkageError error) {
			throw new HookMissing(hook, "method, " + error.getClass().getSimpleName());
		}
		throw new HookMissing(hook, "method");
	}

	private static Object constant(Hook hook, Class<?> owner) throws HookMissing {
		Object value;
		try {
			Field field = owner.getField(hook.name());
			if (!Modifier.isStatic(field.getModifiers()) || !field.getType().descriptorString().equals(hook.desc())) {
				throw new HookMissing(hook, "field");
			}
			value = field.get(null);
		}
		catch (NoSuchFieldException | IllegalAccessException | LinkageError error) {
			throw new HookMissing(hook, "field");
		}
		if (value == null) {
			throw new HookMissing(hook, "field value");
		}
		return value;
	}

	private static Object[] members;
	private static boolean unavailable;
	@Nullable
	private static Object lastPack;
	private static boolean lastSupport;

	/** Render thread: whether the pack in use lights translucent Stands, read once per loaded pack (an Iris reload makes a new one). */
	static boolean currentPackSupports() {
		if (unavailable) {
			return false;
		}
		try {
			if (members == null) {
				members = lookUp(HOOKS, ShaderPackLitSupport.class.getClassLoader());
			}
			Optional<?> current = call(Optional.class, CURRENT_PACK, null);
			Object pack = current.orElse(null);
			if (pack == null) {
				return false;
			}
			if (pack != lastPack) {
				lastSupport = supports(irisOptions(pack));
				lastPack = pack;
			}
			return lastSupport;
		}
		catch (HookMissing missing) {
			unavailable = true;
			lastPack = null;
			JojoMod.getLogger().warn(missing.getMessage());
			return false;
		}
	}

	private static PackOptions irisOptions(Object pack) throws HookMissing {
		Object packOptions = call(Object.class, PACK_OPTIONS, pack);
		Object optionSet = call(Object.class, OPTION_SET, packOptions);
		Object values = call(Object.class, OPTION_VALUES, packOptions);
		Object skyValue = call(Object.class, BOOLEAN_VALUE, values, SKY);
		Boolean skySet = skyValue == members[SET_TRUE] ? Boolean.TRUE : skyValue == members[SET_FALSE] ? Boolean.FALSE : null;
		Optional<?> alphaValue = call(Optional.class, STRING_VALUE, values, VERTEX_ALPHA);
		String alphaSet = alphaValue.map(String::valueOf).orElse(null);
		Map<?, ?> booleans = call(Map.class, BOOLEAN_OPTIONS, optionSet);
		Object skyOption = booleans.get(SKY);
		Boolean skyDefault = skyOption == null ? null
				: call(Boolean.class, BOOLEAN_DEFAULT, call(Object.class, BOOLEAN_OPTION, skyOption));
		Map<?, ?> strings = call(Map.class, STRING_OPTIONS, optionSet);
		Object alphaOption = strings.get(VERTEX_ALPHA);
		String alphaDefault = alphaOption == null ? null
				: call(String.class, STRING_DEFAULT, call(Object.class, STRING_OPTION, alphaOption));
		return new PackOptions() {
			@Override
			public Boolean setBoolean(String name) {
				return SKY.equals(name) ? skySet : null;
			}

			@Override
			public Boolean defaultBoolean(String name) {
				return SKY.equals(name) ? skyDefault : null;
			}

			@Override
			public String setString(String name) {
				return VERTEX_ALPHA.equals(name) ? alphaSet : null;
			}

			@Override
			public String defaultString(String name) {
				return VERTEX_ALPHA.equals(name) ? alphaDefault : null;
			}
		};
	}

	private static <T> T call(Class<T> type, int hook, @Nullable Object target, Object... args) throws HookMissing {
		Object value;
		try {
			value = ((Method) members[hook]).invoke(target, args);
		}
		catch (IllegalAccessException | InvocationTargetException | IllegalArgumentException error) {
			throw new HookMissing(HOOKS.get(hook), "call, " + error.getClass().getSimpleName());
		}
		if (!type.isInstance(value)) {
			throw new HookMissing(HOOKS.get(hook), "return value");
		}
		return type.cast(value);
	}

	private ShaderPackLitSupport() {}
}
