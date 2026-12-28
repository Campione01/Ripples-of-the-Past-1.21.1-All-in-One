package rotp.addons.anubis.client.will;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import org.lwjgl.glfw.GLFW;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.net.AnubisPackets;

/**
 * The way out of a fit: sneak and the use button put the sword away, as they do at any other time. The player's hands are not
 * their own then, and with their Stand out the button would be the Stand's, so it is read here before anybody else has it.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class WayOut {
    /** This press has put the sword away. As long as it lasts it does nothing else, or it would draw it again. */
    private static boolean spent;

    private WayOut() {}

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameMode == null || minecraft.level == null || minecraft.player == null || !isDown(minecraft, minecraft.options.keyUse)) {
            spent = false;
        } else if (!spent && minecraft.screen == null && isTaken(minecraft.player) && minecraft.options.keyShift.isDown()) {
            spent = true;
            AnubisPackets.sendAct(HolderAct.SHEATHE, true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (spent && event.isUseItem()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    private static boolean isTaken(LocalPlayer player) {
        GripView view = GripView.of(player);
        return view != null && view.phase() == WillPhase.FIT;
    }

    /** A mouse button as it is: the core may have taken the press before the game has heard of it. */
    private static boolean isDown(Minecraft minecraft, KeyMapping mapping) {
        InputConstants.Key key = mapping.getKey();
        return key.getType() == InputConstants.Type.MOUSE
                ? GLFW.glfwGetMouseButton(minecraft.getWindow().getWindow(), key.getValue()) == GLFW.GLFW_PRESS : mapping.isDown();
    }
}
