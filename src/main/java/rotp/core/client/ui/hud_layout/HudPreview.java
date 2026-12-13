package rotp.core.client.ui.hud_layout;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Draws an element with sample values at its default box, for the layout editor while the element itself is not shown.
 * It is called inside the element's placement, so it draws at default coordinates like the element does.
 */
@FunctionalInterface
public interface HudPreview {
	void render(GuiGraphics graphics, HudFrame frame, HudBox defaultBox);
}
