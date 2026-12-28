package rotp.core.client.ui.hud_power;

import javax.annotation.Nullable;

import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.ElementTransparency;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;

public class WindupAtCrosshair {
	public static final GuiIcon WINDUP_CROSSHAIR = new GuiIcon(JojoMod.resLoc("textures/gui/windup_crosshair.png"), 15, 15);
	public static final GuiIcon WINDUP_CROSSHAIR_FILLED = new GuiIcon(JojoMod.resLoc("textures/gui/windup_crosshair_filled.png"), 15, 15);

	private static final int MIN_CHARGE_MARK_COLOR = 0xD0FFFFFF;

	public static boolean _doRender = false;
	public static WindupIndicator _renderWindup = new WindupIndicator();
	public static boolean _filledAnim = false;

	public static final ElementTransparency crosshairFillTransparency = new ElementTransparency(8, 6) {
		private static final int FADE_IN_TICKS = 2;
		@Override
		public float getValue(float partialTick) {
			if (ticksMax - ticks <= FADE_IN_TICKS) {
				return (ticksMax - ticks + partialTick) / FADE_IN_TICKS;
			}
			return super.getValue(partialTick);
		}
	};

	public static void setRender(@Nullable WindupIndicator windup) {
		_doRender = windup != null;
		if (windup != null) {
			_renderWindup.copyFrom(windup);
		}
	}

	public static void renderCrosshair(GuiGraphics guiGraphics, DeltaTracker deltaTracker, Minecraft mc) {
		if (mc.options.hideGui || !mc.options.getCameraType().isFirstPerson() || mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
			return;
		}
		
		if (!_doRender || _renderWindup == null || _renderWindup.maxValue <= 0 || _renderWindup.value <= 0) {
			_filledAnim = false;
			return;
		}

		try (Placement placement = HudLayout.place(guiGraphics, CoreHudLayout.WINDUP, CoreHudLayout.windup(HudLayout.frame()))) {
			if (placement.shown()) {
				drawCharge(guiGraphics, deltaTracker, mc);
			}
		}
	}

	/** Whether a charge shows at the crosshair (this frame's, or the last one's before the HUD has set it). */
	public static boolean isShowing() {
		Minecraft mc = Minecraft.getInstance();
		return _doRender && _renderWindup != null && _renderWindup.maxValue > 0 && _renderWindup.value > 0
				&& !mc.options.hideGui && mc.options.getCameraType().isFirstPerson();
	}

	/** A charge two thirds full, for the layout editor. */
	public static void renderPreview(GuiGraphics guiGraphics) {
		Minecraft mc = Minecraft.getInstance();
		float width = WINDUP_CROSSHAIR.width;
		float height = WINDUP_CROSSHAIR.height;
		float x = (int) ((guiGraphics.guiWidth() - width) / 2);
		float y = (int) ((guiGraphics.guiHeight() - height) / 2);
		float fillHeight = WindupIndicator.fillHeight(0.66F, height);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(guiGraphics.pose(), mc, WINDUP_CROSSHAIR.file,
				x, y + height - fillHeight, width, fillHeight, 0,
				0, height - fillHeight, width, fillHeight, width, height, BlitFloat.NO_TINT);
		RenderSystem.disableBlend();
	}

	private static void drawCharge(GuiGraphics guiGraphics, DeltaTracker deltaTracker, Minecraft mc) {
		PoseStack poseStack = guiGraphics.pose();
		poseStack.pushPose();
		float width = WINDUP_CROSSHAIR.width;
		float height = WINDUP_CROSSHAIR.height;
		float x = (int) ((mc.getWindow().getGuiScaledWidth() - width) / 2);
		float y = (int) ((mc.getWindow().getGuiScaledHeight() - height) / 2);
		poseStack.translate(x + width / 2, y + height / 2, 0);
		x = -width / 2;
		y = -height / 2;

		float partialTick = ClientUtil.partialTick(deltaTracker, false);

		float heldActionRatio = Mth.clamp(((float) _renderWindup.value + partialTick) / _renderWindup.maxValue, 0, 1);
		if (heldActionRatio > 0) {
			if (heldActionRatio < 1) {
				_filledAnim = false;
			}
			else if (!_filledAnim) {
				_filledAnim = true;
				crosshairFillTransparency.reset();
			}

			float fillHeight = WindupIndicator.fillHeight(heldActionRatio, height);
			// under the minimum a release starts nothing: the white cross tinted red instead of the green fill
			boolean belowMinimum = _renderWindup.belowMinimum(heldActionRatio);
			BlitFloat.blit(guiGraphics.pose(), mc, belowMinimum ? WINDUP_CROSSHAIR_FILLED.file : WINDUP_CROSSHAIR.file,
					x, y + height - fillHeight, width, fillHeight, 0,
					0, height - fillHeight, width, fillHeight, width, height,
					belowMinimum ? WindupIndicator.BELOW_MINIMUM_TINT : BlitFloat.NO_TINT);
			// the minimum charge: two dashes beside the crosshair at the height the fill must reach for a release to work
			float markRatio = _renderWindup.markRatio();
			if (markRatio > 0 && heldActionRatio < 1) {
				int row = (int) (height - WindupIndicator.fillHeight(markRatio, height));
				poseStack.pushPose();
				poseStack.translate(x, y, 0);
				guiGraphics.fill(1, row, 3, row + 1, MIN_CHARGE_MARK_COLOR);
				guiGraphics.fill((int) width - 3, row, (int) width - 1, row + 1, MIN_CHARGE_MARK_COLOR);
				poseStack.popPose();
			}
		}

		if (crosshairFillTransparency.shouldRender()) {
			float alpha = crosshairFillTransparency.getAlpha(partialTick);
			alpha = Math.min(alpha, 1);
			if (alpha > 0) {
				RenderSystem.enableBlend();
				RenderSystem.defaultBlendFunc();
				float scale = 1 + alpha * 0.25f;
				poseStack.scale(scale, scale, 1);
				BlitFloat.blit(guiGraphics.pose(), mc, WINDUP_CROSSHAIR_FILLED.file,
						x, y, width, height, 0,
						ARGB.color(alpha, _renderWindup.flashRgb()));
			}
		}

		poseStack.popPose();
	}

}
