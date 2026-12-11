package rotp.addons.kingcrimson.client.shatter;

import org.joml.Matrix4fc;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterPlan;
import rotp.core.client.cosmos.CosmosReturnFade;

/**
 * The universe fading off the returned world on a pack that does not declare the void: the core's return fade with King Crimson's
 * universe and its half second.
 */
@OnlyIn(Dist.CLIENT)
final class KingCrimsonShatterReturnFade {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final CosmosReturnFade FADE =
            new CosmosReturnFade(KingCrimsonShatterUniverse::paintOverFinal, KingCrimsonShatterPlan::returnOpacity);

    private KingCrimsonShatterReturnFade() {}

    /** Takes over the last erase frame's mask; it is deleted when the fade ends or something else begins. */
    static void begin(int lastMask, int width, int height) {
        if (FADE.begin(lastMask, width, height)) {
            LOGGER.info("King Crimson return fade: the universe fades off the returned world in {} s", KingCrimsonShatterPlan.RETURN_FADE_SECONDS);
        }
    }

    /** After the pack's final image, while the fade lasts. */
    static void paint(Matrix4fc view, Matrix4fc projection) {
        FADE.paint(view, projection);
    }

    static void close() {
        FADE.close();
    }
}
