package rotp.addons.anubis.client.input;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.client.fx.SwordHand;
import rotp.addons.anubis.stand.StandHands;
import rotp.core.api.client.render.HeldItemButtonClaims;
import rotp.core.client.ClientGlobals;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.client.input.controlscheme.ClientControlScheme.Bind;
import rotp.core.client.input.controlscheme.ClientControlScheme.MoveGroup;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * The mouse of a Stand that has the sword and no cut of its own ({@link StandHands#cutsLikeAHolder}). Its bare attack button strokes as
 * it does for a holder. With the variation key that button does what it does on its own without the sword, and with the sneak key as well
 * what it does with the variation key then. The use button is the Stand's, whole.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class StandMouse {
    /**
     * A press of the attack button that is the sword's. It stays so until the button is up, whatever becomes of the sword meanwhile: the
     * same press is not to begin a move of the Stand's own.
     *
     * @param steered whether the Stand was steered as it began
     */
    private record Press(BooleanSupplier isDown, boolean steered) {}

    /** @param all the binds of the Stand's controls as they are without the sword */
    private record Arranged(MoveGroup controls, List<Bind> all) {}

    private static final AttackPress ATTACK = new AttackPress();
    @Nullable
    private static Press press;
    @Nullable
    private static Arranged arranged;
    private static boolean asksTheOthers;

    private StandMouse() {}

    // -- The attack button -------------------------------------------------------------------------------------------------

    /** Ahead of the core, which would take the press for the Stand's own move. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onMouseButton(InputEvent.MouseButton.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getAction() != InputConstants.PRESS || minecraft.screen != null || minecraft.getOverlay() != null
                || !minecraft.mouseHandler.isMouseGrabbed()) {
            return;
        }
        arrange(minecraft);
        if (event.getButton() == attackButton(minecraft) && takesPress(minecraft)) {
            // The game does not hear of it either: whoever has a Stand out strikes and mines nothing themself with this button.
            event.setCanceled(true);
            InputConstants.Key button = InputConstants.Type.MOUSE.getOrCreate(event.getButton());
            begin(() -> minecraft.screen == null && SwordRow.isHeldDown(button));
        }
    }

    /** As the core has it: a Stand's blows are on the left button, wherever the player has their own. */
    private static int attackButton(Minecraft minecraft) {
        boolean swapped = minecraft.player != null && minecraft.player.hasEffect(ModStatusEffects.MISSHAPEN_ARMS);
        return swapped ? InputConstants.MOUSE_BUTTON_RIGHT : InputConstants.MOUSE_BUTTON_LEFT;
    }

    /** The game's own clicks, which the core takes for presses of the Stand's when no raw one came before: of a key on the keyboard. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        arrange(minecraft);
        if (!event.isAttack()) {
            return;
        }
        if (press == null && takesPress(minecraft)) {
            begin(event.getKeyMapping()::isDown);
        }
        if (press != null) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    private static void begin(BooleanSupplier isDown) {
        press = new Press(isDown, ClientGlobals.playerStandEntity.isManuallyControlled());
        ask(ATTACK.down(false, false));
    }

    /** Once a client tick, with a player in a world. */
    static void tick(Minecraft minecraft) {
        if (press == null) {
            return;
        }
        if (!press.isDown().getAsBoolean()) {
            press = null;
            ATTACK.forget();
            return;
        }
        StandEntity stand = standWithTheSword(minecraft);
        if (stand == null || stand.isManuallyControlled() != press.steered()) {
            // Whoever takes the Stand over, or lets go of it, presses anew for the next stroke.
            ATTACK.forget();
        }
        ask(ATTACK.stillDown());
    }

    private static void ask(@Nullable HolderAct act) {
        if (act != null) {
            HeldActs.press(act, () -> !ATTACK.isUp());
        }
    }

    static void forget() {
        press = null;
        ATTACK.forget();
        putBack();
    }

    /** For the core's skill bar, which shows the slash and the flurry where a press no longer reaches the Stand's moves. */
    static final class Claim implements HeldItemButtonClaims.Claim {
        private static final ResourceLocation SLASH = AnubisAddon.id("textures/gui/row/slash.png");
        private static final ResourceLocation FLURRY = AnubisAddon.id("textures/gui/row/flurry.png");

        @Override
        public boolean claims(@Nullable Player player, ItemStack held, HeldItemButtonClaims.Button button) {
            return !asksTheOthers && button == HeldItemButtonClaims.Button.LEFT && SwordStacks.isLent(held)
                    && takesPress(Minecraft.getInstance());
        }

        @Override
        public ResourceLocation picture(@Nullable Player player, ItemStack held, HeldItemButtonClaims.Button button, InputMethod inputMethod) {
            return inputMethod == InputMethod.HOLD ? FLURRY : SLASH;
        }
    }

    private static boolean takesPress(Minecraft minecraft) {
        return standWithTheSword(minecraft) != null && !InputHandler.getInstance().isVariationKeyHeld() && !isAnothers(minecraft.player);
    }

    /** What they hold beside the scabbard may want the button for itself, as a revolver does. */
    private static boolean isAnothers(LocalPlayer player) {
        asksTheOthers = true;
        try {
            return !HeldItemButtonClaims.claimingItem(player, HeldItemButtonClaims.Button.LEFT).isEmpty();
        } finally {
            asksTheOthers = false;
        }
    }

    /** The Stand of this player that would stroke now if its button were pressed, or null. */
    @Nullable
    private static StandEntity standWithTheSword(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        StandEntity stand = ClientGlobals.playerStandEntity;
        InputHandler input = InputHandler.getInstance();
        if (player == null || minecraft.level == null || minecraft.gameMode == null || stand == null || input == null
                || !player.isAlive() || player.isSpectator() || !StandHands.cutsLikeAHolder(stand)) {
            return null;
        }
        Held held = InputSetup.held(player);
        ClientControlScheme bar = input.getActiveControlScheme();
        return held.place() == Held.Place.LENT && !held.taken() && SwordHand.of(stand) != null
                && !InputHandler.inputsDisabled && bar != null && bar.powerClassCosmetic == PowerClass.STAND && bar.hotbarsEnabled
                && !ModStatusEffects.isStunned(player) && !TimeStopState.shouldFreezeClientEntity(player) ? stand : null;
    }

    // -- The Stand's own moves on the attack button ------------------------------------------------------------------------

    /** Before the bar is drawn, so that it shows what a press would do. A press itself is preceded by it as well. */
    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Pre event) {
        arrange(Minecraft.getInstance());
    }

    /** The page of the controls is to find them all. */
    @SubscribeEvent
    static void onScreen(ScreenEvent.Opening event) {
        putBack();
    }

    /**
     * The core looks up what a press brings among the binds of its button and falls back on the bare ones where the variation key has
     * none. So the variations of the attack button are left out while that key is to bring its bare moves, and the moves themselves stay
     * as they are, on other keys and while a button is down.
     */
    private static void arrange(Minecraft minecraft) {
        putBack();
        if (minecraft.screen != null || standWithTheSword(minecraft) == null) {
            return;
        }
        InputHandler input = InputHandler.getInstance();
        if (!input.isVariationKeyHeld() || BladeMouse.sneaks(minecraft)) {
            return;
        }
        MoveGroup controls = input.getActiveControlScheme().getCurGroup();
        arranged = new Arranged(controls, controls.binds);
        controls.binds = new ArrayList<>(controls.binds);
        controls.binds.removeIf(bind -> bind.attackOrUseButton && !bind.custom && bind.standShiftVariation
                && InputHandler.LMB.equals(bind.input.getKey()));
    }

    private static void putBack() {
        if (arranged != null) {
            arranged.controls().binds = arranged.all();
            arranged = null;
        }
    }
}
