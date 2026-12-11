package rotp.addons.kingcrimson.client;

import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.client.shatter.KingCrimsonShatterClient;
import rotp.core.client.cosmos.CosmosGuiFallback;

/** Final-main-target fallback when the Iris void shell cannot be drawn: the core's GUI fallback in King Crimson's colours. */
public final class KingCrimsonTimeEraseIrisOverlay extends CosmosGuiFallback {
    public KingCrimsonTimeEraseIrisOverlay() {
        super(KingCrimsonShatterClient::useIrisOverlay,
                KingCrimsonAddon.id("textures/environment/time_erase_iris_overlay.png"),
                0xE00C0000,
                0.60F,
                0.78F);
    }
}
