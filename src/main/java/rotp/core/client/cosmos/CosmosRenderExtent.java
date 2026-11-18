package rotp.core.client.cosmos;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;

/**
 * The part of the world's depth texture a pack has filled: an upscaler (Super Resolution) renders into a corner of it while the
 * final image is at display size. Read at run time and optional.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosRenderExtent {
    private static final Logger LOGGER = LogUtils.getLogger();

    private CosmosRenderExtent() {}

    /** The filled width and height of a {@code width} x {@code height} target; throws when the upscaler cannot be asked. */
    public static int[] of(int width, int height) {
        int[] scaled = scaledOrNull(width, height);
        return scaled != null ? scaled : new int[] {width, height};
    }

    /** The filled extent while an upscaler renders into a corner of the targets, null while none does. */
    public static int[] scaledOrNull(int width, int height) {
        if (Scale.ACCESS != null && Scale.ACCESS.applies()) {
            return new int[] {Math.min(width, Scale.ACCESS.width()), Math.min(height, Scale.ACCESS.height())};
        }
        return null;
    }

    /** The upscaler is installed but its extent cannot be read: a depth that must match its pixels cannot be trusted. */
    public static boolean unavailable() {
        return Scale.UNAVAILABLE;
    }

    private record Scale(MethodHandle enabled, MethodHandle renderWidth, MethodHandle renderHeight) {
        private static final boolean PRESENT = ModList.get().isLoaded("super_resolution");
        private static final Scale ACCESS = resolve();
        private static final boolean UNAVAILABLE = PRESENT && ACCESS == null;

        private static Scale resolve() {
            if (!PRESENT) return null;
            try {
                ClassLoader loader = CosmosRenderExtent.class.getClassLoader();
                Class<?> api = loader.loadClass("io.homo.superresolution.api.SuperResolutionAPI");
                Class<?> iris = loader.loadClass("io.homo.superresolution.shadercompat.IrisShaderCompatUtils");
                var lookup = MethodHandles.publicLookup();
                return new Scale(lookup.findStatic(iris, "shouldApplySuperResolutionChanges", MethodType.methodType(boolean.class)),
                        lookup.findStatic(api, "getRenderWidth", MethodType.methodType(int.class)),
                        lookup.findStatic(api, "getRenderHeight", MethodType.methodType(int.class)));
            } catch (ReflectiveOperationException | LinkageError failure) {
                LOGGER.warn("Cosmos effects cannot resolve the upscaler's render extent.", failure);
                return null;
            }
        }

        boolean applies() { return (boolean) call(enabled); }
        int width() { return (int) call(renderWidth); }
        int height() { return (int) call(renderHeight); }

        private static Object call(MethodHandle handle) {
            try {
                return handle.invoke();
            } catch (Throwable failure) {
                if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
                throw new IllegalStateException("Could not query the active render extent", failure);
            }
        }
    }
}
