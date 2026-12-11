package rotp.addons.kingcrimson.client.shatter;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonPhase5Spec;
import rotp.core.client.cosmos.CosmosShellAtlas;

/** Produces the camera-independent color atlas sampled by the Iris void shell: the core's shell atlas in King Crimson's colours. */
public final class KingCrimsonShatterVoidTexture {
    static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            KingCrimsonAddon.MOD_ID, "shatter/void_atlas");
    private static final CosmosShellAtlas ATLAS = new CosmosShellAtlas(
            TEXTURE,
            KingCrimsonShatterIrisConstants.VOID_COLOR,
            KingCrimsonShatterIrisConstants.VOID_STAR_COLOR,
            KingCrimsonShatterIrisConstants.VOID_STARS_PER_FACE,
            KingCrimsonShatterIrisConstants.VOID_STAR_HALF_WIDTH,
            KingCrimsonShatterIrisConstants.VOID_HALF_EDGE,
            KingCrimsonPhase5Spec.TIME_ERASE_SKY_RANDOM_SEED);

    private KingCrimsonShatterVoidTexture() {}

    static float u(int face, float local) {
        return CosmosShellAtlas.u(face, local);
    }

    static float v(int face, float local) {
        return CosmosShellAtlas.v(face, local);
    }

    /** Fill the atlas once before the shell draw. The static placeholder does not animate with time. */
    static boolean fill(double seconds) {
        return ATLAS.fill();
    }

    public static void close() {
        ATLAS.close();
    }
}
