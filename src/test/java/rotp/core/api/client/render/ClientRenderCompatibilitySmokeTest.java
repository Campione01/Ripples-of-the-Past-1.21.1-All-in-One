package rotp.core.api.client.render;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

import rotp.core.client.postfx.PostFxSmokeTest;
import rotp.core.client.rendertype.SodiumVertexWriterSmokeTest;

public final class ClientRenderCompatibilitySmokeTest {
	private static final String COMPAT = ClientRenderCompatibility.class.getName();
	private static final String RENDER_HOOK = "rotp.core.modcompat.RenderHook";
	private static final String IRIS = "net.irisshaders.iris.";
	private static final String IRIS_API = IRIS + "api.v0.IrisApi";
	private static final String MOD_LIST = "net.neoforged.fml.ModList";
	private static final String OVERWORLD = "minecraft:overworld";
	private static final String WEATHER_SOURCE = "#version 330\nuniform float rainStrength;\nvoid main() {}\n";

	private ClientRenderCompatibilitySmokeTest() {}

	public static void run() {
		float first = ClientRenderCompatibility.shaderSunPathRotation();
		float again = ClientRenderCompatibility.shaderSunPathRotation();
		check(first == 0.0F && again == 0.0F,
				"without a shader pack the sun keeps vanilla's path: " + first + ", " + again);
		for (int call = 0; call < 2; call++) {
			check(!ClientRenderCompatibility.shaderWeatherDepthWrite(), "without a shader pack weather writes no depth");
			check(ClientRenderCompatibility.shaderWeatherParticles(), "without a shader pack weather particles stay on");
			check(ClientRenderCompatibility.shaderKeepsSun(), "without a shader pack the sun is vanilla's");
			check(ClientRenderCompatibility.shaderPackPrograms(OVERWORLD).isEmpty(), "without a shader pack there are no programs");
		}
		try {
			verifyLateIrisVisibility();
			verifyUnreadableBlendOverride();
		}
		catch (ReflectiveOperationException failure) {
			throw new AssertionError("could not exercise the isolated Iris host", failure);
		}
		PostFxSmokeTest.run();
		SodiumVertexWriterSmokeTest.run();
	}

	public static void main(String[] args) throws ReflectiveOperationException {
		run();
		System.out.println("Iris shader-pack, shadow pass, sun path, weather flags and pack programs recovered after early calls;"
				+ " post pass helpers and Sodium writer checked");
	}

