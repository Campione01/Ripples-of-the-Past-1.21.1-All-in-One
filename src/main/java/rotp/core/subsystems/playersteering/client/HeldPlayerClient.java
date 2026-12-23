package rotp.core.subsystems.playersteering.client;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering;
import rotp.core.api.control.PlayerSteering.Wish;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.playersteering.HeldPlayerState;
import rotp.core.subsystems.playersteering.OwnKeysPacket;
import rotp.core.subsystems.playersteering.SteeredSteps;
import rotp.core.subsystems.playersteering.SteeredSteps.Walk;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The player's own client while somebody else has their body: it turns and walks by the wish and says what they press. */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class HeldPlayerClient {
	/** The one looked at last; the server sends a new one with every wish. */
	@Nullable private static HeldPlayerState known;
	private static int wishAgeTicks;
	private static int keysTold;
	private static boolean attackIsDown;
	private static boolean attackWentDown;
	private static boolean handsWereTaken;

	private HeldPlayerClient() {}

	/** Whether the player's own blows, item use, hotbar and drops do nothing now. */
	public static boolean handsAreTaken() {
		Minecraft mc = Minecraft.getInstance();
		HeldPlayerState told = mc.player != null ? HeldPlayerState.of(mc.player) : null;
		return told != null && told.takesHandsNow();
	}

	/** Whether a mind alone moves the player's legs now: their walking keys do nothing. */
	public static boolean legsAreTaken() {
		Wish wish = wishNow();
		return wish != null && wish.walkShare() == 1.0F;
	}

	/** Null while nobody wants anything of the body, and while the player is busy or stopped in time. */
	@Nullable
	private static Wish wishNow() {
		Minecraft mc = Minecraft.getInstance();
		HeldPlayerState told = mc.player != null && mc.level != null ? HeldPlayerState.of(mc.player) : null;
		if (told == null || told.wish().isEmpty() || told.maxShare() < 1.0F && mc.screen != null
				|| TimeStopState.shouldFreezeClientEntity(mc.player)) {
			return null;
		}
		return told.wish().get();
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		HeldPlayerState told = player != null ? HeldPlayerState.of(player) : null;
		if (told == null) {
			known = null;
			handsWereTaken = false;
			return;
		}
		if (known == null) {
			keysTold = 0;
			attackIsDown = mc.options.keyAttack.isDown();
			attackWentDown = false;
		}
		if (told != known) {
			wishAgeTicks = 0;
		}
		else if (told.wish().isPresent() && ++wishAgeTicks >= PlayerSteering.WISH_TICKS) {
			told = told.withoutWish();
			player.setData(ModDataAttachmentTypes.HELD_PLAYER_STATE.get(), told);
		}
		known = told;
		boolean takesHands = told.takesHandsNow();
		if (takesHands) {
			if (!handsWereTaken) {
				emptyHands(mc, player);
			}
			dropClicks(mc.options);
		}
		handsWereTaken = takesHands;
	}

	/** As the server does with what it knows of: no screen hides from the player what happens to their body. */
	private static void emptyHands(Minecraft mc, LocalPlayer player) {
		if (mc.screen instanceof AbstractContainerScreen<?>) {
			player.closeContainer();
		}
		if (mc.gameMode != null) {
			mc.gameMode.stopDestroyBlock();
		}
	}

	private static void dropClicks(Options options) {
		for (KeyMapping slot : options.keyHotbarSlots) {
			drop(slot);
		}
		drop(options.keySwapOffhand);
		drop(options.keyDrop);
		drop(options.keyInventory);
		drop(options.keyPickItem);
	}

	private static void drop(KeyMapping key) {
		while (key.consumeClick()) {}
	}

	// before the others: what stops, slows or turns about a player's own steps does so with a mind's too
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void walkAlone(MovementInputUpdateEvent event) {
		if (event.getEntity() != Minecraft.getInstance().player || known == null) {
			return;
		}
		Input input = event.getInput();
		tellKeys(input);
		Wish wish = wishNow();
		if (wish != null && wish.walkShare() == 1.0F) {
			KeyMapping.set(Minecraft.getInstance().options.keySprint.getKey(), false);
			apply(event, SteeredSteps.walk(event.getEntity(), wish, known.avoidsWater(), ownWalk(event)));
		}
	}

	// after them: only what is left of the player's own steps is bent
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void walkBent(MovementInputUpdateEvent event) {
		if (event.getEntity() != Minecraft.getInstance().player || known == null) {
			return;
		}
		Wish wish = wishNow();
		if (wish != null && wish.walkShare() < 1.0F && wish.walkShare() > 0.0F) {
			Walk own = ownWalk(event);
			Walk walk = SteeredSteps.walk(event.getEntity(), wish, known.avoidsWater(), own);
			event.getInput().forwardImpulse = walk.forward();
			event.getInput().leftImpulse = walk.left();
		}
	}

	private static Walk ownWalk(MovementInputUpdateEvent event) {
		Input input = event.getInput();
		return new Walk(input.forwardImpulse, input.leftImpulse, input.jumping, input.shiftKeyDown, event.getEntity().isSprinting());
	}

	private static void apply(MovementInputUpdateEvent event, Walk walk) {
		Input input = event.getInput();
		input.forwardImpulse = walk.forward();
		input.leftImpulse = walk.left();
		input.up = walk.forward() > 0.0F;
		input.down = walk.forward() < 0.0F;
		input.left = walk.left() > 0.0F;
		input.right = walk.left() < 0.0F;
		input.jumping = walk.jump();
		input.shiftKeyDown = walk.sneak();
		event.getEntity().setSprinting(walk.sprint());
	}

	private static void tellKeys(Input input) {
		Minecraft mc = Minecraft.getInstance();
		boolean attack = mc.options.keyAttack.isDown();
		int keys = flag(input.up, OwnKeysPacket.FORWARD) | flag(input.down, OwnKeysPacket.BACK)
				| flag(input.left, OwnKeysPacket.LEFT) | flag(input.right, OwnKeysPacket.RIGHT)
				| flag(input.jumping, OwnKeysPacket.JUMP) | flag(input.shiftKeyDown, OwnKeysPacket.SNEAK)
				| flag(attack, OwnKeysPacket.ATTACK) | flag(mc.screen != null, OwnKeysPacket.SCREEN);
		boolean pressed = attackWentDown || attack && !attackIsDown;
		attackIsDown = attack;
		attackWentDown = false;
		if (keys != keysTold || pressed) {
			keysTold = keys;
			PacketDistributor.sendToServer(new OwnKeysPacket(keys | flag(pressed, OwnKeysPacket.PRESSED_ATTACK)));
		}
	}

	private static int flag(boolean isSet, int flag) {
		return isSet ? flag : 0;
	}

	@SubscribeEvent
	public static void turn(RenderFrameEvent.Pre event) {
		Wish wish = wishNow();
		if (wish != null && !Minecraft.getInstance().isPaused()) {
			SteeredSteps.turn(Minecraft.getInstance().player, wish, event.getPartialTick().getGameTimeDeltaTicks(),
					ClientUtil.partialTick(event.getPartialTick(), true));
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void shareTheMouse(CalculatePlayerTurnEvent event) {
		Wish wish = wishNow();
		if (wish != null && wish.lookShare() > 0.0F) {
			// MouseHandler.turnPlayer turns by the cube of (0.6 x sensitivity + 0.2)
			double base = event.getMouseSensitivity() * 0.6D + 0.2D;
			event.setMouseSensitivity((base * Math.cbrt(1.0D - wish.lookShare()) - 0.2D) / 0.6D);
		}
	}

	// after the keys of the powers, which stay the player's own
	@SubscribeEvent(priority = EventPriority.LOW)
	public static void refuseClick(InputEvent.InteractionKeyMappingTriggered event) {
		if (event.isAttack() && !attackIsDown) {
			attackWentDown = true;
		}
		if (handsAreTaken()) {
			event.setCanceled(true);
			event.setSwingHand(false);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void refuseScrolling(InputEvent.MouseScrollingEvent event) {
		if (handsAreTaken()) {
			event.setCanceled(true);
		}
	}
}
