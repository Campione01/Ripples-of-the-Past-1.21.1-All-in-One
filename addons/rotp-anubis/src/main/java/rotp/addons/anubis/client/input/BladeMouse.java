package rotp.addons.anubis.client.input;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.host.Hosts;
import rotp.core.api.client.render.HeldItemButtonClaims;
import rotp.core.client.ClientGlobals;
import rotp.core.client.input.InputHandler;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * The mouse follows the blade: with our own antique sword in the main hand the attack button strokes and the use button draws and
 * guards, whether the player's Stand is out or not. Sneak and the use button put it away, ahead of everything else. What stays the
 * Stand's while it is out: the attack button together with sneak, and both buttons together with the variation key. No other sword
 * is ever touched, and doors, chests, creatures and whatever the other hand can do come before the guard.
 * <p>
 * In a fit the attack button is nobody's: whoever presses it strikes along with the sword, and the core hears of that by itself.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class BladeMouse {
    private static final double NEAR_ENEMY_BLOCKS = 3.5;
    /** Half of a right angle and a little more on either side of where the player looks. */
    private static final double BEFORE_THE_PLAYER_COSINE = 0.6;

    /** What this press of the use button has asked for. The game asks again every few ticks while the button is down. */
    private enum Use { NOTHING, DRAW, SHEATHE }

    private static final AttackPress ATTACK = new AttackPress();
    private static final UseClick USE_CLICK = new UseClick();
    private static Use use = Use.NOTHING;

    private BladeMouse() {}

    /** Ahead of the core, which would take the press for the Stand. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onMouseButton(InputEvent.MouseButton.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getAction() != InputConstants.PRESS || minecraft.screen != null || minecraft.getOverlay() != null
                || !minecraft.mouseHandler.isMouseGrabbed()) {
            return;
        }
        InputConstants.Key button = InputConstants.Type.MOUSE.getOrCreate(event.getButton());
        if (minecraft.options.keyAttack.isActiveAndMatches(button) && takesPress(minecraft)) {
            event.setCanceled(true);
            // A cancelled press does not reach the game either, and the button has to count as down until it is up again.
            KeyMapping.set(button, true);
            if (attackDown(minecraft)) {
                minecraft.player.swing(InteractionHand.MAIN_HAND);
            }
        } else if (minecraft.options.keyUse.isActiveAndMatches(button) && putsAway(minecraft)) {
            // Nothing else is to come of this press, so the game need not hear of it.
            event.setCanceled(true);
            putAway(minecraft);
        }
    }

    /** The game's own clicks: of keys on the keyboard, of every tick in which a block is mined, and of a use button that is down. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameMode == null || minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (event.isAttack() && takesPress(minecraft)) {
            // The core takes a click without a raw press before it for one more press of the Stand's, so the mining is done here.
            boolean swings = ATTACK.isUp() ? attackDown(minecraft) : ATTACK.isOnBlock() && mine(minecraft);
            event.setSwingHand(swings);
            event.setCanceled(true);
        } else if (event.isUseItem()) {
            if (event.getHand() == InteractionHand.MAIN_HAND) {
                USE_CLICK.forget();
            }
            if (use == Use.NOTHING && !HeldActs.isDown(HolderAct.GUARD) && putsAway(minecraft)) {
                use = Use.SHEATHE;
                putAway(minecraft);
            }
            if (HeldActs.isDown(HolderAct.GUARD) || isAskedAgain(minecraft, event.getHand())) {
                // The blade this press has drawn has left the click alone, and the other hand is next: it is the guard's.
                onClickLeft(minecraft);
                event.setSwingHand(false);
                event.setCanceled(true);
            }
        }
    }

    /**
     * Comes only when neither a block nor a creature has taken the click. The item draws by itself, and sheathes by itself where
     * {@link #putsAway} leaves that to it: plain steel, and any blade of ours while the bar of another power is open.
     */
    @SubscribeEvent
    static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        Minecraft minecraft = Minecraft.getInstance();
        ItemStack sword = event.getItemStack();
        HostKind kind = Hosts.kindOf(sword);
        // A scabbard whose blade their Stand has holds nothing to draw, and the other hand is to have its turn.
        if (event.getEntity() != minecraft.player || event.getHand() != InteractionHand.MAIN_HAND
                || !kind.hasScabbard() || SwordStacks.isLent(sword)) {
            return;
        }
        // As the item will see it. A sheathed one comes out also when they sneak, or when the game has not yet heard that they no longer
        // do; and the key may be down a tick before the server knows of it.
        if (!kind.isBare(sword)) {
            use = Use.DRAW;
        } else if (event.getEntity().isSecondaryUseActive()) {
            use = Use.SHEATHE;
        } else if (hasMouse(minecraft) && InputSetup.held(minecraft.player).place() == Held.Place.OUT) {
            USE_CLICK.passTheBlade();
        }
    }

    /** The end of a click for which neither what the player looks at nor one of their hands had a use. */
    static void onClickLeft(Minecraft minecraft) {
        HolderAct asked = USE_CLICK.left();
        if (asked != null) {
            HeldActs.press(asked, minecraft.options.keyUse::isDown);
        }
    }

    /**
     * Whether this press has had what it asked for, and neither this hand nor what lies before them is to hear of it again. While they
     * sneak, the item would take a click on the blade it has drawn for the wish to put it away.
     */
    private static boolean isAskedAgain(Minecraft minecraft, InteractionHand turn) {
        return use == Use.SHEATHE || use == Use.DRAW && (minecraft.player.isSecondaryUseActive()
                || UseClick.endsAfterADraw(turn, minecraft.player.getMainHandItem()));
    }

    /** Once a client tick, with a player in a world. */
    static void tick(Minecraft minecraft) {
        USE_CLICK.forget();
        if (!minecraft.options.keyUse.isDown()) {
            use = Use.NOTHING;
        }
        if (!hasMouse(minecraft) || isTaken(minecraft)) {
            ATTACK.forget();
            return;
        }
        KeyMapping attack = minecraft.options.keyAttack;
        begin(attack.isDown() ? ATTACK.stillDown() : ATTACK.up(isSheathed(minecraft)), attack);
    }

    static void forget() {
        ATTACK.forget();
        USE_CLICK.forget();
        use = Use.NOTHING;
    }

    /** For the core's skill bar, which shows the sword where a press no longer reaches the Stand's move. */
    static boolean claims(ItemStack held, HeldItemButtonClaims.Button button) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return false;
        }
        if (button == HeldItemButtonClaims.Button.RIGHT && putsAway(minecraft)) {
            return player.getItemInHand(InputSetup.held(player).hand()) == held;
        }
        return player.getMainHandItem() == held && takesPress(minecraft);
    }

    // -- Whose the buttons are ---------------------------------------------------------------------------------------------

    private static boolean hasMouse(Minecraft minecraft) {
        return hasHands(minecraft) && InputSetup.held(minecraft.player).takesMouse();
    }

    /**
     * Whoever opens the bar of a power that is no Stand wants its buttons back, and so does whoever steers their Stand. Hands that
     * row or use something else strike with no sword.
     */
    private static boolean hasHands(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || minecraft.gameMode == null || !player.isAlive() || player.isSpectator()
                || minecraft.getCameraEntity() != player || player.isHandsBusy()
                || player.isUsingItem() && player.getUsedItemHand() == InteractionHand.OFF_HAND) {
            return false;
        }
        StandEntity stand = ClientGlobals.playerStandEntity;
        InputHandler input = InputHandler.getInstance();
        return (input == null || input.curPowerClassToggle != PowerClass.PLAYER_POWER)
                && (stand == null || !stand.isManuallyControlled())
                && !ModStatusEffects.isStunned(player) && !TimeStopState.shouldFreezeClientEntity(player);
    }

    private static boolean isTaken(Minecraft minecraft) {
        return minecraft.player != null && minecraft.level != null && InputSetup.held(minecraft.player).taken();
    }

    private static boolean takesPress(Minecraft minecraft) {
        if (isTaken(minecraft)) {
            return true;
        }
        return hasMouse(minecraft)
                && (ClientGlobals.playerStandEntity == null || !sneaks(minecraft) && !isVariationHeld(minecraft));
    }

    /** Whether a press of the use button now puts the blade away, whoever else would like to have it. */
    private static boolean putsAway(Minecraft minecraft) {
        return hasHands(minecraft) && sneaks(minecraft) && InputSetup.held(minecraft.player)
                .sheathesBySneaking(ClientGlobals.playerStandEntity != null, isVariationHeld(minecraft));
    }

    static boolean sneaks(Minecraft minecraft) {
        return minecraft.player.isSecondaryUseActive() || minecraft.options.keyShift.isDown();
    }

    /** A variation key that is the sneak key itself says nothing: then sneaking is what is meant. */
    private static boolean isVariationHeld(Minecraft minecraft) {
        InputHandler input = InputHandler.getInstance();
        return input != null && input.isVariationKeyHeld()
                && !input.vanillaKeybinds.variationKey.getKey().equals(minecraft.options.keyShift.getKey());
    }

    private static boolean isSheathed(Minecraft minecraft) {
        return InputSetup.held(minecraft.player).place() == Held.Place.SHEATHED;
    }

    // -- What they do ------------------------------------------------------------------------------------------------------

    private static void putAway(Minecraft minecraft) {
        HeldActs.press(HolderAct.SHEATHE, minecraft.options.keyUse::isDown);
    }

    /** Returns whether the arm swings as it does at a block. */
    private static boolean attackDown(Minecraft minecraft) {
        if (isTaken(minecraft)) {
            return false;
        }
        begin(ATTACK.down(meansTheBlock(minecraft), isSheathed(minecraft)), minecraft.options.keyAttack);
        return ATTACK.isOnBlock() && mine(minecraft);
    }

    private static void begin(@Nullable HolderAct act, KeyMapping button) {
        if (act != null) {
            HeldActs.press(act, button::isDown);
        }
    }

    private static boolean mine(Minecraft minecraft) {
        return minecraft.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
                && !minecraft.level.getBlockState(block.getBlockPos()).isAir()
                && minecraft.gameMode.continueDestroyBlock(block.getBlockPos(), block.getDirection());
    }

    /** Whether the press is for the block under the crosshair: one they could mine, and no enemy stands right before them. */
    private static boolean meansTheBlock(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (!(minecraft.hitResult instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        BlockPos at = block.getBlockPos();
        BlockState state = minecraft.level.getBlockState(at);
        return !state.isAir() && !player.blockActionRestricted(minecraft.level, at, minecraft.gameMode.getPlayerMode())
                && player.getMainHandItem().getItem().canAttackBlock(state, minecraft.level, at, player) && !enemyBefore(player);
    }

    private static boolean enemyBefore(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        return !player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(NEAR_ENEMY_BLOCKS),
                being -> being instanceof Enemy && being.isAlive()
                        && being.getBoundingBox().getCenter().subtract(eye).normalize().dot(look) > BEFORE_THE_PLAYER_COSINE
                        && player.hasLineOfSight(being)).isEmpty();
    }
}
