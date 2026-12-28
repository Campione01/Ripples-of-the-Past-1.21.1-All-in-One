package rotp.core.subsystems.entity_puppetcontrol.client.stand;

import rotp.core.client.ClientGlobals;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_misc.VanillaGuiHelper;
import rotp.core.client.ui.hud_misc.VanillaHudSprites;
import rotp.core.mixin.entity_like_player.puppetcontrol.client.GuiAccessor;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

public class StandHudElements {
	public static StandHudElements instance;
	public static void init() {
		if (instance == null) {
			instance = new StandHudElements();
			NeoForge.EVENT_BUS.register(instance);
		}
	}
	
	@SubscribeEvent(priority = EventPriority.LOW)
	public void renderHudElements(RenderGuiLayerEvent.Pre event) {
		if (Minecraft.getInstance().options.hideGui) return;
		
		StandEntity stand = ClientGlobals.playerStandEntity;
		if (stand != null) {
			if (stand.isManuallyControlled()) {
				renderInManualControl(event, stand);
			}
			else {
				renderOutsideOfManualControl(event, stand);
			}
			renderAlways(event, stand);
		}
	}
	
	protected HealthHudTracker health = new HealthHudTracker();
	
	public static class HealthHudTracker {
		public long healthBlinkTime;
		public int lastHealth;
		public long lastHealthTime;
		public int displayHealth;
	}
	
	public void renderInManualControl(RenderGuiLayerEvent.Pre event, LivingEntity stand) {
		Minecraft mc = Minecraft.getInstance();
		ResourceLocation layerName = event.getName();
		GuiGraphics guiGraphics = event.getGuiGraphics();
		DeltaTracker deltaTracker = event.getPartialTick();
		GuiAccessor gui = (GuiAccessor) mc.gui;
		VanillaHudSprites.cacheSpritePaths(gui);
		if (layerName.equals(VanillaGuiLayers.PLAYER_HEALTH)) {
			if (mc.gameMode.canHurtPlayer()) {
				LivingEntity user = StandUtil.getStandUser(stand);
				VanillaGuiHelper.renderHealth(user, user, guiGraphics, gui, mc, health);
			}
		}
		else if (layerName.equals(VanillaGuiLayers.ARMOR_LEVEL)) {
			if (mc.gameMode.canHurtPlayer()) {
				VanillaGuiHelper.renderArmor(stand, guiGraphics, gui, mc);
			}
		}
		else if (layerName.equals(VanillaGuiLayers.FOOD_LEVEL)) {
			if (mc.gameMode.canHurtPlayer() && mc.player != null) {
				VanillaGuiHelper.renderFood(mc.player, guiGraphics, gui, mc);
			}
		}
		else if (layerName.equals(VanillaGuiLayers.AIR_LEVEL)) {
			if (mc.gameMode.canHurtPlayer() && mc.player != null) {
				VanillaGuiHelper.renderAir(mc.player, guiGraphics, gui, mc);
			}
		}
		else if (layerName.equals(VanillaGuiLayers.HOTBAR)) {
			int center = guiGraphics.guiWidth() / 2;
			int xLeft = center;
			int xRight = center;
			VanillaGuiHelper.renderLivingHeldItems(stand, guiGraphics, gui, deltaTracker, mc, xLeft, xRight, true);
		}
	}
	
