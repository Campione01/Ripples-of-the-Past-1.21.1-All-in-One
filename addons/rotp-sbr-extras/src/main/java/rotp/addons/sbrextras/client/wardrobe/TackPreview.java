package rotp.addons.sbrextras.client.wardrobe;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.sbrextras.wardrobe.StorySets;

/** Which mount wears the sewing machine's selected set. Kept free of client classes so the contract can run it. */
public final class TackPreview {
    public enum Body { HORSE, CAMEL }

    // The core fits a 2-block player into its 71 x 100 px showcase at 43 px per block, so the box is about 1.65 blocks wide.
    public static final float FIT_HEIGHT = 2.0F;
    public static final float FIT_WIDTH = 1.5F;
    // A mount seen from the front-left spans about this many of its collision widths: the body is long and the head leads.
    public static final float REACH = 1.5F;

    private TackPreview() {}

    /** The factor, at most 1, that keeps a mount of this size inside the showcase in height and in width. */
    public static float fit(float width, float height) {
        return Math.min(1.0F, Math.min(FIT_HEIGHT / (height + 0.3F), FIT_WIDTH / (width * REACH)));
    }

    /** The body for a tack set while new tack may be made; null leaves the core's player showcase alone. */
    @Nullable
    public static Body body(@Nullable ResourceLocation set, boolean supplyOn) {
        if (!supplyOn || set == null) return null;
        if (set.equals(StorySets.VALKYRIE)) return Body.HORSE;
        if (set.equals(StorySets.CAMEL)) return Body.CAMEL;
        return null;
    }
}