	private static void verifyLateIrisVisibility() throws ReflectiveOperationException {
		VisibilityLoader loader = new VisibilityLoader(hosts(BlendModeOverrideFixture.class), Map.of());
		Class<?> compatibility = loader.loadClass(COMPAT);
		var snapshot = compatibility.getMethod("snapshot");
		var shadow = compatibility.getMethod("isIrisShadowPass");
		var sunPath = compatibility.getMethod("shaderSunPathRotation");
		var depthWrite = compatibility.getMethod("shaderWeatherDepthWrite");
		var particles = compatibility.getMethod("shaderWeatherParticles");
		var programs = compatibility.getMethod("shaderPackPrograms", String.class);
		var before = snapshot.invoke(null);
		var irisLoaded = before.getClass().getMethod("irisLoaded");
		var packInUse = before.getClass().getMethod("irisShaderPackInUse");
		check((boolean) irisLoaded.invoke(before), "the loader must announce Iris before its classes are visible");
		check(!(boolean) packInUse.invoke(before) && !(boolean) shadow.invoke(null) && (float) sunPath.invoke(null) == 0.0F,
				"the early Iris calls must return their normal fallback values");
		check(!(boolean) depthWrite.invoke(null) && (boolean) particles.invoke(null)
				&& ((Optional<?>) programs.invoke(null, OVERWORLD)).isEmpty(),
				"the early weather and program calls must return their fallback values");
		check(loader.hiddenRequests > 0, "the early calls must encounter a real class lookup failure");

		loader.irisVisible = true;
		check((boolean) packInUse.invoke(snapshot.invoke(null)), "early miss prevented Iris shader-pack detection after Iris became visible");
		check((boolean) shadow.invoke(null), "early miss prevented Iris shadow-pass detection after Iris became visible");
		check((float) sunPath.invoke(null) == 23.5F, "early miss prevented Iris sun-path lookup after Iris became visible");
		check((boolean) depthWrite.invoke(null), "the pack's rain depth setting must be read after Iris became visible");
		check(!(boolean) particles.invoke(null), "the pack's weather particle setting must be read after Iris became visible");
		check(!(boolean) compatibility.getMethod("shaderKeepsSun").invoke(null), "a pack that turns vanilla's sun off must be known");

		Class<?> iris = loader.loadClass(IRIS + "Iris");
		iris.getField("current").set(null, loader.loadClass(IRIS + "shaderpack.ShaderPack").getConstructor().newInstance());
		ShaderPackPrograms read = programs(programs, OVERWORLD);
		Object namespaced = iris.getField("lastProgramSetId").get(null);
		check("minecraft".equals(namespaced.getClass().getField("namespace").get(namespaced))
				&& "overworld".equals(namespaced.getClass().getField("name").get(namespaced)),
				"the program set must be asked for the given dimension: " + namespaced);
		ShaderPackPrograms.Program weather = read.weather().orElseThrow(() -> new AssertionError("the weather program must be found"));
		check(weather.name().equals("gbuffers_textured_lit") && weather.source().equals(WEATHER_SOURCE),
				"the weather program must come from the fallback chain: " + weather.name());
		check(weather.drawBuffers().equals(List.of(0)) && !weather.unknownDrawBuffers(), "the weather draw buffers: " + weather.drawBuffers());
		check(weather.programBlend().equals(ShaderPackPrograms.Blend.mode(0, 1, 0, 0x0303)),
				"the weather program blend must be read from the override: " + weather.programBlend());
		check(weather.bufferBlends().equals(Map.of(12, ShaderPackPrograms.Blend.OFF)),
				"the weather buffer blends: " + weather.bufferBlends());
		List<String> readers = read.readers().stream().map(ShaderPackPrograms.Program::name).toList();
		check(readers.equals(List.of("composite_a", "composite", "final")),
				"the readers must be the compute, the fragment and the final program in order: " + readers);
		check(read.readers().get(0).source().equals("compute source"), "a compute reader carries its source");
		check(read.customVariables().equals(Optional.of(Map.of("rainAmt", "clamp(rainRaw, 0.0, 1.0)"))),
				"the custom variables must be read with their expression text: " + read.customVariables());
		check(read.dimension().equals(OVERWORLD) && read.packKey() != null, "the record names its dimension and pack");

		check(programs(programs, OVERWORLD) == read, "the same pack and dimension must return the kept record");
		ShaderPackPrograms nether = programs(programs, "minecraft:the_nether");
		check(nether != read && nether.packKey() == read.packKey(), "another dimension is read again under the same pack key");
		iris.getField("current").set(null, loader.loadClass(IRIS + "shaderpack.ShaderPack").getConstructor().newInstance());
		ShaderPackPrograms reloaded = programs(programs, OVERWORLD);
		check(reloaded != read && reloaded.packKey() != read.packKey(), "a new pack object must give a new record and key");

		loader.loadClass(IRIS_API).getField("packInUse").setBoolean(null, false);
		check(((Optional<?>) programs.invoke(null, OVERWORLD)).isEmpty(),
				"a stale pack object must not be read while no pack is in use");

		// R775 review F18: the last pack's programs, its expanded shader sources, stayed kept once shaders were off
		java.lang.reflect.Field kept = compatibility.getDeclaredField("lastPrograms");
		kept.setAccessible(true);
		check(kept.get(null) == null, "the programs of a pack no longer in use must not be kept");
		loader.loadClass(IRIS_API).getField("packInUse").setBoolean(null, true);
		programs(programs, OVERWORLD);
		check(kept.get(null) != null, "fixture: a pack in use keeps its programs");
		iris.getField("current").set(null, null);
		check(((Optional<?>) programs.invoke(null, OVERWORLD)).isEmpty() && kept.get(null) == null,
				"nor must those of a pack Iris has let go of");
	}

