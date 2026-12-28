package rotp.addons.stand_bearing_creatures.client;

import net.neoforged.neoforge.client.event.RenderLivingEvent;

/** @deprecated The core synchronizes the Stand's scale for both the model and its hitbox. */
@Deprecated
public final class MobStandClientEvents {
    @Deprecated
    public static void beforeStandRender(RenderLivingEvent.Pre<?, ?> event) {}

    @Deprecated
    public static void afterStandRender(RenderLivingEvent.Post<?, ?> event) {}

    private MobStandClientEvents() {}
}
