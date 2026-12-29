package rotp.addons.oasis.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.ground.Heard;
import rotp.addons.oasis.ground.OwnGround;

/** Hands the player's own movement keys to the ground that has him. It names no key of its own. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID, value = Dist.CLIENT)
public final class OwnGroundInput {
    private OwnGroundInput() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onInput(MovementInputUpdateEvent event) {
        if (!OwnGround.isBusy() || event.getEntity() != Minecraft.getInstance().player) {
            return;
        }
        Input input = event.getInput();
        // The impulses are already cut down for a sneaking walk, and he swims at one speed.
        boolean moved = OwnGround.move(event.getEntity(), new OwnGround.Wish(
                Math.signum(input.forwardImpulse), Math.signum(input.leftImpulse), input.jumping, input.shiftKeyDown));
        if (moved) {
            input.forwardImpulse = input.leftImpulse = 0;
        }
        if (moved || OwnGround.holdsJump(event.getEntity())) {
            input.jumping = false;
        }
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        OwnGround.forget();
        Heard.forget();
    }

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        OwnGround.forget();
        Heard.forget();
    }
}
