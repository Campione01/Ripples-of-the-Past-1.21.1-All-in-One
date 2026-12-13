package rotp.core.client.ui.hud_layout;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Drawing for the layout editor: an element's frame, and a stand-in for an element with no sample of its own. */
public final class HudLayoutPreviews {
	private static final int STAND_IN_FILL = 0x80202020;
	private static final int STAND_IN_EDGE = 0xC0FFFFFF;

	private HudLayoutPreviews() {}

	/** A dark box with the element's name in it, scaled down to fit. */
	public static void namedBox(GuiGraphics graphics, HudBox box, Component name) {
		if (box.isEmpty()) {
			return;
		}
		graphics.fill(box.x(), box.y(), box.right(), box.bottom(), STAND_IN_FILL);
		outline(graphics, box, STAND_IN_EDGE);
		Font font = Minecraft.getInstance().font;
		FormattedCharSequence text = name.getVisualOrderText();
		int width = font.width(text);
		if (width <= 0 || box.w() < 6 || box.h() < 5) {
			return;
		}
		float scale = Math.min(1, Math.min((box.w() - 4) / (float) width, (box.h() - 2) / (float) font.lineHeight));
		if (scale <= 0.2F) {
			return;
		}
		graphics.pose().pushPose();
		graphics.pose().translate(box.x() + box.w() / 2.0F, box.y() + box.h() / 2.0F, 0);
		graphics.pose().scale(scale, scale, 1);
		graphics.drawString(font, text, -width / 2, -font.lineHeight / 2 + 1, 0xFFFFFFFF, true);
		graphics.pose().popPose();
	}

	/** A one-pixel frame just inside the box. */
	public static void outline(GuiGraphics graphics, HudBox box, int color) {
		if (box.isEmpty()) {
			return;
		}
		graphics.fill(box.x(), box.y(), box.right(), box.y() + 1, color);
		graphics.fill(box.x(), box.bottom() - 1, box.right(), box.bottom(), color);
		graphics.fill(box.x(), box.y() + 1, box.x() + 1, box.bottom() - 1, color);
		graphics.fill(box.right() - 1, box.y() + 1, box.right(), box.bottom() - 1, color);
	}

	/** A frame of dashes, 2 on and 2 off, just inside the box. */
	public static void dashed(GuiGraphics graphics, HudBox box, int color) {
		if (box.isEmpty()) {
			return;
		}
		for (int x = box.x(); x < box.right(); x += 4) {
			int end = Math.min(x + 2, box.right());
			graphics.fill(x, box.y(), end, box.y() + 1, color);
			graphics.fill(x, box.bottom() - 1, end, box.bottom(), color);
		}
		for (int y = box.y() + 1; y < box.bottom() - 1; y += 4) {
			int end = Math.min(y + 2, box.bottom() - 1);
			graphics.fill(box.x(), y, box.x() + 1, end, color);
			graphics.fill(box.right() - 1, y, box.right(), end, color);
		}
	}
}
