package rotp.core.client.ui.hud_power;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.core.JojoMod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Draws the R775 slot frames ({@link SlotFrameAtlas}) and the cooldown veil over an icon. */
public final class SlotFrames {
	public static final ResourceLocation TEXTURE = JojoMod.resLoc(SlotFrameAtlas.TEXTURE);
	/** The cooldown still to run, a dark veil over the icon from below that keeps it readable, its top row warm ash. */
	public static final int VEIL = 0xA80B0D12;
	public static final int VEIL_EDGE = 0xE6A89F92;
	/** The same on a paper slot: lighter, so that the icon still reads on the white page. */
	public static final int PAPER_VEIL = 0xA0141720;
	public static final int PAPER_VEIL_EDGE = 0xFF8FA0B5;

	private SlotFrames() {}

	/** A frame with its top-left corner at (x, y). */
	public static void renderFrame(PoseStack pose, float x, float y, SlotFrameAtlas.Frame frame, int tint) {
		blit(pose, x, y, frame.u, frame.v, frame.size, frame.size, tint);
	}

	/** A frame round a 16 px icon whose top-left corner is at (iconX, iconY). */
	public static void renderFrameAround(PoseStack pose, float iconX, float iconY, SlotFrameAtlas.Frame frame, int tint) {
		renderFrame(pose, iconX - frame.inset(), iconY - frame.inset(), frame, tint);
	}

	/**
	 * The skill bar's connected row under {@code slots} slots, the first of them at (x, y) as the bar places its slots, a
	 * divider inside the row's ink where two slots meet.
	 */
	public static void renderRow(PoseStack pose, float x, float y, int slots, int tint) {
		SlotFrameAtlas.Sprite row = SlotFrameAtlas.Sprite.ROW;
		for (int[] piece : SlotFrameAtlas.rowPieces(slots)) {
			blit(pose, x + piece[0], y, row.u + piece[1], row.v, piece[2], row.height, tint);
		}
		for (int divider : SlotFrameAtlas.rowDividers(slots)) {
			renderSprite(pose, x + divider, y + 1, SlotFrameAtlas.Sprite.ROW_DIVIDER, tint);
		}
	}

	public static void renderSprite(PoseStack pose, float x, float y, SlotFrameAtlas.Sprite sprite) {
		renderSprite(pose, x, y, sprite, BlitFloat.NO_TINT);
	}

	public static void renderSprite(PoseStack pose, float x, float y, SlotFrameAtlas.Sprite sprite, int tint) {
		blit(pose, x, y, sprite.u, sprite.v, sprite.width, sprite.height, tint);
	}

	/** A padlock in the bottom-right corner of the frame round a 16 px icon at (iconX, iconY). */
	public static void renderPadlock(PoseStack pose, float iconX, float iconY, SlotFrameAtlas.Frame frame, SlotFrameAtlas.Sprite padlock) {
		renderPadlock(pose, iconX, iconY, frame, padlock, BlitFloat.NO_TINT);
	}

	public static void renderPadlock(PoseStack pose, float iconX, float iconY, SlotFrameAtlas.Frame frame, SlotFrameAtlas.Sprite padlock,
			int tint) {
		float right = iconX - frame.inset() + frame.size;
		float bottom = iconY - frame.inset() + frame.size;
		renderSprite(pose, right - padlock.width, bottom - padlock.height, padlock, tint);
	}

	public static void renderPaper(PoseStack pose, float x, float y, SlotFrameAtlas.Paper paper) {
		blit(pose, x, y, paper.u(), paper.v(), SlotFrameAtlas.PAPER_CELL, SlotFrameAtlas.PAPER_CELL, BlitFloat.NO_TINT);
	}

	public static void renderPaperOverlay(PoseStack pose, float x, float y, SlotFrameAtlas.PaperOverlay overlay) {
		blit(pose, x, y, overlay.u(), overlay.v(), SlotFrameAtlas.PAPER_CELL, SlotFrameAtlas.PAPER_CELL, BlitFloat.NO_TINT);
	}

	/** The paper padlock in the bottom-right corner of the paper slot at (x, y). */
	public static void renderPaperPadlock(PoseStack pose, float x, float y) {
		renderSprite(pose, x + PaperSlotRules.padlockX(), y + PaperSlotRules.padlockY(), SlotFrameAtlas.Sprite.PADLOCK_PAPER);
	}

	/** Over a 16 px icon at (iconX, iconY): the cooldown still to run, veiled from below, the veil's top row lit. */
	public static void renderCooldownVeil(GuiGraphics guiGraphics, float iconX, float iconY, float ratio) {
		renderVeil(guiGraphics, iconX, iconY, ratio, VEIL, VEIL_EDGE);
	}

	/** The cooldown veil over the icon of a paper slot. */
	public static void renderPaperCooldownVeil(GuiGraphics guiGraphics, float iconX, float iconY, float ratio) {
		renderVeil(guiGraphics, iconX, iconY, ratio, PAPER_VEIL, PAPER_VEIL_EDGE);
	}

	private static void renderVeil(GuiGraphics guiGraphics, float iconX, float iconY, float ratio, int veil, int edge) {
		int rows = SlotFrameAtlas.veilRows(ratio);
		if (rows <= 0) {
			return;
		}
		int x = Mth.floor(iconX);
		int bottom = Mth.floor(iconY) + SlotFrameAtlas.ICON;
		int top = bottom - rows;
		guiGraphics.fill(x, top, x + SlotFrameAtlas.ICON, bottom, veil);
		guiGraphics.fill(x, top, x + SlotFrameAtlas.ICON, top + 1, edge);
	}

	private static void blit(PoseStack pose, float x, float y, int u, int v, int width, int height, int tint) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BlitFloat.blit(pose, Minecraft.getInstance(), TEXTURE, x, y, width, height, 0,
				u, v, width, height, SlotFrameAtlas.TEXTURE_WIDTH, SlotFrameAtlas.TEXTURE_HEIGHT, tint);
	}
}
