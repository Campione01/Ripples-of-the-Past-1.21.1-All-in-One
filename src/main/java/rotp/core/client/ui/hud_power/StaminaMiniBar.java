package rotp.core.client.ui.hud_power;

import rotp.core.client.ClientPowerCache;
import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.ElementTransparency;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Stamina still filling up with the Stand's own bar out of sight (the Stand recalled, another power's HUD open). In the
 * classic look the official port's: its icon at half size, and once full it stays 1.5 s and fades out in 0.5 s.
 */
public class StaminaMiniBar extends HudElement {
	private final ElementTransparency classicFade = new ElementTransparency();

	public StaminaMiniBar(String name, int x0, int y0) {
		super(name, x0, y0, Bars.HORIZONTAL_LENGTH_MINI, Bars.HORIZONTAL_WIDTH_MINI);
	}

	public static boolean shows(boolean usesStamina, boolean creative, boolean fullBarShown, float staminaRatio) {
		return usesStamina && !creative && !fullBarShown && staminaRatio < 1;
	}

	/**
	 * The classic look's: while the full bar shows or stamina is short of full, the fade starts over; the mini bar shows
	 * until it has run out.
	 */
	public static boolean showsClassic(boolean usesStamina, boolean creative, boolean fullBarShown, float staminaRatio,
			ElementTransparency fade) {
		if (!usesStamina || creative) {
			return false;
		}
		if (fullBarShown || staminaRatio < 1) {
			fade.reset();
		}
		return !fullBarShown && fade.shouldRender();
	}

	@Override
	protected void initText() {}

	@Override
	public boolean shouldRender() {
		if (hud.forContainerMenu.isTrue()) return false;
		StandPower standPower = ClientPowerCache.getPower(PowerClass.STAND);
		if (standPower == null) {
			return false;
		}
		boolean fullBarShown = hud.staminaBar.shouldRender();
		return UiLook.classic()
				? showsClassic(standPower.usesStamina(), standPower.isUserCreative(), fullBarShown, standPower.getStaminaRatio(), classicFade)
				: shows(standPower.usesStamina(), standPower.isUserCreative(), fullBarShown, standPower.getStaminaRatio());
	}

	@Override
	public HudBox occupiedBox() {
		return UiLook.classic() ? CoreHudLayout.classicMiniWithIcon(getX(), getY(), CoreHudLayout.INK_STAMINA) : super.occupiedBox();
	}

	@Override
	public void renderElement(GuiGraphics guiGraphics, DeltaTracker deltaTracker) {
		StandPower standPower = PowerHud.Stamina.drawnPower();
		if (standPower == null) {
			return;
		}
		float partialTick = ClientUtil.partialTick(deltaTracker, false);
		float staminaRatio = standPower.getStaminaRatio(partialTick);
		if (UiLook.classic()) {
			float alpha = Math.max((ResolveModeEffect.getResolveEffectLvl(Minecraft.getInstance().player) >= 0 ? 0.5F : 1)
					* classicFade.getAlpha(partialTick), ElementTransparency.MIN_ALPHA);
			renderClassic(guiGraphics.pose(), getX(), getY(), staminaRatio, alpha);
			return;
		}
		SteelBars.renderStyledMini(guiGraphics.pose(), getX(), getY(), staminaRatio, SteelBars.MINI_STAMINA);
	}

	private static void renderClassic(PoseStack poseStack, int x, int y, float staminaRatio, float alpha) {
		Bars.renderHorizontalBarMini(poseStack, x, y, staminaRatio, PowerHud.Stamina.BAR_HORIZONTAL_MINI_FILL, BlitFloat.NO_TINT, alpha);
		poseStack.pushPose();
		poseStack.translate(x - 6, y - 3, 0);
		poseStack.scale(0.5F, 0.5F, 1);
		PowerHud.Stamina.ICON.render(poseStack, 0, 0, ARGB.white(alpha));
		poseStack.popPose();
	}

	@Override
	protected void checkTooltip(double mouseX, double mouseY, DeltaTracker deltaTracker) {}
}