	private static void verifyUnreadableBlendOverride() throws ReflectiveOperationException {
		String field = Type.getInternalName(BlendModeOverrideFixture.class) + ".blendMode";
		VisibilityLoader loader = new VisibilityLoader(hosts(BlendModeOverrideFixture.class), Map.of(field, "renamedMode"));
		loader.irisVisible = true;
		Class<?> compatibility = loader.loadClass(COMPAT);
		loader.loadClass(IRIS + "Iris").getField("current")
				.set(null, loader.loadClass(IRIS + "shaderpack.ShaderPack").getConstructor().newInstance());
		ShaderPackPrograms read = programs(compatibility.getMethod("shaderPackPrograms", String.class), OVERWORLD);
		ShaderPackPrograms.Program weather = read.weather().orElseThrow(() -> new AssertionError("the weather program must be found"));
		check(weather.programBlend().kind() == ShaderPackPrograms.Blend.Kind.UNREADABLE,
				"a blend override whose mode cannot be read must say so: " + weather.programBlend());
		check(weather.bufferBlends().equals(Map.of(12, ShaderPackPrograms.Blend.OFF)) && read.readers().size() == 3
				&& read.customVariables().isPresent(), "one failed private read must remove only its own signal");
	}

	private static ShaderPackPrograms programs(java.lang.reflect.Method programs, String dimension)
			throws ReflectiveOperationException {
		return ((Optional<?>) programs.invoke(null, dimension)).map(ShaderPackPrograms.class::cast)
				.orElseThrow(() -> new AssertionError("the pack's programs must be read for " + dimension));
	}

	private static Map<String, Class<?>> hosts(Class<?> blendModeOverride) {
		Map<String, Class<?>> hosts = new HashMap<>();
		hosts.put(MOD_LIST, ModListFixture.class);
		hosts.put(IRIS_API, IrisApiFixture.class);
		hosts.put(IRIS + "Iris", IrisFixture.class);
		hosts.put(IRIS + "pipeline.PipelineManager", PipelineManagerFixture.class);
		hosts.put(IRIS + "pipeline.WorldRenderingPipeline", PipelineFixture.class);
		hosts.put(IRIS + "shaderpack.ShaderPack", ShaderPackFixture.class);
		hosts.put(IRIS + "uniforms.custom.CustomUniforms$Builder", CustomUniformsBuilderFixture.class);
		hosts.put(IRIS + "shaderpack.materialmap.NamespacedId", NamespacedIdFixture.class);
		hosts.put(IRIS + "shaderpack.programs.ProgramSet", ProgramSetFixture.class);
		hosts.put(IRIS + "shaderpack.programs.ProgramSource", ProgramSourceFixture.class);
		hosts.put(IRIS + "shaderpack.programs.ComputeSource", ComputeSourceFixture.class);
		hosts.put(IRIS + "shaderpack.loading.ProgramId", ProgramIdFixture.class);
		hosts.put(IRIS + "shaderpack.loading.ProgramArrayId", ProgramArrayIdFixture.class);
		hosts.put(IRIS + "shaderpack.properties.ProgramDirectives", ProgramDirectivesFixture.class);
		hosts.put(IRIS + "gl.blending.BlendMode", BlendModeFixture.class);
		hosts.put(IRIS + "gl.blending.BlendModeOverride", blendModeOverride);
		hosts.put(IRIS + "gl.blending.BufferBlendInformation", BufferBlendInformationFixture.class);
		return hosts;
	}

	private static final class VisibilityLoader extends ClassLoader {
		private final Map<String, Class<?>> hosts;
		private final SimpleRemapper hostNames;
		private boolean irisVisible;
		private int hiddenRequests;

		private VisibilityLoader(Map<String, Class<?>> hosts, Map<String, String> members) {
			super(ClientRenderCompatibilitySmokeTest.class.getClassLoader());
			this.hosts = hosts;
			Map<String, String> names = new HashMap<>(members);
			hosts.forEach((host, fixture) -> names.put(Type.getInternalName(fixture), host.replace('.', '/')));
			this.hostNames = new SimpleRemapper(names);
		}

		@Override
		protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			Class<?> fixture = hosts.get(name);
			if (fixture == null && !name.equals(COMPAT) && !name.startsWith(COMPAT + "$")
					&& !name.equals(RENDER_HOOK) && !name.startsWith(RENDER_HOOK + "$")) {
				return super.loadClass(name, resolve);
			}
			if (!irisVisible && name.startsWith(IRIS)) {
				hiddenRequests++;
				throw new ClassNotFoundException(name);
			}
			Class<?> type = findLoadedClass(name);
			if (type == null) {
				byte[] bytes = readClass(name, fixture);
				type = defineClass(name, bytes, 0, bytes.length);
			}
			if (resolve) {
				resolveClass(type);
			}
			return type;
		}

