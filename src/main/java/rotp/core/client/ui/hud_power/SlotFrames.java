package rotp.core.client.ui.hud_power;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.core.JojoMod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws the paper menus' slot frames of the R775 look ({@link SlotFrameAtlas}) and the cooldown veil over an icon there. */
public final class SlotFrames {
	public static final ResourceLocation TEXTURE = JojoMod.resLoc(SlotFrameAtlas.TEXTURE);
	/** The cooldown still to run, a veil over the icon from below that keeps it readable on the white page, its top row lit. */
	public static final int PAPER_VEIL = 0xA0141720;
	public static final int PAPER_VEIL_EDGE = 0xFF8FA0B5;

	private SlotFrames() {}

	public static void renderPaper(PoseStack pose, float x, float y, SlotFrameAtlas.Paper paper) {
		blit(pose, x, y, paper.u(), paper.v(), SlotFrameAtlas.PAPER_CELL, SlotFrameAtlas.PAPER_CELL);
	}

	public static void renderPaperOverlay(PoseStack pose, float x, float y, SlotFrameAtlas.PaperOverlay overlay) {
		blit(pose, x, y, overlay.u(), overlay.v(), SlotFrameAtlas.PAPER_CELL, SlotFrameAtlas.PAPER_CELL);
	}

	/** The paper padlock in the bottom-right corner of the paper slot at (x, y). */
	public static void renderPaperPadlock(PoseStack pose, float x, float y) {
		SlotFrameAtlas.Sprite padlock = SlotFrameAtlas.Sprite.PADLOCK_PAPER;
		blit(pose, x + PaperSlotRules.padlockX(), y + PaperSlotRules.padlockY(), padlock.u, padlock.v, padlock.width, padlock.height);
	}

	/** Over the 16 px icon of a paper slot at (iconX, iconY): the cooldown still to run, veiled from below. */
	public static void renderPaperCooldownVeil(GuiGraphics guiGraphics, float iconX, float iconY, float ratio) {
		int rows = SlotFrameAtlas.veilRows(ratio);
		if (rows <= 0) {
			return;
		}
		int x = Mth.floor(iconX);
		int bottom = Mth.floor(iconY) + SlotFrameAtlas.ICON;
		int top = bottom - rows;
		guiGraphics.fill(x, top, x + SlotFrameAtlas.ICON, bottom, PAPER_VEIL);
		guiGraphics.fill(x, top, x + SlotFrameAtlas.ICON, top + 1, PAPER_VEIL_EDGE);
	}

	private static void blit(PoseStack pose, float x, float y, int u, int v, int width, int height) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(pose, Minecraft.getInstance(), TEXTURE, x, y, width, height, 0,
				u, v, width, height, SlotFrameAtlas.TEXTURE_WIDTH, SlotFrameAtlas.TEXTURE_HEIGHT, BlitFloat.NO_TINT);
	}
}
