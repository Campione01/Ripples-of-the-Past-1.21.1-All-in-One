package rotp.addons.twentiethcenturyboy;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

@EventBusSubscriber(modid = TwentiethCenturyBoyAddon.MOD_ID, value = Dist.CLIENT)
final class BraceInput {
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void move(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode != null && mc.level != null && mc.player != null && mc.player == event.getEntity()
                && TwentiethCenturyBoyAddon.locked(mc.player)) {
            var input = event.getInput();
            input.jumping = input.shiftKeyDown = false;
            // The synchronized movement attribute applies the fraction once.
            if (TwentiethCenturyBoyAddon.movementLocked(mc.player)) {
                input.up = input.down = input.left = input.right = false;
                input.forwardImpulse = input.leftImpulse = 0;
            }
        }
    }

    // Let the core see the brace toggle and hold releases before suppressing vanilla hand actions.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hands(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode != null && mc.level != null && mc.player != null && mc.screen == null
                && TwentiethCenturyBoyAddon.locked(mc.player)) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }
}
