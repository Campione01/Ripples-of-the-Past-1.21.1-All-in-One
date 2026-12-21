package rotp.core.client.ui.hud_misc;

import javax.annotation.Nullable;

import rotp.core.client.ClientGlobals;
import rotp.core.client.ClientPowerCache;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;
import rotp.core.powersystem.standpower.type.StandTypePersistentData.StandExpSummary;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * The standExpBar client setting: with the Stand out, the experience bar's place shows how far the Stand has developed
 * (the skills screen's total, tinted with the skin's colour) and its number the exp there is to spend.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class StandExpBar {
	public static final int WIDTH = 152;
	public static final int HEIGHT = 5;
	private static final ResourceLocation BACKGROUND = JojoMod.resLoc("textures/hud/bars/stand_exp_bar_background.png");
	private static final ResourceLocation PROGRESS = JojoMod.resLoc("textures/hud/bars/stand_exp_bar_progress.png");

	private StandExpBar() {}

	/** A Stand with no exp to earn leaves the vanilla bar, and so does a mode or a vehicle that shows no experience bar. */
	public static boolean replacesVanillaBar(boolean setting, boolean standOut, boolean experienceBarVisible, int totalExp) {
		return setting && standOut && experienceBarVisible && totalExp > 0;
	}

	public static int filledPixels(int spentExp, int exp, int totalExp) {
		if (totalExp <= 0) {
			return 0;
		}
		long developed = (long) spentExp + Math.max(Math.min(exp, totalExp - spentExp), 0);
		return (int) Math.max(Math.min(developed * WIDTH / totalExp, WIDTH), 0);
	}

	/** What the bar shows this frame: the fill, the number and the skin's colour; null while it leaves the vanilla bar. */
	private record Shown(int filled, Component number, int color) {}

	@Nullable
	private static Shown shown() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gameMode == null || mc.options.hideGui
				|| !ClientModSettings.getSettingsReadOnly().standExpBar) {
			return null;
		}
		StandPower power = ClientPowerCache.getPower(PowerClass.STAND);
		StandTypePersistentData data = power != null && power.hasPower() ? power.getCurTypeData() : null;
		if (data == null) {
			return null;
		}
		StandExpSummary summary = data.expSummary(power);
		int spent = summary.spent;
		int total = summary.total;
		boolean experienceBarVisible = mc.player.jumpableVehicle() == null && mc.gameMode.hasExperience();
		if (!replacesVanillaBar(true, isStandOut(power), experienceBarVisible, total)) {
			return null;
		}
		StandSkin skin = StandSkinsLoader.getCurSkin();
		int color = skin != null ? skin.getColor() : BlitFloat.NO_TINT;
		int left = total - spent;
		Component number = data.getExp() < left ? Component.literal(String.valueOf(data.getExp()))
				: Component.translatable("jojo_ripples.stand_exp.max");
		return new Shown(filledPixels(spent, data.getExp(), total), number, color);
	}

	/** Whether the bar takes the experience bar's place this frame (the HUD layout's XP slot decides if it shows). */
	public static boolean isShown() {
		return shown() != null;
	}

	// it takes the slot when the HUD layout gives it the slot; a moved bar draws even where another mod took the layer
	@SubscribeEvent(receiveCanceled = true)
	public static void replaceExperienceBar(RenderGuiLayerEvent.Pre event) {
		ResourceLocation layer = event.getName();
		boolean bar = layer.equals(VanillaGuiLayers.EXPERIENCE_BAR);
		if (!bar && !layer.equals(VanillaGuiLayers.EXPERIENCE_LEVEL)) {
			return;
		}
		Shown shown = shown();
		if (shown == null || !HudLayout.shown(CoreHudLayout.STAND_EXP)
				|| event.isCanceled() && !HudLayout.moved(CoreHudLayout.STAND_EXP)) {
			return;
		}
		event.setCanceled(true);
		GuiGraphics guiGraphics = event.getGuiGraphics();
		Minecraft mc = Minecraft.getInstance();
		try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.STAND_EXP, CoreHudLayout.standExp(HudLayout.frame()))) {
			if (!placement.shown()) {
				return;
			}
			if (bar) {
				renderBar(guiGraphics, mc, shown.filled(), shown.color());
			}
			else {
				renderNumber(guiGraphics, mc.font, shown.number(), shown.color());
			}
		}
	}

	/** The bar three fifths developed with a number over it, for the layout editor. */
	public static void renderPreview(GuiGraphics guiGraphics) {
		Minecraft mc = Minecraft.getInstance();
		StandSkin skin = StandSkinsLoader.getCurSkin();
		int color = skin != null ? skin.getColor() : BlitFloat.NO_TINT;
		renderBar(guiGraphics, mc, WIDTH * 3 / 5, color);
		renderNumber(guiGraphics, mc.font, Component.literal("3"), color);
	}

	private static boolean isStandOut(StandPower power) {
		if (!power.isSummoned() || ClientGlobals.isPlayerStandFullBodyUnsummoning()) {
			return false;
		}
		StandEntity stand = power.getSummonedStandEntity();
		return stand == null || !stand.isArmsOnlyMode();
	}

	private static void renderBar(GuiGraphics guiGraphics, Minecraft mc, int filled, int color) {
		int x = guiGraphics.guiWidth() / 2 - WIDTH / 2;
		int y = guiGraphics.guiHeight() - 29;
		if (!UiLook.classic()) {
			LongGauge.render(guiGraphics, mc, LongGauge.STAND_EXP, x, y, filled, color);
			return;
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(guiGraphics.pose(), mc, BACKGROUND, x, y, WIDTH, HEIGHT, 0, BlitFloat.NO_TINT);
		if (filled > 0) {
			BlitFloat.blit(guiGraphics.pose(), mc, PROGRESS, x, y, filled, HEIGHT, 0,
					0, 0, filled, HEIGHT, WIDTH, HEIGHT, color);
		}
	}

	private static void renderNumber(GuiGraphics guiGraphics, Font font, Component number, int color) {
		int x = (guiGraphics.guiWidth() - font.width(number)) / 2;
		int y = guiGraphics.guiHeight() - 35;
		guiGraphics.drawString(font, number, x + 1, y, 0, false);
		guiGraphics.drawString(font, number, x - 1, y, 0, false);
		guiGraphics.drawString(font, number, x, y + 1, 0, false);
		guiGraphics.drawString(font, number, x, y - 1, 0, false);
		guiGraphics.drawString(font, number, x, y, color, false);
	}
}
