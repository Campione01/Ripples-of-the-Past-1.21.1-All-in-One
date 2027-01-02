package rotp.addons.kingcrimson.client.shatter;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterPlan;
import rotp.core.client.cosmos.CosmosPictureFade;

/**
 * The erase fading off the returned world on a pack that does not declare the void: its last finished picture, the red bodies in it,
 * over King Crimson's half second.
 */
@OnlyIn(Dist.CLIENT)
final class KingCrimsonShatterReturnFade {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final CosmosPictureFade FADE = new CosmosPictureFade(KingCrimsonShatterPlan::returnOpacity);

    private KingCrimsonShatterReturnFade() {}

    /** In each frame of an erase that will fade, after all that is drawn into the picture. */
    static void keep() {
        FADE.keep();
    }

    /** The erase is over and its world is back. */
    static void begin() {
        if (FADE.begin()) {
            LOGGER.info("King Crimson return fade: the erase fades off the returned world in {} s", KingCrimsonShatterPlan.RETURN_FADE_SECONDS);
        }
    }

    /** After everything else that is drawn into the returned world's picture, while the fade lasts. */
    static void paint() {
        FADE.paint();
    }

    static void close() {
        FADE.close();
    }
}
