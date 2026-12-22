package rotp.core.subsystems.entity_puppetcontrol.client.mob;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_misc.VanillaGuiHelper;
import rotp.core.client.ui.hud_misc.VanillaHudSprites;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.core.JojoMod;
import rotp.core.mixin.entity_like_player.puppetcontrol.client.GuiAccessor;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityController;
import rotp.core.subsystems.entity_puppetcontrol.client.ItemNameAboveHotbarTimer;
import rotp.core.subsystems.entity_puppetcontrol.client.stand.StandHudElements.HealthHudTracker;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobCommand;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobSteering.Keys;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;
import rotp.core.subsystems.entity_puppetcontrol.mob.WitchPotions;
import rotp.core.subsystems.entity_puppetcontrol.mob.WitchPotions.WitchPotionMode;
import rotp.core.util.functions.UtilFunctions;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

public class ClientMobController extends ClientEntityController {

	public ClientMobController(Entity entity) {
		super(entity);
	}


	@Override
	public void onSet() {
		NeoForge.EVENT_BUS.register(this);
		if (entityAsLiving instanceof Witch) {
			witchHotbar = new WitchStuff();
			witchHotbar.setInitialHotbarSlot(entityAsLiving);
		}
	}

	@Override
	public void onUnset() {
		NeoForge.EVENT_BUS.unregister(this);
		LeftOverKeys.takeNote(mc.options);
	}

	private Keys keys = Keys.NONE;
	private boolean forwardWasDown;
	private int ticksSinceForwardTap = DOUBLE_TAP_TICKS;
	/** Two taps of the forward key within this time make it run, as they do for one's own body. */
	private static final int DOUBLE_TAP_TICKS = 7;

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public void onInputUpdate(MovementInputUpdateEvent event) {
		keys = readKeys(event.getInput());
		SteeredMob steered = SteeredMob.of(entity);
		if (steered != null) {
			steered.drive(keys, SteeredMob.seenBlocks(mc.options.getEffectiveRenderDistance() * 16));
		}
		UtilFunctions.wrapYRotationAngles(entityAsLiving);
	}

	// the impulses would be those of the user's own body, slow while it crawls or sneaks
	private Keys readKeys(Input input) {
		float forward = (input.up ? 1.0F : 0.0F) - (input.down ? 1.0F : 0.0F);
		float left = (input.left ? 1.0F : 0.0F) - (input.right ? 1.0F : 0.0F);
		boolean tapped = input.up && !forwardWasDown;
		boolean doubleTap = tapped && ticksSinceForwardTap < DOUBLE_TAP_TICKS;
		ticksSinceForwardTap = tapped ? 0 : Math.min(ticksSinceForwardTap + 1, DOUBLE_TAP_TICKS);
		forwardWasDown = input.up;
		boolean sprint = forward > 0.0F && (keys.sprint() || doubleTap || mc.options.keySprint.isDown());
		return new Keys(forward, left, input.jumping, input.shiftKeyDown, sprint);
	}
	
	protected boolean lmbHeld;
	protected boolean rmbHeld;
	@Override
	public void tickPre() {
		if (mc.getConnection() == null) {
			setInstance(null);
			return;
		}
		boolean inPlay = mc.screen == null;
		boolean leftClicked = false;
		boolean rightClicked = false;
		if (inPlay) {
			if (witchHotbar != null) {
				witchHotbar.handleVanillaKeybinds(mc);
			}
			while (mc.options.keySwapOffhand.consumeClick()) {
				send(MobCommand.SWAP_HANDS);
			}
			while (mc.options.keyDrop.consumeClick()) {
				send(Screen.hasControlDown() ? MobCommand.TOSS_STACK : MobCommand.TOSS_ONE);
			}
			// a click shorter than a tick is over by now and still counts
			leftClicked = wasClicked(mc.options.keyAttack);
			rightClicked = wasClicked(mc.options.keyUse);
			wasClicked(mc.options.keyPickItem);
		}
		lmbHeld = sendButton(lmbHeld, inPlay && (leftClicked || mc.options.keyAttack.isDown()),
				MobCommand.PRESS_LEFT, MobCommand.RELEASE_LEFT);
		rmbHeld = sendButton(rmbHeld, inPlay && (rightClicked || mc.options.keyUse.isDown()),
				MobCommand.PRESS_RIGHT, MobCommand.RELEASE_RIGHT);
	}

	private static boolean wasClicked(KeyMapping key) {
		boolean clicked = false;
		while (key.consumeClick()) {
			clicked = true;
		}
		return clicked;
	}