		private byte[] readClass(String name, Class<?> fixture) throws ClassNotFoundException {
			String internalName = fixture == null ? name.replace('.', '/') : Type.getInternalName(fixture);
			try (var in = getParent().getResourceAsStream(internalName + ".class")) {
				if (in == null) {
					throw new ClassNotFoundException(name);
				}
				if (fixture == null) {
					return in.readAllBytes();
				}
				ClassWriter writer = new ClassWriter(0);
				new ClassReader(in).accept(new ClassRemapper(writer, hostNames) {
					@Override public void visitNestHost(String nestHost) {}
					@Override public void visitInnerClass(String innerName, String outerName, String simpleName, int access) {}
				}, 0);
				return writer.toByteArray();
			}
			catch (IOException failure) {
				throw new ClassNotFoundException(name, failure);
			}
		}
	}

	public static final class ModListFixture {
		public static ModListFixture get() { return new ModListFixture(); }
		public boolean isLoaded(String id) { return id.equals("iris"); }
	}

	public static final class IrisApiFixture {
		public static boolean packInUse = true;
		public static IrisApiFixture getInstance() { return new IrisApiFixture(); }
		public boolean isShaderPackInUse() { return packInUse; }
		public boolean isRenderingShadowPass() { return true; }
	}

	public static final class IrisFixture {
		public static ShaderPackFixture current;
		public static NamespacedIdFixture lastProgramSetId;
		public static PipelineManagerFixture getPipelineManager() { return new PipelineManagerFixture(); }
		public static Optional<ShaderPackFixture> getCurrentPack() { return Optional.ofNullable(current); }
	}

	public static final class PipelineManagerFixture {
		public PipelineFixture getPipelineNullable() { return new PipelineFixture(); }
	}

	public static final class PipelineFixture {
		public float getSunPathRotation() { return 23.5F; }
		public boolean shouldWriteRainAndSnowToDepthBuffer() { return true; }
		public boolean shouldRenderWeatherParticles() { return false; }
		public boolean shouldRenderSun() { return false; }
	}

	public static final class ShaderPackFixture {
		public final CustomUniformsBuilderFixture customUniforms = new CustomUniformsBuilderFixture();
		public ProgramSetFixture getProgramSet(NamespacedIdFixture id) {
			IrisFixture.lastProgramSetId = id;
			return new ProgramSetFixture();
		}
	}

	public static final class CustomUniformsBuilderFixture {
		final Map<String, Object> variables = new LinkedHashMap<>();

		public CustomUniformsBuilderFixture() {
			variables.put("rainAmt", new VariableFixture("float", "rainAmt", new ExpressionFixture("clamp(rainRaw, 0.0, 1.0)"), false));
		}
	}

	/** Prints as Iris's package-private variable record does. */
	public record VariableFixture(String type, String name, ExpressionFixture expression, boolean uniform) {}

	public record ExpressionFixture(String text) {
		@Override
		public String toString() {
			return text;
		}
	}

	public static final class NamespacedIdFixture {
		public final String namespace;
		public final String name;

		public NamespacedIdFixture(String namespace, String name) {
			this.namespace = namespace;
			this.name = name;
		}
	}

	public enum ProgramIdFixture {
		Weather, TexturedLit, Textured, Basic, Final;

		// No enum switch in a fixture: its synthetic switch map class would stay in the test's package.
		public Optional<ProgramIdFixture> getFallback() {
			if (this == Weather) {
				return Optional.of(TexturedLit);
			}
			if (this == TexturedLit) {
				return Optional.of(Textured);
			}
			return this == Textured ? Optional.of(Basic) : Optional.empty();
		}
	}

	public enum ProgramArrayIdFixture {
		Setup, Composite
	}

	public static final class ProgramSetFixture {
		public Optional<ProgramSourceFixture> get(ProgramIdFixture id) {
			if (id == ProgramIdFixture.TexturedLit) {
				return Optional.of(new ProgramSourceFixture("gbuffers_textured_lit", WEATHER_SOURCE, new ProgramDirectivesFixture(
						new int[] {0}, Optional.of(new BlendModeOverrideFixture(new BlendModeFixture(0, 1, 0, 0x0303))),
						List.of(new BufferBlendInformationFixture(12, null)))));
			}
			if (id == ProgramIdFixture.Basic) {
				return Optional.of(new ProgramSourceFixture("gbuffers_basic", "basic", ProgramDirectivesFixture.plain()));
			}
			return id == ProgramIdFixture.Final
					? Optional.of(new ProgramSourceFixture("final", "final source", ProgramDirectivesFixture.plain()))
					: Optional.empty();
		}

		public ProgramSourceFixture[] getComposite(ProgramArrayIdFixture id) {
			return id == ProgramArrayIdFixture.Composite
					? new ProgramSourceFixture[] {new ProgramSourceFixture("composite", "composite source", ProgramDirectivesFixture.plain())}
					: new ProgramSourceFixture[0];
		}

		public ComputeSourceFixture[][] getCompute(ProgramArrayIdFixture id) {
			return id == ProgramArrayIdFixture.Composite
					? new ComputeSourceFixture[][] {{new ComputeSourceFixture("composite_a", "compute source")}}
					: new ComputeSourceFixture[0][];
		}
	}

	public static final class ProgramSourceFixture {
		private final String name;
		private final String source;
		private final ProgramDirectivesFixture directives;

		public ProgramSourceFixture(String name, String source, ProgramDirectivesFixture directives) {
			this.name = name;
			this.source = source;
			this.directives = directives;
		}

		public String getName() { return name; }
		public Optional<String> getFragmentSource() { return Optional.of(source); }
		public ProgramDirectivesFixture getDirectives() { return directives; }
	}

	public static final class ComputeSourceFixture {
		private final String name;
		private final String source;

		public ComputeSourceFixture(String name, String source) {
			this.name = name;
			this.source = source;
		}

		public String getName() { return name; }
		public Optional<String> getSource() { return Optional.of(source); }
	}

	public static final class ProgramDirectivesFixture {
		private final int[] drawBuffers;
		private final Optional<BlendModeOverrideFixture> blend;
		private final List<BufferBlendInformationFixture> bufferBlends;

		public ProgramDirectivesFixture(int[] drawBuffers, Optional<BlendModeOverrideFixture> blend,
				List<BufferBlendInformationFixture> bufferBlends) {
			this.drawBuffers = drawBuffers;
			this.blend = blend;
			this.bufferBlends = bufferBlends;
		}

		public static ProgramDirectivesFixture plain() {
			return new ProgramDirectivesFixture(new int[] {0}, Optional.empty(), List.of());
		}

		public int[] getDrawBuffers() { return drawBuffers; }
		public boolean hasUnknownDrawBuffers() { return false; }
		public Optional<BlendModeOverrideFixture> getBlendModeOverride() { return blend; }
		public List<BufferBlendInformationFixture> getBufferBlendOverrides() { return bufferBlends; }
	}

	public static final class BlendModeFixture {
		private final int srcRgb;
		private final int dstRgb;
		private final int srcAlpha;
		private final int dstAlpha;

		public BlendModeFixture(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
			this.srcRgb = srcRgb;
			this.dstRgb = dstRgb;
			this.srcAlpha = srcAlpha;
			this.dstAlpha = dstAlpha;
		}

		public int srcRgb() { return srcRgb; }
		public int dstRgb() { return dstRgb; }
		public int srcAlpha() { return srcAlpha; }
		public int dstAlpha() { return dstAlpha; }
	}

	public static final class BlendModeOverrideFixture {
		public static final BlendModeOverrideFixture OFF = new BlendModeOverrideFixture(null);
		private final BlendModeFixture blendMode;

		public BlendModeOverrideFixture(BlendModeFixture blendMode) {
			this.blendMode = blendMode;
		}
	}

	public static final class BufferBlendInformationFixture {
		private final int index;
		private final BlendModeFixture blendMode;

		public BufferBlendInformationFixture(int index, BlendModeFixture blendMode) {
			this.index = index;
			this.blendMode = blendMode;
		}

		public int index() { return index; }
		public BlendModeFixture blendMode() { return blendMode; }
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
