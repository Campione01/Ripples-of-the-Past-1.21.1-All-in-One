package rotp.core.client.ui.screen_jojomenu;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * A vanilla button whose label is drawn smaller when it is wider than the button, down to {@link #MIN_SCALE}; what is still
 * too wide then scrolls as in a vanilla button. A scrolling label alone is cut at every moment a screenshot catches, and a
 * label in a language with long words never fits a button of a fixed width.
 */
public class FittedLabelButton extends Button {
	public static final float MIN_SCALE = 0.6F;

	public FittedLabelButton(int x, int y, int width, int height, Component message, OnPress onPress) {
		super(x, y, width, height, message, onPress, Button.DEFAULT_NARRATION);
	}

	@Override
	protected void renderScrollingString(GuiGraphics guiGraphics, Font font, int margin, int color) {
		int available = getWidth() - 2 * margin;
		int textWidth = font.width(getMessage());
		if (textWidth <= available) {
			super.renderScrollingString(guiGraphics, font, margin, color);
			return;
		}
		float scale = Math.max(MIN_SCALE, (float) available / textWidth);
		float centerX = getX() + getWidth() / 2.0F;
		float centerY = getY() + getHeight() / 2.0F;
		float halfWidth = available / scale / 2.0F;
		PoseStack pose = guiGraphics.pose();
		pose.pushPose();
		// scaled about the button's centre, so the label stays where a vanilla one is
		pose.translate(centerX, centerY, 0);
		pose.scale(scale, scale, 1);
		pose.translate(-centerX, -centerY, 0);
		PaperButton.renderScrollingString(guiGraphics, font, getMessage(), Math.round(centerX),
				(int) Math.floor(centerX - halfWidth), getY(), (int) Math.ceil(centerX + halfWidth), getY() + getHeight(), color, true);
		pose.popPose();
	}
}
