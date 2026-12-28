package rotp.addons.anubis.client;

import net.minecraft.client.player.Input;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.grip.HeldFast;

/** A player takes no step as long as a blade is stuck between two palms and they are at one end of it. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class StandsStill {
    private StandsStill() {}

    /** Last, so that the steps the sword takes with them in a fit stop as well. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onWalk(MovementInputUpdateEvent event) {
        if (HeldFast.is(event.getEntity())) {
            Input input = event.getInput();
            input.forwardImpulse = 0;
            input.leftImpulse = 0;
            input.jumping = false;
        }
    }
}
