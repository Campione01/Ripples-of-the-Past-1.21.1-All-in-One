package rotp.addons.anubis.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.core.client.ClientGlobals;
import rotp.core.client.input.InputHandler;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.playersteering.client.HeldPlayerClient;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * With a Stand out, or with the bar of another power open, the core takes the use button for a move before the game asks what the
 * player looks at. An empty hand before a sword on the ground comes first, whatever else is held down. The game's own aim counts:
 * within its reach, and whoever stands nearer on the same line is meant instead.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class TakeUpPress {
    /** The key that took one up is still down. The game goes on clicking with it, and the core would answer with a move. */
    private static boolean spent;

    private TakeUpPress() {}

    /** Ahead of the core. A press cancelled here does not reach the game either, so a button that stays down clicks no more. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onMouseButton(InputEvent.MouseButton.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getAction() == InputConstants.PRESS && minecraft.screen == null && minecraft.getOverlay() == null
                && minecraft.mouseHandler.isMouseGrabbed()
                && minecraft.options.keyUse.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(event.getButton()))
                && takesUp(minecraft)) {
            event.setCanceled(true);
        }
    }

    /** A use key on the keyboard is heard only here. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isUseItem() && event.getHand() == InteractionHand.MAIN_HAND && (spent || takesUp(Minecraft.getInstance()))) {
            spent = true;
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Pre event) {
        spent &= Minecraft.getInstance().options.keyUse.isDown();
    }

    private static boolean takesUp(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (minecraft.gameMode == null || minecraft.level == null || minecraft.player == null) {
            return false;
        }
        if (!isForAMove() || !hasFreeHand(minecraft, player) || !(minecraft.hitResult instanceof EntityHitResult aim)
                || !(aim.getEntity() instanceof LooseBlade blade)) {
            return false;
        }
        if (minecraft.gameMode.interact(player, blade, InteractionHand.MAIN_HAND).shouldSwing()) {
            player.swing(InteractionHand.MAIN_HAND);
        }
        return true;
    }

    /** If not, the game's own click does all of this by itself. */
    private static boolean isForAMove() {
        InputHandler input = InputHandler.getInstance();
        return ClientGlobals.playerStandEntity != null || input != null && input.getActiveControlScheme() != null;
    }

    /** Whoever is held, or steers their Stand, has the button as before. All else that keeps a hand from things refuses the taking itself. */
    private static boolean hasFreeHand(Minecraft minecraft, LocalPlayer player) {
        StandEntity stand = ClientGlobals.playerStandEntity;
        return player.getMainHandItem().isEmpty() && !player.isHandsBusy() && minecraft.getCameraEntity() == player
                && (stand == null || !stand.isManuallyControlled()) && !HeldPlayerClient.handsAreTaken()
                && !LivingComponentPossession.isPossessingSomeone(player) && !ModStatusEffects.isStunned(player)
                && !TimeStopState.shouldFreezeClientEntity(player);
    }
}
