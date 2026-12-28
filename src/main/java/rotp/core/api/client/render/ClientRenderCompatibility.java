package rotp.core.api.client.render;

import static rotp.core.modcompat.RenderHook.Kind.CONSTRUCTOR;
import static rotp.core.modcompat.RenderHook.Kind.INSTANCE_METHOD;
import static rotp.core.modcompat.RenderHook.Kind.STATIC_FIELD;
import static rotp.core.modcompat.RenderHook.Kind.STATIC_METHOD;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import rotp.core.core.JojoMod;
import rotp.core.modcompat.RenderHook;
import rotp.core.modcompat.RenderHook.Member;

/**
 * Read-only compatibility state for addon-owned client render effects.
 *
 * <p>This API deliberately does not expose either Iris or Super Resolution
 * framebuffers. Addons should keep ownership of their own effect and use the
 * current Minecraft main target through {@link AddonPostEffect}.</p>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class ClientRenderCompatibility {
	private static final String IRIS = "net/irisshaders/iris/";
	private static final String API = IRIS + "api/v0/IrisApi";
	private static final String MANAGER = IRIS + "pipeline/PipelineManager";
	private static final String PIPELINE = IRIS + "pipeline/WorldRenderingPipeline";
	private static final Member GET_INSTANCE = new Member(STATIC_METHOD, API, "getInstance", "()L" + API + ";");
	private static final Member PACK_IN_USE = new Member(INSTANCE_METHOD, API, "isShaderPackInUse", "()Z");
	private static final Member SHADOW_PASS = new Member(INSTANCE_METHOD, API, "isRenderingShadowPass", "()Z");
	private static final Member GET_MANAGER = new Member(STATIC_METHOD, IRIS + "Iris", "getPipelineManager", "()L" + MANAGER + ";");
	private static final Member GET_PIPELINE = new Member(INSTANCE_METHOD, MANAGER, "getPipelineNullable", "()L" + PIPELINE + ";");
	private static final Member SUN_ROTATION = new Member(INSTANCE_METHOD, PIPELINE, "getSunPathRotation", "()F");
	private static final RenderHook PACK_STATUS = new RenderHook("iris-shader-pack-status", PACK_IN_USE);
	private static final RenderHook SHADOW_STATUS = new RenderHook("iris-shadow-pass-status", SHADOW_PASS);
	private static final RenderHook SUN_PATH = new RenderHook("iris-sun-path", GET_MANAGER);
	private static final IrisLookup<IrisFlag> PACK_ACCESS = new IrisLookup<>(PACK_STATUS, () -> IrisFlag.resolve(PACK_IN_USE));
	private static final IrisLookup<IrisFlag> SHADOW_ACCESS = new IrisLookup<>(SHADOW_STATUS, () -> IrisFlag.resolve(SHADOW_PASS));
	private static final IrisLookup<SunPathMethods> SUN_ACCESS = new IrisLookup<>(SUN_PATH, SunPathMethods::resolve);
	private static final Member DEPTH_WRITE = new Member(INSTANCE_METHOD, PIPELINE, "shouldWriteRainAndSnowToDepthBuffer", "()Z");
	private static final Member WEATHER_PARTICLES = new Member(INSTANCE_METHOD, PIPELINE, "shouldRenderWeatherParticles", "()Z");
	private static final RenderHook WEATHER_DEPTH = new RenderHook("iris-weather-depth", DEPTH_WRITE);
	private static final RenderHook WEATHER_PARTICLE_STATUS = new RenderHook("iris-weather-particles", WEATHER_PARTICLES);
	private static final IrisLookup<PipelineFlag> DEPTH_ACCESS = new IrisLookup<>(WEATHER_DEPTH, () -> PipelineFlag.resolve(DEPTH_WRITE));
	private static final IrisLookup<PipelineFlag> PARTICLE_ACCESS = new IrisLookup<>(WEATHER_PARTICLE_STATUS,
			() -> PipelineFlag.resolve(WEATHER_PARTICLES));
	private static final Member RENDER_SUN = new Member(INSTANCE_METHOD, PIPELINE, "shouldRenderSun", "()Z");
	private static final RenderHook SUN_KEPT = new RenderHook("iris-sun-kept", RENDER_SUN);
	private static final IrisLookup<PipelineFlag> SUN_KEPT_ACCESS = new IrisLookup<>(SUN_KEPT, () -> PipelineFlag.resolve(RENDER_SUN));
	private static final RenderHook PACK_PROGRAMS = new RenderHook("iris-pack-programs", PackPrograms.GET_CURRENT_PACK);
	private static final IrisLookup<PackPrograms> PROGRAM_ACCESS = new IrisLookup<>(PACK_PROGRAMS, PackPrograms::resolve);
	private static final Map<Object, Object> PACK_KEYS = Collections.synchronizedMap(new WeakHashMap<>());
	private static volatile WeakReference<Object> lastPack = new WeakReference<>(null);
	private static volatile ShaderPackPrograms lastPrograms;
	private static volatile boolean irisLinkingComplete;

	@SubscribeEvent
	public static void onLoadComplete(FMLLoadCompleteEvent event) {
		// Deferred work runs after the parallel load-complete listeners, including Iris's.
		event.enqueueWork(() -> {
			irisLinkingComplete = true;
		});
	}

	public static Snapshot snapshot() {
		ModList mods = ModList.get();
		if (mods == null) {
			return new Snapshot(false, false, false);
		}
		boolean irisLoaded = mods.isLoaded("iris");
		return new Snapshot(
				irisLoaded,
				irisLoaded && readFlag(PACK_STATUS, PACK_IN_USE, PACK_ACCESS),
				mods.isLoaded("super_resolution"));
	}

	public static boolean isIrisShadowPass() {
		return RenderHook.isLoaded("iris") && readFlag(SHADOW_STATUS, SHADOW_PASS, SHADOW_ACCESS);
	}

	private static boolean readFlag(RenderHook hook, Member member, IrisLookup<IrisFlag> lookup) {
		IrisFlag methods = lookup.get();
		if (methods == null || hook.isUnavailable()) {
			return false;
		}
		boolean loadingComplete = irisLinkingComplete;
		try {
			Object instance = (Object) methods.getInstance().invokeExact();
			return instance != null && (boolean) methods.query().invokeExact(instance);
		}
		catch (Throwable failure) {
			failCall(hook, member, failure, loadingComplete);
			return false;
		}
	}

	private record IrisFlag(MethodHandle getInstance, MethodHandle query) {
		static IrisFlag resolve(Member member) throws ReflectiveOperationException {
			return new IrisFlag(GET_INSTANCE.resolve().asType(MethodType.methodType(Object.class)),
					member.resolve().asType(MethodType.methodType(boolean.class, Object.class)));
		}
	}

	/**
	 * The running shader pack's sun path rotation in degrees: the turn
	 * about the east-west axis it gives the sun's and the moon's path
	 * (Iris's {@code sunPathRotation}), so that an effect drawn along that
	 * path meets the pack's own sun. 0 without a pack, without Iris, or
	 * when it cannot be read.
	 */
	public static float shaderSunPathRotation() {
		if (!RenderHook.isLoaded("iris")) {
			return 0.0F;
		}
		SunPathMethods methods = SUN_ACCESS.get();
		if (methods == null || SUN_PATH.isUnavailable()) {
			return 0.0F;
		}
		boolean loadingComplete = irisLinkingComplete;
		try {
			Object manager = (Object) methods.getPipelineManager().invokeExact();
			Object pipeline = manager == null ? null
					: (Object) methods.getPipelineNullable().invokeExact(manager);
			if (pipeline == null) {
				return 0.0F;
			}
			float degrees = (float) methods.getSunPathRotation().invokeExact(pipeline);
			return Float.isFinite(degrees) ? degrees : 0.0F;
		}
		catch (Throwable failure) {
			failCall(SUN_PATH, GET_MANAGER, failure, loadingComplete);
			return 0.0F;
		}
	}

	private record SunPathMethods(
			MethodHandle getPipelineManager,
			MethodHandle getPipelineNullable,
			MethodHandle getSunPathRotation) {
		private static SunPathMethods resolve() throws ReflectiveOperationException {
			return new SunPathMethods(
					GET_MANAGER.resolve().asType(MethodType.methodType(Object.class)),
					GET_PIPELINE.resolve().asType(MethodType.methodType(Object.class, Object.class)),
					SUN_ROTATION.resolve().asType(MethodType.methodType(float.class, Object.class)));
		}
	}

	/**
	 * True only while the running pack asks for rain and snow in the depth buffer (Iris's {@code rainDepth}); Iris applies it to
	 * vanilla's own weather draw, so a mod drawing weather the vanilla way sets its depth mask from this. False without a pack,
	 * without Iris, or when it cannot be read.
	 */
	public static boolean shaderWeatherDepthWrite() {
		return readPipelineFlag(WEATHER_DEPTH, DEPTH_WRITE, DEPTH_ACCESS, false);
	}

	/**
	 * False only while the running pack turns weather particles off ({@code weatherParticles=false}). True without a pack,
	 * without Iris, or when it cannot be read.
	 */
	public static boolean shaderWeatherParticles() {
		return readPipelineFlag(WEATHER_PARTICLE_STATUS, WEATHER_PARTICLES, PARTICLE_ACCESS, true);
	}

	/**
	 * False only while the running pack turns vanilla's sun off ({@code sun=false}) because it draws its own. True without a pack,
	 * without Iris, or when it cannot be read. A pack that leaves it on may still throw it away in its program.
	 */
	public static boolean shaderKeepsSun() {
		return readPipelineFlag(SUN_KEPT, RENDER_SUN, SUN_KEPT_ACCESS, true);
	}

	private static boolean readPipelineFlag(RenderHook hook, Member member, IrisLookup<PipelineFlag> lookup, boolean fallback) {
		if (!RenderHook.isLoaded("iris")) {
			return fallback;
		}
		PipelineFlag methods = lookup.get();
		if (methods == null || hook.isUnavailable()) {
			return fallback;
		}
		boolean loadingComplete = irisLinkingComplete;
		try {
			Object manager = (Object) methods.getPipelineManager().invokeExact();
			Object pipeline = manager == null ? null : (Object) methods.getPipelineNullable().invokeExact(manager);
			return pipeline == null ? fallback : (boolean) methods.query().invokeExact(pipeline);
		}
		catch (Throwable failure) {
			failCall(hook, member, failure, loadingComplete);
			return fallback;
		}
	}

	private record PipelineFlag(MethodHandle getPipelineManager, MethodHandle getPipelineNullable, MethodHandle query) {
		private static PipelineFlag resolve(Member member) throws ReflectiveOperationException {
			return new PipelineFlag(
					GET_MANAGER.resolve().asType(MethodType.methodType(Object.class)),
					GET_PIPELINE.resolve().asType(MethodType.methodType(Object.class, Object.class)),
					member.resolve().asType(MethodType.methodType(boolean.class, Object.class)));
		}
	}

	/**
	 * The running pack's programs for {@code dimension} ({@code minecraft:overworld}) as Iris parsed them, for an addon that
	 * decides from what the pack does (never from its name). Empty without a pack in use, without Iris, or when the programs
	 * cannot be read. Render thread only; the result is kept while the pack and the dimension stay the same.
	 */
	public static Optional<ShaderPackPrograms> shaderPackPrograms(String dimension) {
		if (!RenderHook.isLoaded("iris") || !snapshot().irisShaderPackInUse()) {
			return noPrograms();
		}
		PackPrograms methods = PROGRAM_ACCESS.get();
		if (methods == null || PACK_PROGRAMS.isUnavailable()) {
			return Optional.empty();
		}
		boolean loadingComplete = irisLinkingComplete;
		try {
			Object pack = ((Optional<?>) methods.getCurrentPack().invoke()).orElse(null);
			if (pack == null) {
				return noPrograms();
			}
			ShaderPackPrograms cached = lastPrograms;
			if (cached != null && lastPack.get() == pack && cached.dimension().equals(dimension)) {
				return Optional.of(cached);
			}
			ShaderPackPrograms read = methods.read(pack, dimension, PACK_KEYS.computeIfAbsent(pack, ignored -> new Object()));
			lastPack = new WeakReference<>(pack);
			lastPrograms = read;
			return Optional.of(read);
		}
		catch (Throwable failure) {
			failCall(PACK_PROGRAMS, PackPrograms.GET_CURRENT_PACK, failure, loadingComplete);
			return Optional.empty();
		}
	}

	/** No pack: the last one's programs, its expanded shader sources, are not kept for the rest of the session. */
	private static Optional<ShaderPackPrograms> noPrograms() {
		lastPrograms = null;
		return Optional.empty();
	}

	private record PackPrograms(
			MethodHandle getCurrentPack, MethodHandle getProgramSet, MethodHandle namespacedId,
			MethodHandle programGet, MethodHandle getComposite, MethodHandle getCompute, MethodHandle fallback,
			Object weatherId, Object finalId, Object compositeArray,
			MethodHandle sourceName, MethodHandle fragmentSource, MethodHandle directives,
			MethodHandle computeName, MethodHandle computeSource,
			MethodHandle drawBuffers, MethodHandle unknownDrawBuffers, MethodHandle blendOverride, MethodHandle bufferBlends,
			MethodHandle blendIndex, MethodHandle blendMode,
			MethodHandle srcRgb, MethodHandle dstRgb, MethodHandle srcAlpha, MethodHandle dstAlpha,
			Object overrideOff) {
		private static final String PACK = IRIS + "shaderpack/";
		private static final String SHADER_PACK = PACK + "ShaderPack";
		private static final String PROGRAM_SET = PACK + "programs/ProgramSet";
		private static final String PROGRAM_SOURCE = PACK + "programs/ProgramSource";
		private static final String COMPUTE_SOURCE = PACK + "programs/ComputeSource";
		private static final String PROGRAM_ID = PACK + "loading/ProgramId";
		private static final String ARRAY_ID = PACK + "loading/ProgramArrayId";
		private static final String NAMESPACED_ID = PACK + "materialmap/NamespacedId";
		private static final String DIRECTIVES = PACK + "properties/ProgramDirectives";
		private static final String BLENDING = IRIS + "gl/blending/";
		private static final String BLEND_MODE = BLENDING + "BlendMode";
		private static final String BLEND_OVERRIDE = BLENDING + "BlendModeOverride";
		private static final String BUFFER_BLEND = BLENDING + "BufferBlendInformation";
		private static final String OPTIONAL = "Ljava/util/Optional;";
		private static final Member GET_CURRENT_PACK = new Member(STATIC_METHOD, IRIS + "Iris", "getCurrentPack", "()" + OPTIONAL);
		private static final FieldRead CUSTOM_UNIFORMS = new FieldRead("iris-pack-custom-uniforms", SHADER_PACK,
				"customUniforms", "L" + IRIS + "uniforms/custom/CustomUniforms$Builder;");
		private static final FieldRead CUSTOM_VARIABLES = new FieldRead("iris-pack-custom-variables",
				IRIS + "uniforms/custom/CustomUniforms$Builder", "variables", "Ljava/util/Map;");
		private static final FieldRead OVERRIDE_MODE = new FieldRead("iris-pack-blend-override", BLEND_OVERRIDE,
				"blendMode", "L" + BLEND_MODE + ";");

		private static PackPrograms resolve() throws ReflectiveOperationException {
			try {
				return new PackPrograms(
						GET_CURRENT_PACK.resolve(),
						method(SHADER_PACK, "getProgramSet", "(L" + NAMESPACED_ID + ";)L" + PROGRAM_SET + ";"),
						new Member(CONSTRUCTOR, NAMESPACED_ID, "<init>", "(Ljava/lang/String;Ljava/lang/String;)V").resolve(),
						method(PROGRAM_SET, "get", "(L" + PROGRAM_ID + ";)" + OPTIONAL),
						method(PROGRAM_SET, "getComposite", "(L" + ARRAY_ID + ";)[L" + PROGRAM_SOURCE + ";"),
						method(PROGRAM_SET, "getCompute", "(L" + ARRAY_ID + ";)[[L" + COMPUTE_SOURCE + ";"),
						method(PROGRAM_ID, "getFallback", "()" + OPTIONAL),
						constant(PROGRAM_ID, "Weather"),
						constant(PROGRAM_ID, "Final"),
						constant(ARRAY_ID, "Composite"),
						method(PROGRAM_SOURCE, "getName", "()Ljava/lang/String;"),
						method(PROGRAM_SOURCE, "getFragmentSource", "()" + OPTIONAL),
						method(PROGRAM_SOURCE, "getDirectives", "()L" + DIRECTIVES + ";"),
						method(COMPUTE_SOURCE, "getName", "()Ljava/lang/String;"),
						method(COMPUTE_SOURCE, "getSource", "()" + OPTIONAL),
						method(DIRECTIVES, "getDrawBuffers", "()[I"),
						method(DIRECTIVES, "hasUnknownDrawBuffers", "()Z"),
						method(DIRECTIVES, "getBlendModeOverride", "()" + OPTIONAL),
						method(DIRECTIVES, "getBufferBlendOverrides", "()Ljava/util/List;"),
						method(BUFFER_BLEND, "index", "()I"),
						method(BUFFER_BLEND, "blendMode", "()L" + BLEND_MODE + ";"),
						method(BLEND_MODE, "srcRgb", "()I"),
						method(BLEND_MODE, "dstRgb", "()I"),
						method(BLEND_MODE, "srcAlpha", "()I"),
						method(BLEND_MODE, "dstAlpha", "()I"),
						new Member(STATIC_FIELD, BLEND_OVERRIDE, "OFF", "L" + BLEND_OVERRIDE + ";").resolve().invoke());
			}
			catch (ReflectiveOperationException failure) {
				throw failure;
			}
			catch (Throwable failure) {
				throw new ReflectiveOperationException("reading an Iris constant failed", failure);
			}
		}

		private static MethodHandle method(String owner, String name, String desc) throws ReflectiveOperationException {
			return new Member(INSTANCE_METHOD, owner, name, desc).resolve();
		}

		private static Object constant(String owner, String name) throws Throwable {
			return new Member(STATIC_FIELD, owner, name, "L" + owner + ";").resolve().invoke();
		}

		private ShaderPackPrograms read(Object pack, String dimension, Object key) throws Throwable {
			int colon = dimension.indexOf(':');
			Object id = colon < 0 ? namespacedId.invoke("minecraft", dimension)
					: namespacedId.invoke(dimension.substring(0, colon), dimension.substring(colon + 1));
			Object set = getProgramSet.invoke(pack, id);
			if (set == null) {
				return new ShaderPackPrograms(key, dimension, Optional.empty(), List.of(), customVariables(pack));
			}
			Optional<ShaderPackPrograms.Program> weather = Optional.empty();
			Object program = weatherId;
			for (int step = 0; program != null && step < 8; step++, program = ((Optional<?>) fallback.invoke(program)).orElse(null)) {
				Optional<?> source = (Optional<?>) programGet.invoke(set, program);
				if (source.isPresent()) {
					weather = program(source.get());
					break;
				}
			}
			List<ShaderPackPrograms.Program> readers = new ArrayList<>();
			Object[] composites = (Object[]) getComposite.invoke(set, compositeArray);
			Object[][] computes = (Object[][]) getCompute.invoke(set, compositeArray);
			int passes = Math.max(composites == null ? 0 : composites.length, computes == null ? 0 : computes.length);
			for (int i = 0; i < passes; i++) {
				if (computes != null && i < computes.length && computes[i] != null) {
					for (Object compute : computes[i]) {
						if (compute != null) {
							Optional<?> source = (Optional<?>) computeSource.invoke(compute);
							if (source.isPresent()) {
								readers.add(new ShaderPackPrograms.Program((String) computeName.invoke(compute),
										(String) source.get(), List.of(), false,
										ShaderPackPrograms.Blend.DEFAULT, Map.of()));
							}
						}
					}
				}
				if (composites != null && i < composites.length && composites[i] != null) {
					program(composites[i]).ifPresent(readers::add);
				}
			}
			((Optional<?>) programGet.invoke(set, finalId)).flatMap(this::programOrEmpty).ifPresent(readers::add);
			return new ShaderPackPrograms(key, dimension, weather, readers, customVariables(pack));
		}

		private Optional<ShaderPackPrograms.Program> programOrEmpty(Object source) {
			try {
				return program(source);
			}
			catch (RuntimeException | Error failure) {
				throw failure;
			}
			catch (Throwable failure) {
				throw new IllegalStateException(failure);
			}
		}

		private Optional<ShaderPackPrograms.Program> program(Object source) throws Throwable {
			Optional<?> fragment = (Optional<?>) fragmentSource.invoke(source);
			if (fragment.isEmpty()) {
				return Optional.empty();
			}
			Object programDirectives = directives.invoke(source);
			int[] buffers = (int[]) drawBuffers.invoke(programDirectives);
			List<Integer> draw = new ArrayList<>();
			if (buffers != null) {
				for (int buffer : buffers) {
					draw.add(buffer);
				}
			}
			Map<Integer, ShaderPackPrograms.Blend> perBuffer = new LinkedHashMap<>();
			for (Object info : (List<?>) bufferBlends.invoke(programDirectives)) {
				Object mode = blendMode.invoke(info);
				perBuffer.put((int) blendIndex.invoke(info), mode == null ? ShaderPackPrograms.Blend.OFF : blend(mode));
			}
			return Optional.of(new ShaderPackPrograms.Program((String) sourceName.invoke(source), (String) fragment.get(), draw,
					(boolean) unknownDrawBuffers.invoke(programDirectives),
					programBlend((Optional<?>) blendOverride.invoke(programDirectives)), perBuffer));
		}

		private ShaderPackPrograms.Blend programBlend(Optional<?> override) throws Throwable {
			if (override.isEmpty()) {
				return ShaderPackPrograms.Blend.DEFAULT;
			}
			if (override.get() == overrideOff) {
				return ShaderPackPrograms.Blend.OFF;
			}
			// BlendModeOverride has no getter for its mode.
			Object mode = OVERRIDE_MODE.read(override.get());
			if (mode == FieldRead.UNREADABLE) {
				return ShaderPackPrograms.Blend.UNREADABLE;
			}
			return mode == null ? ShaderPackPrograms.Blend.OFF : blend(mode);
		}

		private ShaderPackPrograms.Blend blend(Object mode) throws Throwable {
			return ShaderPackPrograms.Blend.mode((int) srcRgb.invoke(mode), (int) dstRgb.invoke(mode),
					(int) srcAlpha.invoke(mode), (int) dstAlpha.invoke(mode));
		}

		private static Optional<Map<String, String>> customVariables(Object pack) {
			Object builder = CUSTOM_UNIFORMS.read(pack);
			if (builder == FieldRead.UNREADABLE || builder == null) {
				return Optional.empty();
			}
			// The builder's variable map is package-private; its records print their parsed expression.
			Object variables = CUSTOM_VARIABLES.read(builder);
			if (!(variables instanceof Map<?, ?> map)) {
				return Optional.empty();
			}
			Map<String, String> out = new LinkedHashMap<>();
			for (Map.Entry<?, ?> entry : map.entrySet()) {
				out.put(String.valueOf(entry.getKey()), expressionText(String.valueOf(entry.getValue())));
			}
			return Optional.of(out);
		}

		private static String expressionText(String variable) {
			int start = variable.indexOf("expression=");
			int end = variable.lastIndexOf(", uniform=");
			return start < 0 || end < start ? variable : variable.substring(start + "expression=".length(), end);
		}
	}

	/** A field read by reflection, logged and given up once it fails; Iris's jar has no module descriptor, so it is open. */
	private static final class FieldRead {
		private static final Object UNREADABLE = new Object();
		private final String branch;
		private final String owner;
		private final String name;
		private final String desc;
		private final AtomicBoolean failed = new AtomicBoolean();
		private volatile Field field;

		private FieldRead(String branch, String owner, String name, String desc) {
			this.branch = branch;
			this.owner = owner;
			this.name = name;
			this.desc = desc;
		}

		private Object read(Object instance) {
			if (failed.get()) {
				return UNREADABLE;
			}
			try {
				Field f = field;
				if (f == null) {
					f = Class.forName(owner.replace('/', '.'), false, ClientRenderCompatibility.class.getClassLoader())
							.getDeclaredField(name);
					f.setAccessible(true);
					field = f;
				}
				return f.get(instance);
			}
			catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
				if (failed.compareAndSet(false, true)) {
					RenderHook.warnUnavailable(branch, owner, name, desc, failure.getClass().getSimpleName());
				}
				return UNREADABLE;
			}
		}
	}

	private static void failCall(RenderHook hook, Member member, Throwable failure, boolean loadingComplete) {
		if (loadingComplete || failure instanceof Error && !(failure instanceof LinkageError)) {
			hook.failCall(member, failure);
		}
	}

	@FunctionalInterface
	private interface Resolver<T> {
		T resolve() throws ReflectiveOperationException;
	}

	private static final class IrisLookup<T> {
		private final RenderHook hook;
		private final Resolver<T> resolver;
		private volatile T cached;

		private IrisLookup(RenderHook hook, Resolver<T> resolver) {
			this.hook = hook;
			this.resolver = resolver;
		}

		private T get() {
			T result = cached;
			return result != null ? result : resolve();
		}

		private synchronized T resolve() {
			if (cached == null && !hook.isUnavailable()) {
				// An attempt started before load completion must remain retryable even if loading finishes meanwhile.
				boolean loadingComplete = irisLinkingComplete;
				try {
					cached = resolver.resolve();
				}
				catch (ReflectiveOperationException failure) {
					if (loadingComplete) {
						hook.fail(failure.getMessage());
					}
				}
			}
			return cached;
		}
	}

	public record Snapshot(
			boolean irisLoaded,
			boolean irisShaderPackInUse,
			boolean superResolutionLoaded) {}

	private ClientRenderCompatibility() {}
}
