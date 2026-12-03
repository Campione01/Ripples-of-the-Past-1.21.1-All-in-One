package rotp.core.api.client.render;

import java.lang.reflect.Method;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;

/**
 * Read-only compatibility state for addon-owned client render effects.
 *
 * <p>This API deliberately does not expose either Iris or Super Resolution
 * framebuffers. Addons should keep ownership of their own effect and use the
 * current Minecraft main target through {@link AddonPostEffect}.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class ClientRenderCompatibility {
	private static final String IRIS_API =
			"net.irisshaders.iris.api.v0.IrisApi";
	private static final String IRIS = "net.irisshaders.iris.Iris";
	private static final String IRIS_PIPELINE_MANAGER =
			"net.irisshaders.iris.pipeline.PipelineManager";
	private static final String IRIS_PIPELINE =
			"net.irisshaders.iris.pipeline.WorldRenderingPipeline";
	private static volatile IrisApiMethods irisApiMethods;
	private static volatile SunPathMethods sunPathMethods;

	public static Snapshot snapshot() {
		ModList mods = ModList.get();
		boolean irisLoaded = mods.isLoaded("iris");
		return new Snapshot(
				irisLoaded,
				irisLoaded && isIrisShaderPackInUse(),
				mods.isLoaded("super_resolution"));
	}

	private static boolean isIrisShaderPackInUse() {
		IrisApiMethods methods = irisApiMethods();
		if (methods == null) {
			return false;
		}
		try {
			Object irisApi = methods.getInstance().invoke(null);
			return irisApi != null && Boolean.TRUE.equals(
					methods.isShaderPackInUse().invoke(irisApi));
		}
		catch (ReflectiveOperationException | LinkageError ignored) {
			return false;
		}
	}

	public static boolean isIrisShadowPass() {
		ModList mods = ModList.get();
		if (mods == null || !mods.isLoaded("iris")) {
			return false;
		}
		IrisApiMethods methods = irisApiMethods();
		if (methods == null) {
			return false;
		}
		try {
			Object irisApi = methods.getInstance().invoke(null);
			return irisApi != null && Boolean.TRUE.equals(methods.isRenderingShadowPass().invoke(irisApi));
		}
		catch (ReflectiveOperationException | LinkageError ignored) {
			return false;
		}
	}

	private static IrisApiMethods irisApiMethods() {
		IrisApiMethods methods = irisApiMethods;
		if (methods != null) {
			return methods;
		}
		synchronized (ClientRenderCompatibility.class) {
			methods = irisApiMethods;
			if (methods != null) {
				return methods;
			}
			try {
				Class<?> irisApi = Class.forName(
						IRIS_API,
						false,
						ClientRenderCompatibility.class.getClassLoader());
				methods = new IrisApiMethods(
						irisApi.getMethod("getInstance"),
						irisApi.getMethod("isShaderPackInUse"),
						irisApi.getMethod("isRenderingShadowPass"));
				irisApiMethods = methods;
				return methods;
			}
			catch (ReflectiveOperationException | LinkageError ignored) {
				// Do not cache failure: Iris may not be visible until mod loading completes.
				return null;
			}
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
		ModList mods = ModList.get();
		if (mods == null || !mods.isLoaded("iris")) {
			return 0.0F;
		}
		SunPathMethods methods = sunPathMethods();
		if (methods == null) {
			return 0.0F;
		}
		try {
			Object manager = methods.getPipelineManager().invoke(null);
			Object pipeline = manager == null ? null
					: methods.getPipelineNullable().invoke(manager);
			if (pipeline == null) {
				return 0.0F;
			}
			Object rotation = methods.getSunPathRotation().invoke(pipeline);
			return rotation instanceof Float degrees && Float.isFinite(degrees)
					? degrees : 0.0F;
		}
		catch (ReflectiveOperationException | LinkageError ignored) {
			return 0.0F;
		}
	}

	private static SunPathMethods sunPathMethods() {
		SunPathMethods methods = sunPathMethods;
		if (methods != null) {
			return methods;
		}
		synchronized (ClientRenderCompatibility.class) {
			methods = sunPathMethods;
			if (methods != null) {
				return methods;
			}
			try {
				ClassLoader loader =
						ClientRenderCompatibility.class.getClassLoader();
				Class<?> iris = Class.forName(IRIS, false, loader);
				Class<?> manager = Class.forName(IRIS_PIPELINE_MANAGER, false, loader);
				Class<?> pipeline = Class.forName(IRIS_PIPELINE, false, loader);
				methods = new SunPathMethods(
						iris.getMethod("getPipelineManager"),
						manager.getMethod("getPipelineNullable"),
						pipeline.getMethod("getSunPathRotation"));
				sunPathMethods = methods;
				return methods;
			}
			catch (ReflectiveOperationException | LinkageError ignored) {
				// Do not cache failure: Iris may not be visible until mod loading completes.
				return null;
			}
		}
	}

	private record IrisApiMethods(
			Method getInstance,
			Method isShaderPackInUse,
			Method isRenderingShadowPass) {}

	private record SunPathMethods(
			Method getPipelineManager,
			Method getPipelineNullable,
			Method getSunPathRotation) {}

	public record Snapshot(
			boolean irisLoaded,
			boolean irisShaderPackInUse,
			boolean superResolutionLoaded) {}

	private ClientRenderCompatibility() {}
}
