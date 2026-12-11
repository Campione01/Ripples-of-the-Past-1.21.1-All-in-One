package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.List;
import java.util.function.IntFunction;

import org.jetbrains.annotations.Nullable;

/** The scene depth captured for one twirl frame, between the render hooks and the shader pass. */
final class RefTwirlFrame {
    record Depth(int texture, int frameFbo, int width, int height, float scaleX, float scaleY) {}

    record Input(List<RefTwirls.Region> regions, Depth depth) {}

    @Nullable
    private Depth depth;

    void clearDepth() {
        depth = null;
    }

    /** Publish the copied texture and its filled extent only after the copy completes. */
    void captureDepth(int sourceTexture, int texture, int frameFbo, int width, int height, IntFunction<int[]> copy) {
        clearDepth();
        if (sourceTexture <= 0) {
            return;
        }
        int[] scaled = copy.apply(sourceTexture);
        float scaleX = scaled == null ? 1.0F : scaled[0] / (float) width;
        float scaleY = scaled == null ? 1.0F : scaled[1] / (float) height;
        depth = new Depth(texture, frameFbo, width, height, scaleX, scaleY);
    }

    @Nullable
    Input input(List<RefTwirls.Region> regions, int frameFbo, int width, int height) {
        if (depth == null || depth.frameFbo() != frameFbo || depth.width() != width || depth.height() != height
                || regions.isEmpty()) {
            return null;
        }
        return new Input(regions, depth);
    }
}
