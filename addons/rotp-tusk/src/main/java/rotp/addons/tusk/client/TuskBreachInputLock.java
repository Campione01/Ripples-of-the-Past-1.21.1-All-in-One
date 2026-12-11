package rotp.addons.tusk.client;

import net.minecraft.client.player.Input;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskLoveTrain;

@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class TuskBreachInputLock {
    private TuskBreachInputLock() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void lock(MovementInputUpdateEvent event) {
        if (TuskLoveTrain.inputLocked(event.getEntity())) {
            Input input = event.getInput();
            input.forwardImpulse = 0;
            input.leftImpulse = 0;
            input.up = false;
            input.down = false;
            input.left = false;
            input.right = false;
            input.jumping = false;
            input.shiftKeyDown = false;
        }
    }
}
