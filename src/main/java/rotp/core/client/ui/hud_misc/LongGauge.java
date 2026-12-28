package rotp.core.client.ui.hud_misc;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * The R775 look's gauges in the experience bar's place (the Stand exp, the soul's time left, a puppet's), 152 x 5 in ten cells.
 * One file holds the empty gauge (rows 0-4) and its fill (rows 5-9), which keeps off the outline so a tint leaves the
 * frame alone.
 */
public final class LongGauge {
	public static final int WIDTH = 152;
	public static final int HEIGHT = 5;
	public static final int TEXTURE_HEIGHT = 2 * HEIGHT;
	public static final int V_FILL = HEIGHT;
	public static final ResourceLocation STAND_EXP = JojoMod.resLoc("textures/hud/v1/gauges/stand_exp.png");
	public static final ResourceLocation SOUL = JojoMod.resLoc("textures/hud/v1/gauges/soul.png");
	public static final ResourceLocation PUPPET_GRIP = JojoMod.resLoc("textures/hud/v1/gauges/puppet_grip.png");

	private LongGauge() {}

	/** {@code filled} pixels of the fill from the left, tinted with {@code fillTint}; the empty gauge untinted. */
	public static void render(GuiGraphics guiGraphics, Minecraft mc, ResourceLocation texture, int x, int y, int filled,
			int fillTint) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(guiGraphics.pose(), mc, texture, x, y, WIDTH, HEIGHT, 0,
				0, 0, WIDTH, HEIGHT, WIDTH, TEXTURE_HEIGHT, BlitFloat.NO_TINT);
		int shown = Math.min(filled, WIDTH);
		if (shown > 0) {
			BlitFloat.blit(guiGraphics.pose(), mc, texture, x, y, shown, HEIGHT, 0,
					0, V_FILL, shown, HEIGHT, WIDTH, TEXTURE_HEIGHT, fillTint);
		}
		RenderSystem.disableBlend();
	}
}
