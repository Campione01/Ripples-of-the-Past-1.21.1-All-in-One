package rotp.core.client.ui.hud_power;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The official 1.21.1 port's skill bar pieces (DrawHotbar and PowerHudControlsElement.renderCooldown at 47ca1ce1), the
 * classic look's: each slot cut from the row sprite of its row's length, a green slot and its selection from the green
 * sheet, and the cooldown's white fill rising over the icon by fractions of a pixel.
 */
public final class ClassicHotbar {
	public static final ResourceLocation SHEET = PowerHudControlsElement.HOTBARS_TEX;
	public static final ResourceLocation GREEN_SHEET = JojoMod.resLoc("textures/gui/overlay_hotbar_green.png");
	public static final int TEX_SIZE = 512;
	/** How far a row sprite reaches past its first and its last slot. */
	public static final int END = 15;
	/** How far a row sprite reaches above its slots, and its height. */
	public static final int TOP = 14;
	public static final int HEIGHT = 50;
	/** The selection, at the same place in both sheets, drawn 15 px left of and above its slot. */
	public static final int SELECTION_U = 450;
	public static final int SELECTION_V = 10;
	public static final int SELECTION_SIZE = 52;
	public static final int SELECTION_OFFSET = 15;
	public static final int COOLDOWN_FILL = 0x80FFFFFF;

	private ClassicHotbar() {}

	/** The piece of a row of {@code length} slots under slot {@code slot}: {x from the slot's x, u, v, width}. */
	public static int[] slotPiece(int length, int slot) {
		if (length <= 0 || slot < 0 || slot >= length) {
			throw new IllegalArgumentException("slot " + slot + " of " + length);
		}
		GuiIcon[] rows = PowerHudControlsElement.HOTBARS;
		int spriteSlots = Math.min(length, rows.length);
		GuiIcon row = rows[spriteSlots - 1];
		int u = Math.round(row.minU * TEX_SIZE);
		int v = Math.round(row.minV * TEX_SIZE);
		int x = 1;
		int width = PowerHudControlsElement.SLOT_WIDTH;
		if (slot == 0) {
			x -= END;
			width += END;
		}
		else {
			// the official cut a row longer than the longest sprite past that sprite's end; it repeats a middle slot here
			int spriteSlot = slot == length - 1 ? spriteSlots - 1 : Math.min(slot, spriteSlots - 2);
			u += END + spriteSlot * PowerHudControlsElement.SLOT_WIDTH;
		}
		if (slot == length - 1) {
			width += END;
		}
		return new int[] {x, u, v, width};
	}

	/** A row of {@code length} slots, the first at (x, y); {@code green}: the slots drawn from the green sheet, if any. */
	public static void drawRow(PoseStack pose, float x, float y, int length, @Nullable boolean[] green, int color) {
		Minecraft mc = Minecraft.getInstance();
		for (int slot = 0; slot < length; slot++) {
			int[] piece = slotPiece(length, slot);
			boolean fromGreen = green != null && slot < green.length && green[slot];
			BlitFloat.blit(pose, mc, fromGreen ? GREEN_SHEET : SHEET,
					x + slot * PowerHudControlsElement.SLOT_WIDTH + piece[0], y - TOP, piece[3], HEIGHT, 0,
					piece[1], piece[2], piece[3], HEIGHT, TEX_SIZE, TEX_SIZE, color);
		}
	}

	/** The selection round the slot at (x, y). */
	public static void drawSelection(PoseStack pose, boolean green, float x, float y, int color) {
		BlitFloat.blit(pose, Minecraft.getInstance(), green ? GREEN_SHEET : SHEET,
				x - SELECTION_OFFSET, y - SELECTION_OFFSET, SELECTION_SIZE, SELECTION_SIZE, 0,
				SELECTION_U, SELECTION_V, SELECTION_SIZE, SELECTION_SIZE, TEX_SIZE, TEX_SIZE, color);
	}

	/** The cooldown's fill over the icon of the slot at (x, y): {x, y, width, height}; none while no cooldown runs. */
	@Nullable
	public static float[] cooldownRect(float x, float y, float ratio) {
		float share = Mth.clamp(ratio, 0.0F, 1.0F);
		if (!(share > 0.0F)) {
			return null;
		}
		return new float[] {x + 3, y + 3 + 16 * (1 - share), 16, 16 * share};
	}

	public static void drawCooldown(GuiGraphics guiGraphics, float x, float y, float ratio) {
		float[] rect = cooldownRect(x, y, ratio);
		if (rect != null) {
			fillRect(guiGraphics, rect[0], rect[1], rect[2], rect[3], COOLDOWN_FILL);
		}
	}

	/**
	 * The official DrawRect.fillSingleRect, drawn at once where the official left it to the next flush, so that it keeps
	 * its place among the slot's layers.
	 */
	static void fillRect(GuiGraphics guiGraphics, float x, float y, float width, float height, int color) {
		Matrix4f matrix = guiGraphics.pose().last().pose();
		VertexConsumer consumer = guiGraphics.bufferSource().getBuffer(RenderType.guiOverlay());
		consumer.addVertex(matrix, x, y, 0).setColor(color);
		consumer.addVertex(matrix, x, y + height, 0).setColor(color);
		consumer.addVertex(matrix, x + width, y + height, 0).setColor(color);
		consumer.addVertex(matrix, x + width, y, 0).setColor(color);
		guiGraphics.flush();
	}
}
