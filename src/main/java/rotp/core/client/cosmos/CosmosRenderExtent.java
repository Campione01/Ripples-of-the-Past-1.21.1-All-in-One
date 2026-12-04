package rotp.core.client.cosmos;

import static rotp.core.modcompat.RenderHook.Kind.STATIC_METHOD;

import java.lang.invoke.MethodHandle;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.modcompat.RenderHook;
import rotp.core.modcompat.RenderHook.Member;

/**
 * The part of the world's depth texture a pack has filled: an upscaler (Super Resolution) renders into a corner of it while the
 * final image is at display size. Read at run time and optional.
 */
@OnlyIn(Dist.CLIENT)
public final class CosmosRenderExtent {
    private static final String SR = "io/homo/superresolution/";
    private static final Member APPLIES = new Member(STATIC_METHOD, SR + "shadercompat/IrisShaderCompatUtils",
            "shouldApplySuperResolutionChanges", "()Z");
    private static final Member WIDTH = new Member(STATIC_METHOD, SR + "api/SuperResolutionAPI", "getRenderWidth", "()I");
    private static final Member HEIGHT = new Member(STATIC_METHOD, SR + "api/SuperResolutionAPI", "getRenderHeight", "()I");
    private static final RenderHook EXTENT = new RenderHook("cosmos-super-resolution-extent", APPLIES);

    private CosmosRenderExtent() {}

    /** The filled width and height of a {@code width} x {@code height} target, or the original dimensions. */
    public static int[] of(int width, int height) {
        int[] scaled = scaledOrNull(width, height);
        return scaled != null ? scaled : new int[] {width, height};
    }

    /** The filled extent while an upscaler renders into a corner of the targets, null while none does. */
    public static int[] scaledOrNull(int width, int height) {
        if (!hostsPresent() || EXTENT.isUnavailable()) return null;
        Scale scale = Scale.ACCESS;
        if (scale == null) return null;
        try {
            if (!(boolean) scale.enabled.invokeExact()) return null;
            int filledWidth = (int) scale.renderWidth.invokeExact();
            int filledHeight = (int) scale.renderHeight.invokeExact();
            return new int[] {Math.min(width, filledWidth), Math.min(height, filledHeight)};
        } catch (Throwable failure) {
            EXTENT.failCall(APPLIES, failure);
            return null;
        }
    }

    /** The upscaler is installed but its extent cannot be read: a depth that must match its pixels cannot be trusted. */
    public static boolean unavailable() {
        return hostsPresent() && (Scale.ACCESS == null || EXTENT.isUnavailable());
    }

    private static boolean hostsPresent() {
        // The extent query is for the Iris path and calls IrisApi directly inside Super Resolution.
        return RenderHook.isLoaded("super_resolution") && RenderHook.isLoaded("iris");
    }

    private record Scale(MethodHandle enabled, MethodHandle renderWidth, MethodHandle renderHeight) {
        private static final Scale ACCESS = resolve();

        private static Scale resolve() {
            try {
                return new Scale(APPLIES.resolve(), WIDTH.resolve(), HEIGHT.resolve());
            } catch (ReflectiveOperationException failure) {
                EXTENT.fail(failure.getMessage());
                return null;
            }
        }
    }
}