	// a button held as a screen opens is let go
	private boolean sendButton(boolean wasHeld, boolean held, MobCommand press, MobCommand release) {
		if (held && !wasHeld) {
			PacketDistributor.sendToServer(new ClControlledMobCommandPacket(press, mc.hitResult));
		}
		else if (wasHeld && !held) {
			send(release);
		}
		return held;
	}

	private static void send(MobCommand command) {
		PacketDistributor.sendToServer(new ClControlledMobCommandPacket(command));
	}
	
	@SubscribeEvent
	public void cancelPlayerClickInput(InteractionKeyMappingTriggered event) {
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	/** About what a creature needs from one blow to the next. */
	private static final float OWN_BLOW_REST_TICKS = 20.0F;
	private int restTicks;
	private int restTicksLeft;

	/** The creature struck or shot: the crosshair shows how long it takes until it can again. */
	public void showRest(int ticks) {
		if (ticks > restTicksLeft) {
			restTicks = ticks;
			restTicksLeft = ticks;
		}
	}

	/** For the attack indicator at the crosshair, from 0 to 1: the steered creature's readiness, or else the player's own. */
	public static float readyShare(float playersOwn) {
		if (!(getInstance() instanceof ClientMobController controller)) {
			return playersOwn;
		}
		return controller.restTicksLeft > 0 ? 1.0F - (float) controller.restTicksLeft / controller.restTicks : 1.0F;
	}

	/** Likewise how long a rest is: the sign that somebody is in reach shows only for what strikes slowly. */
	public static float attackDelayTicks(float playersOwn) {
		return getInstance() instanceof ClientMobController ? OWN_BLOW_REST_TICKS : playersOwn;
	}

	@Override
	public void tick() {
		if (restTicksLeft > 0) {
			restTicksLeft--;
		}
		if (witchHotbar != null) {
			witchHotbar.itemName.tick(entityAsLiving.getMainHandItem(), mc);
		}
		SteeredMob steered = SteeredMob.of(entity);
		if (steered == null) {
			return;
		}
		if (entity.getVehicle() instanceof Boat boat) {
			steered.lookTo(steered.yRot() + Mth.wrapDegrees(boat.getYRot() - boat.yRotO), steered.xRot());
		}
		Mob body = steered.movingBody();
		steered.holdLook(body);
		PacketDistributor.sendToServer(new ClMobControlMovementPacket(body.getId(), body.position(),
				steered.xRot(), steered.yRot(), body.onGround(), keys));
	}
	
	@Override
	public boolean turn(double yRot, double xRot) {
		super.turn(yRot, xRot);
		SteeredMob steered = SteeredMob.of(entity);
		if (steered != null) {
			steered.lookTo(entity.getYRot(), entity.getXRot());
			steered.holdLook(steered.movingBody());
		}
		return true;
	}
	
	@SubscribeEvent
	public void onMouseScroll(InputEvent.MouseScrollingEvent event) {
		double scrollX = event.getScrollDeltaX();
		double scrollY = event.getScrollDeltaY();
		if (scrollX != 0 || scrollY != 0) {
			double scroll = scrollY == 0 ? -scrollX : scrollY;
			if (witchHotbar != null) {
				witchHotbar.onMouseScroll(scroll < 0);
			}
		}
		event.setCanceled(true);
	}
	

	@Override
	public boolean isBeingControlled(Entity entity) {
		return super.isBeingControlled(entity) || entity instanceof Mob && this.entity.getControlledVehicle() == entity;
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public void clearInput(MovementInputUpdateEvent event) {
		Input clientInput = event.getInput();
		clearInput(clientInput);
	}


	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public void removeHudElements(RenderGuiLayerEvent.Pre event) {
		ResourceLocation layerName = event.getName();
		if (layerName.equals(VanillaGuiLayers.EXPERIENCE_BAR) || layerName.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) {
			event.setCanceled(true);
		}
	}
	
	protected HealthHudTracker healthHudTracker = new HealthHudTracker();
	protected WitchStuff witchHotbar;

	/** Whether the user controls a witch, whose potions take the hotbar's place. */
	public static boolean showsWitchHotbar() {
		return getInstance() instanceof ClientMobController controller && controller.witchHotbar != null
				&& !Minecraft.getInstance().options.hideGui;
	}
	
	@SubscribeEvent(priority = EventPriority.LOW)
	public void renderHudElements(RenderGuiLayerEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui) return;
		
		ResourceLocation layerName = event.getName();
		GuiGraphics guiGraphics = event.getGuiGraphics();
		DeltaTracker deltaTracker = event.getPartialTick();
		GuiAccessor gui = (GuiAccessor) mc.gui;
		VanillaHudSprites.cacheSpritePaths(gui);
		if (layerName.equals(VanillaGuiLayers.PLAYER_HEALTH)) {
			VanillaGuiHelper.renderHealth(entityAsLiving, entityAsLiving, guiGraphics, gui, mc, healthHudTracker);
		}
		if (layerName.equals(VanillaGuiLayers.VEHICLE_HEALTH)) {
			VanillaGuiHelper.renderVehicleHealth(entityAsLiving, guiGraphics, gui, mc);
		}
		else if (layerName.equals(VanillaGuiLayers.ARMOR_LEVEL)) {
			VanillaGuiHelper.renderArmor(entityAsLiving, guiGraphics, gui, mc);
		}
		else if (layerName.equals(VanillaGuiLayers.AIR_LEVEL)) {
			VanillaGuiHelper.renderAir(entityAsLiving, guiGraphics, gui, mc);
		}
		else if (layerName.equals(VanillaGuiLayers.EFFECTS)) {
			VanillaGuiHelper.renderStatusEffects(entityAsLiving, guiGraphics, gui, mc, 0xFFFFFFFF);
		}
		else if (layerName.equals(VanillaGuiLayers.HOTBAR)) {
			int center = guiGraphics.guiWidth() / 2;
			if (witchHotbar != null) {
				try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.WITCH_HOTBAR,
						CoreHudLayout.witchHotbar(HudLayout.frame()))) {
					if (placement.shown()) {
						witchHotbar.renderHotbar(entityAsLiving, guiGraphics, deltaTracker, gui, mc, center);
					}
				}
			}
			else {
				int xLeft = center;
				int xRight = center;
				VanillaGuiHelper.renderLivingHeldItems(entityAsLiving, guiGraphics, gui, deltaTracker, mc, xLeft, xRight, true);
			}
		}
		else if (layerName.equals(VanillaGuiLayers.SELECTED_ITEM_NAME)) {
			if (witchHotbar != null) {
				witchHotbar.renderHotbarText(entityAsLiving, guiGraphics, deltaTracker, gui, mc);
			}
			event.setCanceled(true);
		}
	}
	
	
	public static class WitchStuff {
		@Nullable public Integer hotbarSlot;
		public WitchPotionMode witchPotionMode;
		public ItemNameAboveHotbarTimer itemName = new ItemNameAboveHotbarTimer();
		

		public void handleVanillaKeybinds(Minecraft mc) {
			for (int i = 0; i < 9; i++) {
				if (mc.options.keyHotbarSlots[i].consumeClick()) {
					onNumberKeyPressed(i);
				}
			}

			while (mc.options.keySwapOffhand.consumeClick()) {
				onFKeyPressed();
			}
		}
		
		
		public void onMouseScroll(boolean forward) {
			int potions = WitchPotions.of(witchPotionMode).size();
			if (hotbarSlot == null) {
				setSelectedSlot(forward ? 0 : potions - 1);
			}
			else {
				setSelectedSlot(((forward ? hotbarSlot + 1 : hotbarSlot - 1) + potions) % potions);
			}
		}

		public void onNumberKeyPressed(int slot) {
			setSelectedSlot(slot >= 0 && slot < WitchPotions.of(witchPotionMode).size() ? slot : null);
		}
		
		public void onFKeyPressed() {
			if (witchPotionMode == WitchPotionMode.DRINK) {
				setPotionMode(WitchPotionMode.SPLASH);
			}
			else {
				setPotionMode(WitchPotionMode.DRINK);
			}
		}
		
		public void setSelectedSlot(@Nullable Integer slot) {
			this.hotbarSlot = slot;
			PacketDistributor.sendToServer(new ClControlledMobCommandPacket(MobCommand.PICK_POTION,
					slot != null ? WitchPotions.slotNumber(witchPotionMode, slot) : WitchPotions.NO_POTION));
		}
		
		public void setPotionMode(WitchPotionMode mode) {
			this.witchPotionMode = mode;
			setSelectedSlot(null);
		}
		
		
		public static final GuiIcon MODE_DRINK = new GuiIcon(JojoMod.resLoc("textures/gui/sprites/witch_mode_drink.png"), 16, 16);
		public static final GuiIcon MODE_SPLASH = new GuiIcon(JojoMod.resLoc("textures/gui/sprites/witch_mode_splash.png"), 16, 16);
		public void renderHotbar(LivingEntity witch, GuiGraphics guiGraphics, DeltaTracker deltaTracker, GuiAccessor gui, Minecraft mc, int center) {
			int width = 182;
			int halfWidth = width / 2;
			RenderSystem.enableBlend();
			guiGraphics.pose().pushPose();
			guiGraphics.pose().translate(0.0F, 0.0F, -90.0F);
			guiGraphics.blitSprite(VanillaHudSprites.HOTBAR_SPRITE, center - 91, guiGraphics.guiHeight() - 22, width, 22);
			if (hotbarSlot != null) {
				guiGraphics.blitSprite(VanillaHudSprites.HOTBAR_SELECTION_SPRITE, center - 91 - 1 + hotbarSlot * 20, guiGraphics.guiHeight() - 22 - 1, 24, 23);
			}
			
			guiGraphics.blitSprite(VanillaHudSprites.HOTBAR_OFFHAND_LEFT_SPRITE, center - halfWidth - 29, guiGraphics.guiHeight() - 23, 29, 24);

			guiGraphics.pose().popPose();
			RenderSystem.disableBlend();
			int seed = 1;

			List<ItemStack> potions = WitchPotions.of(witchPotionMode);
			int y = guiGraphics.guiHeight() - 16 - 3;
			for (int i = 0; i < potions.size(); i++) {
				int x = center - halfWidth + 1 + i * 20 + 2;
				VanillaGuiHelper.renderSlot(guiGraphics, x, y, deltaTracker, witch, potions.get(i), mc, seed++);
			}

			GuiIcon modeSwitcherSprite = switch (witchPotionMode) {
				case SPLASH -> MODE_DRINK;
				case DRINK -> MODE_SPLASH;
			};
			RenderSystem.enableBlend();
			modeSwitcherSprite.render(guiGraphics.pose(), center - halfWidth - 26, y);
		}

		public void renderHotbarText(LivingEntity witch, GuiGraphics guiGraphics, DeltaTracker deltaTracker, GuiAccessor gui, Minecraft mc) {
			itemName.renderSelectedItemName(guiGraphics, mc);
			
			Component keyName = modeKeyName(mc);
			if (keyName != null) {
				try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.WITCH_HOTBAR,
						CoreHudLayout.witchHotbar(HudLayout.frame()))) {
					if (placement.shown()) {
						renderModeKey(guiGraphics, mc, keyName);
					}
				}
			}
		}

		@Nullable
		private static Component modeKeyName(Minecraft mc) {
			InputConstants.Key key = mc.options.keySwapOffhand.getKey();
			return key != null && !key.equals(InputConstants.UNKNOWN) ? key.getDisplayName() : null;
		}

		private static void renderModeKey(GuiGraphics guiGraphics, Minecraft mc, Component keyName) {
			int modeSwitcherX = guiGraphics.guiWidth() / 2 - 109;
			int modeSwitcherY = guiGraphics.guiHeight() - 33;
			guiGraphics.drawCenteredString(mc.font, keyName, modeSwitcherX, modeSwitcherY, BlitFloat.NO_TINT);
		}

		/** The bar, empty, with its offhand frame and the mode key's label, for the layout editor. */
		public static void renderPreview(GuiGraphics guiGraphics, Minecraft mc) {
			VanillaHudSprites.cacheSpritePaths((GuiAccessor) mc.gui);
			int center = guiGraphics.guiWidth() / 2;
			RenderSystem.enableBlend();
			guiGraphics.blitSprite(VanillaHudSprites.HOTBAR_SPRITE, center - 91, guiGraphics.guiHeight() - 22, 182, 22);
			guiGraphics.blitSprite(VanillaHudSprites.HOTBAR_OFFHAND_LEFT_SPRITE, center - 91 - 29, guiGraphics.guiHeight() - 23, 29, 24);
			MODE_DRINK.render(guiGraphics.pose(), center - 91 - 26, guiGraphics.guiHeight() - 16 - 3);
			RenderSystem.disableBlend();
			Component keyName = modeKeyName(mc);
			if (keyName != null) {
				renderModeKey(guiGraphics, mc, keyName);
			}
		}

		public void setInitialHotbarSlot(LivingEntity witch) {
			ItemStack heldItem = witch.getMainHandItem();
			// a witch holding no drinking potion starts on the splash ones, whether or not her bar is drawn
			witchPotionMode = heldItem.is(Items.POTION) ? WitchPotionMode.DRINK : WitchPotionMode.SPLASH;
			if (!heldItem.isEmpty()) {
				List<ItemStack> potions = WitchPotions.of(witchPotionMode);
				for (int i = 0; i < potions.size(); i++) {
					if (ItemStack.matches(potions.get(i), heldItem)) {
						hotbarSlot = i;
						break;
					}
				}
			}
		}
		
	}

}
