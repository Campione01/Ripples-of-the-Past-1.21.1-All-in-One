package rotp.core.api.client.render;

import static rotp.core.modcompat.RenderHook.Kind.INSTANCE_METHOD;
import static rotp.core.modcompat.RenderHook.Kind.STATIC_METHOD;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;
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

	public static Snapshot snapshot() {
		ModList mods = ModList.get();
		if (mods == null) {
			return new Snapshot(false, false, false);
		}
		boolean irisLoaded = mods.isLoaded("iris");
		return new Snapshot(
				irisLoaded,
				irisLoaded && readFlag(PACK_STATUS, PACK_IN_USE, PackStatus.ACCESS),
				mods.isLoaded("super_resolution"));
	}

	public static boolean isIrisShadowPass() {
		return RenderHook.isLoaded("iris") && readFlag(SHADOW_STATUS, SHADOW_PASS, ShadowStatus.ACCESS);
	}

	private static boolean readFlag(RenderHook hook, Member member, IrisFlag methods) {
		if (methods == null || hook.isUnavailable()) {
			return false;
		}
		try {
			Object instance = (Object) methods.getInstance().invokeExact();
			return instance != null && (boolean) methods.query().invokeExact(instance);
		}
		catch (Throwable failure) {
			hook.failCall(member, failure);
			return false;
		}
	}

	private record IrisFlag(MethodHandle getInstance, MethodHandle query) {
		static IrisFlag resolve(RenderHook hook, Member member) {
			try {
				return new IrisFlag(GET_INSTANCE.resolve().asType(MethodType.methodType(Object.class)),
						member.resolve().asType(MethodType.methodType(boolean.class, Object.class)));
			}
			catch (ReflectiveOperationException failure) {
				hook.fail(failure.getMessage());
				return null;
			}
		}
	}

	private static final class PackStatus {
		private static final IrisFlag ACCESS = IrisFlag.resolve(PACK_STATUS, PACK_IN_USE);
	}

	private static final class ShadowStatus {
		private static final IrisFlag ACCESS = IrisFlag.resolve(SHADOW_STATUS, SHADOW_PASS);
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
		SunPathMethods methods = SunPathMethods.ACCESS;
		if (methods == null || SUN_PATH.isUnavailable()) {
			return 0.0F;
		}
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
			SUN_PATH.failCall(GET_MANAGER, failure);
			return 0.0F;
		}
	}

	private record SunPathMethods(
			MethodHandle getPipelineManager,
			MethodHandle getPipelineNullable,
			MethodHandle getSunPathRotation) {
		private static final SunPathMethods ACCESS = resolve();

		private static SunPathMethods resolve() {
			try {
				return new SunPathMethods(
						GET_MANAGER.resolve().asType(MethodType.methodType(Object.class)),
						GET_PIPELINE.resolve().asType(MethodType.methodType(Object.class, Object.class)),
						SUN_ROTATION.resolve().asType(MethodType.methodType(float.class, Object.class)));
			}
			catch (ReflectiveOperationException failure) {
				SUN_PATH.fail(failure.getMessage());
				return null;
			}
		}
	}

	public record Snapshot(
			boolean irisLoaded,
			boolean irisShaderPackInUse,
			boolean superResolutionLoaded) {}

	private ClientRenderCompatibility() {}
}
