package rotp.core.api.client.render;

import java.io.IOException;
import java.util.Map;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

public final class ClientRenderCompatibilitySmokeTest {
	private static final String COMPAT = ClientRenderCompatibility.class.getName();
	private static final String RENDER_HOOK = "rotp.core.modcompat.RenderHook";
	private static final String IRIS = "net.irisshaders.iris.";
	private static final String IRIS_API = IRIS + "api.v0.IrisApi";
	private static final String MOD_LIST = "net.neoforged.fml.ModList";

	private ClientRenderCompatibilitySmokeTest() {}

	public static void run() {
		float first = ClientRenderCompatibility.shaderSunPathRotation();
		float again = ClientRenderCompatibility.shaderSunPathRotation();
		check(first == 0.0F && again == 0.0F,
				"without a shader pack the sun keeps vanilla's path: " + first + ", " + again);
		try {
			verifyLateIrisVisibility();
		}
		catch (ReflectiveOperationException failure) {
			throw new AssertionError("could not exercise the isolated Iris host", failure);
		}
	}

	public static void main(String[] args) throws ReflectiveOperationException {
		verifyLateIrisVisibility();
		System.out.println("Iris shader-pack, shadow pass and sun path recovered after early calls");
	}

	private static void verifyLateIrisVisibility() throws ReflectiveOperationException {
		VisibilityLoader loader = new VisibilityLoader();
		Class<?> compatibility = loader.loadClass(COMPAT);
		var snapshot = compatibility.getMethod("snapshot");
		var shadow = compatibility.getMethod("isIrisShadowPass");
		var sunPath = compatibility.getMethod("shaderSunPathRotation");
		var before = snapshot.invoke(null);
		var irisLoaded = before.getClass().getMethod("irisLoaded");
		var packInUse = before.getClass().getMethod("irisShaderPackInUse");
		check((boolean) irisLoaded.invoke(before), "the loader must announce Iris before its classes are visible");
		check(!(boolean) packInUse.invoke(before) && !(boolean) shadow.invoke(null) && (float) sunPath.invoke(null) == 0.0F,
				"the early Iris calls must return their normal fallback values");
		check(loader.hiddenRequests > 0, "the early calls must encounter a real class lookup failure");

		loader.irisVisible = true;
		check((boolean) packInUse.invoke(snapshot.invoke(null)), "early miss prevented Iris shader-pack detection after Iris became visible");
		check((boolean) shadow.invoke(null), "early miss prevented Iris shadow-pass detection after Iris became visible");
		check((float) sunPath.invoke(null) == 23.5F, "early miss prevented Iris sun-path lookup after Iris became visible");
	}

	private static final class VisibilityLoader extends ClassLoader {
		private static final Map<String, Class<?>> HOSTS = Map.of(
				MOD_LIST, ModListFixture.class, IRIS_API, IrisApiFixture.class, IRIS + "Iris", IrisFixture.class,
				IRIS + "pipeline.PipelineManager", PipelineManagerFixture.class,
				IRIS + "pipeline.WorldRenderingPipeline", PipelineFixture.class);
		private static final SimpleRemapper HOST_NAMES = new SimpleRemapper(HOSTS.entrySet().stream()
				.collect(java.util.stream.Collectors.toMap(entry -> Type.getInternalName(entry.getValue()),
						entry -> entry.getKey().replace('.', '/'))));
		private boolean irisVisible;
		private int hiddenRequests;

		private VisibilityLoader() {
			super(ClientRenderCompatibilitySmokeTest.class.getClassLoader());
		}

		@Override
		protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			Class<?> fixture = HOSTS.get(name);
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
				new ClassReader(in).accept(new ClassRemapper(writer, HOST_NAMES) {
					@Override public void visitNestHost(String nestHost) {}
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
		public static IrisApiFixture getInstance() { return new IrisApiFixture(); }
		public boolean isShaderPackInUse() { return true; }
		public boolean isRenderingShadowPass() { return true; }
	}

	public static final class IrisFixture {
		public static PipelineManagerFixture getPipelineManager() { return new PipelineManagerFixture(); }
	}

	public static final class PipelineManagerFixture {
		public PipelineFixture getPipelineNullable() { return new PipelineFixture(); }
	}

	public static final class PipelineFixture {
		public float getSunPathRotation() { return 23.5F; }
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
