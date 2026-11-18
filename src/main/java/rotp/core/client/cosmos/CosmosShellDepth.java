package rotp.core.client.cosmos;

import org.joml.Matrix4fc;

/**
 * Depths of the camera-centred void shells. A shell is drawn at a fixed depth just under 1, which a pack takes for its sky at 1
 * exactly; each effect keeps its own step so that the depth says whose shell a pixel is. King Crimson's is one step under 1, Gold
 * Experience Requiem's two, in front of it, and its mask takes three as well, because a 24-bit depth reads back within a step. A
 * new effect takes a step with one free step on either side (five, with six for its read-back). Before the composites the shell's
 * depth moves to a plain distance (see {@link #depthAtDistance}). Pure.
 */
public final class CosmosShellDepth {
    /** The depth of a shell {@code stepsUnderOne} float steps under 1. */
    public static float underOne(int stepsUnderOne) {
        float depth = 1.0F;
        for (int i = 0; i < stepsUnderOne; i++) {
            depth = Math.nextDown(depth);
        }
        return depth;
    }

    /** King Crimson's shell: one step under 1. */
    public static final float FARTHEST = underOne(1);

    private CosmosShellDepth() {}

    /** The bits a depth texel holds for a shell depth, as the depth programs compare them. */
    public static int bits(float depth) {
        return Float.floatToRawIntBits(depth);
    }

    public static float farPlane(Matrix4fc projection) {
        // At the far plane, clip-space Z equals W for a view-space point at Z = -far.
        return (projection.m32() - projection.m33()) / (projection.m22() - projection.m23());
    }

    /** The window depth of a view-space point at {@code distance} in front of the camera. */
    public static float depthAtDistance(Matrix4fc projection, float distance) {
        float clipZ = projection.m32() - distance * projection.m22();
        float clipW = projection.m33() - distance * projection.m23();
        return (clipZ / clipW + 1.0F) * 0.5F;
    }
}