	public void renderOutsideOfManualControl(RenderGuiLayerEvent.Pre event, LivingEntity stand) {
		Minecraft mc = Minecraft.getInstance();
		ResourceLocation layerName = event.getName();
		GuiGraphics guiGraphics = event.getGuiGraphics();
		DeltaTracker deltaTracker = event.getPartialTick();
		GuiAccessor gui = (GuiAccessor) mc.gui;
		VanillaHudSprites.cacheSpritePaths(gui);
		if (layerName.equals(VanillaGuiLayers.HOTBAR) && holdsItems(stand)) {
			// beside the hotbar on the main arm's side: the HUD layout moves the frames past the attack indicator and the leap
			HudBox box = CoreHudLayout.standHeldItems(HudLayout.frame());
			int xItemsCenter = box.centreX();
			try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.STAND_HELD_ITEMS, box)) {
				if (placement.shown()) {
					VanillaGuiHelper.renderLivingHeldItems(stand, guiGraphics, gui, deltaTracker, mc, xItemsCenter, xItemsCenter, false);
				}
			}
		}
	}

	private static boolean holdsItems(LivingEntity stand) {
		return !stand.getMainHandItem().isEmpty() || !stand.getOffhandItem().isEmpty();
	}

	/** Whether the Stand's held items show beside the hotbar: it holds something, and the user does not steer it. */
	public static boolean showsHeldItems() {
		StandEntity stand = ClientGlobals.playerStandEntity;
		return stand != null && !stand.isManuallyControlled() && holdsItems(stand) && !Minecraft.getInstance().options.hideGui;
	}

	/** The Stand's two frames, empty, for the layout editor. */
	public static void renderHeldItemsPreview(GuiGraphics guiGraphics, HudBox box) {
		VanillaHudSprites.cacheSpritePaths((GuiAccessor) Minecraft.getInstance().gui);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		guiGraphics.blitSprite(VanillaHudSprites.HOTBAR_OFFHAND_LEFT_SPRITE, box.x(), box.y(), 29, 24);
		guiGraphics.blitSprite(VanillaHudSprites.HOTBAR_OFFHAND_RIGHT_SPRITE, box.right() - 29, box.y(), 29, 24);
		RenderSystem.disableBlend();
	}

	/** The Stand's effect icons this frame: none while it is not out. */
	public static HudBox effectsBox(HudFrame frame) {
		StandEntity stand = ClientGlobals.playerStandEntity;
		if (stand == null) {
			return HudBox.EMPTY;
		}
		int[] icons = VanillaGuiHelper.statusEffectIcons(stand, Minecraft.getInstance());
		return CoreHudLayout.standEffects(frame.width(), icons[0], icons[1], Minecraft.getInstance().isDemo());
	}

	public static boolean showsEffects() {
		return !Minecraft.getInstance().options.hideGui && !effectsBox(HudLayout.frame()).isEmpty();
	}

	/** One empty effect frame in each of the Stand's rows, for the layout editor. */
	public static void renderEffectsPreview(GuiGraphics guiGraphics, HudFrame frame) {
		Minecraft mc = Minecraft.getInstance();
		VanillaHudSprites.cacheSpritePaths((GuiAccessor) mc.gui);
		HudBox box = CoreHudLayout.standEffects(frame.width(), 1, 1, mc.isDemo());
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		guiGraphics.blitSprite(VanillaHudSprites.EFFECT_BACKGROUND_SPRITE, box.x(), box.y(), 24, 24);
		guiGraphics.blitSprite(VanillaHudSprites.EFFECT_BACKGROUND_SPRITE, box.x(), box.y() + 26, 24, 24);
		RenderSystem.disableBlend();
	}
	
	public void renderAlways(RenderGuiLayerEvent.Pre event, LivingEntity stand) {
		Minecraft mc = Minecraft.getInstance();
		ResourceLocation layerName = event.getName();
		GuiGraphics guiGraphics = event.getGuiGraphics();
		GuiAccessor gui = (GuiAccessor) mc.gui;
		VanillaHudSprites.cacheSpritePaths(gui);
		if (layerName.equals(VanillaGuiLayers.EFFECTS)) {
			int color = 0xFFFFFFFF;
			StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
			StandSkin standSkin = StandSkinsLoader.getInstance().getSkin(standPower);
			if (standSkin != null) {
				color = standSkin.getColor();
			}
			
			try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.STAND_EFFECTS, effectsBox(HudLayout.frame()))) {
				if (placement.shown()) {
					VanillaGuiHelper.renderStatusEffects(stand, guiGraphics, gui, mc, color);
				}
			}
		}
	}
}
