package rotp.core.mechanics.standarrow.client;

import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.hud_misc.VanillaHudSprites;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.standarrow.StandVirusActualEffect;
import rotp.core.mechanics.standarrow.StandVirusEffect;
import rotp.core.mixin.entity_like_player.puppetcontrol.client.GuiAccessor;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public class StandVirusClientHud {
	private static final int XP_BAR_WIDTH = 182;
	private static final int XP_BAR_HEIGHT = 5;
	private static final int XP_GREEN = 0x80FF20;
	private static final int ARROW_XP_GOLD = 0xFFD820;

	/** The experience levels the Stand Arrow took, while they show by the experience bar; else 0. */
	private static int arrowLevelsShown() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || player.isSpectator() || mc.options.hideGui || mc.gameMode == null
				|| !mc.gameMode.hasExperience() || player.jumpableVehicle() != null) {
			return 0;
		}
		StandVirusActualEffect effect = StandVirusEffect.getActualVirusEffect(player, false);
		return effect != null ? Math.max(effect.getXpLevelsTakenByArrow(), 0) : 0;
	}

	public static boolean isShown() {
		return arrowLevelsShown() > 0;
	}

	// in the experience bar's place when the HUD layout gives it the slot; moved, it draws even where another mod took the layer
	@SubscribeEvent(priority = EventPriority.HIGH, receiveCanceled = true)
	public static void renderStandVirusXp(RenderGuiLayerEvent.Pre event) {
		ResourceLocation layerName = event.getName();
		boolean bar = layerName.equals(VanillaGuiLayers.EXPERIENCE_BAR);
		if (!bar && !layerName.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) {
			return;
		}
		int standArrowLevels = arrowLevelsShown();
		if (standArrowLevels <= 0 || !HudLayout.shown(CoreHudLayout.STAND_VIRUS_XP)
				|| event.isCanceled() && !HudLayout.moved(CoreHudLayout.STAND_VIRUS_XP)) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		event.setCanceled(true);
		GuiGraphics guiGraphics = event.getGuiGraphics();
		try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.STAND_VIRUS_XP,
				CoreHudLayout.standVirusXp(HudLayout.frame()))) {
			if (!placement.shown()) {
				return;
			}
			if (bar) {
				renderExperienceBar(guiGraphics, mc.player, mc);
			}
			else {
				renderExperienceLevel(guiGraphics, mc.player, mc.font, standArrowLevels);
			}
		}
	}

	/** The experience bar and a level with the arrow's levels beside it, for the layout editor. */
	public static void renderPreview(GuiGraphics guiGraphics) {
		Minecraft mc = Minecraft.getInstance();
		VanillaHudSprites.cacheSpritePaths((GuiAccessor) mc.gui);
		int xPos = guiGraphics.guiWidth() / 2 - 91;
		int yPos = guiGraphics.guiHeight() - 32 + 3;
		guiGraphics.blitSprite(VanillaHudSprites.EXPERIENCE_BAR_BACKGROUND_SPRITE, xPos, yPos, XP_BAR_WIDTH, XP_BAR_HEIGHT);
		guiGraphics.blitSprite(VanillaHudSprites.EXPERIENCE_BAR_PROGRESS_SPRITE, XP_BAR_WIDTH, XP_BAR_HEIGHT, 0, 0,
				xPos, yPos, XP_BAR_WIDTH / 3, XP_BAR_HEIGHT);
		Font font = mc.font;
		String levels = "12 ";
		String arrow = "(3)";
		int x = (guiGraphics.guiWidth() - font.width(levels + arrow)) / 2;
		int y = guiGraphics.guiHeight() - 31 - 4;
		drawOutlinedString(guiGraphics, font, levels, x, y, XP_GREEN);
		drawOutlinedString(guiGraphics, font, arrow, x + font.width(levels), y, ARROW_XP_GOLD);
	}

	private static void renderExperienceBar(GuiGraphics guiGraphics, Player player, Minecraft mc) {
		int xpNeeded = player.getXpNeededForNextLevel();
		if (xpNeeded <= 0) {
			return;
		}

		GuiAccessor gui = (GuiAccessor) mc.gui;
		VanillaHudSprites.cacheSpritePaths(gui);
		int xPos = guiGraphics.guiWidth() / 2 - 91;
		int yPos = guiGraphics.guiHeight() - 32 + 3;
		int progress = Mth.clamp((int) (player.experienceProgress * 183.0F), 0, XP_BAR_WIDTH);

		RenderSystem.disableBlend();
		guiGraphics.blitSprite(VanillaHudSprites.EXPERIENCE_BAR_BACKGROUND_SPRITE, xPos, yPos, XP_BAR_WIDTH, XP_BAR_HEIGHT);
		if (progress > 0) {
			guiGraphics.blitSprite(VanillaHudSprites.EXPERIENCE_BAR_PROGRESS_SPRITE, XP_BAR_WIDTH, XP_BAR_HEIGHT, 0, 0, xPos, yPos, progress, XP_BAR_HEIGHT);
		}
		RenderSystem.enableBlend();
	}

	private static void renderExperienceLevel(GuiGraphics guiGraphics, Player player, Font font, int standArrowLevels) {
		String xpLevels = player.experienceLevel > 0 ? player.experienceLevel + " " : "";
		String arrowLevels = "(" + standArrowLevels + ")";

		int width = font.width(xpLevels + arrowLevels);
		int xpNumX = (guiGraphics.guiWidth() - width) / 2;
		int arrowXpNumX = xpNumX + font.width(xpLevels);
		int numberY = guiGraphics.guiHeight() - 31 - 4;

		drawOutlinedString(guiGraphics, font, xpLevels, xpNumX, numberY, XP_GREEN);
		drawOutlinedString(guiGraphics, font, arrowLevels, arrowXpNumX, numberY, ARROW_XP_GOLD);
	}

	private static void drawOutlinedString(GuiGraphics guiGraphics, Font font, String text, int x, int y, int color) {
		if (text.isEmpty()) {
			return;
		}
		guiGraphics.drawString(font, text, x + 1, y, 0, false);
		guiGraphics.drawString(font, text, x - 1, y, 0, false);
		guiGraphics.drawString(font, text, x, y + 1, 0, false);
		guiGraphics.drawString(font, text, x, y - 1, 0, false);
		guiGraphics.drawString(font, text, x, y, color, false);
	}
}
