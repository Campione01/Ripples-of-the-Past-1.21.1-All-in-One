package rotp.core.api.client.hud;

import rotp.core.client.ui.hud_power.PowerHudControlsElement;
import rotp.core.client.ui.hud_power.SkillBarArt;
import rotp.core.client.ui.hud_power.SkillSprite;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor.ARGB32;

/**
 * The skill bar's frames in the R775 look, for an add-on's own row of slots. Client only, on the render thread; positions are
 * whole GUI units of the pose it is drawn in. The row is given by its upper left corner, slot {@code i} of it lies at
 * {@code rowX + i * SLOT_STEP}; the methods for one slot take that slot's corner. Draw the row first, then the icons, then
 * what lies over them, then the chosen frame, which reaches a pixel over its neighbours, and {@link #timeLeft} last, in that
 * frame's lower edge. {@code alpha} is 0 to 1.
 */
public final class SkillFrames {
	public static final int SLOT_STEP = SkillSprite.SLOT_STEP;
	public static final int ROW_HEIGHT = SkillSprite.SLOT_SIZE;
	public static final int ICON_OFFSET = SkillSprite.ICON_OFFSET;
	public static final int ICON_SIZE = SkillSprite.ICON_SIZE;

	/** STONE is the skill bar's own; PLATINUM is The World Over Heaven's, the same stone a step lighter. The inside is the same. */
	public enum Material { STONE, PLATINUM }

	private SkillFrames() {}

	/** How wide a row of {@code slots} slots is. */
	public static int rowWidth(int slots) {
		return SkillSprite.rowWidth(slots);
	}

	/** The connected row under {@code slots} slots; nothing for none. */
	public static void row(GuiGraphics guiGraphics, int rowX, int rowY, int slots, Material material, float alpha) {
		SkillBarArt.row(guiGraphics.pose(), rowX, rowY, slots, material, ARGB.white(alpha));
	}

	/** A 16 x 16 texture ({@code textures/....png}) in a slot, dim while it is locked; its padlock is {@link #padlock}. */
	public static void icon(GuiGraphics guiGraphics, ResourceLocation texture, int slotX, int slotY, boolean locked, float alpha) {
		int tint = ARGB.white(alpha);
		BlitFloat.blit(guiGraphics.pose(), Minecraft.getInstance(), texture, slotX + ICON_OFFSET, slotY + ICON_OFFSET, ICON_SIZE,
				ICON_SIZE, 0, locked ? ARGB32.multiply(tint, PowerHudControlsElement.LOCKED_ICON_TINT) : tint);
	}

	/** The champagne gold frame round the chosen slot. */
	public static void chosen(GuiGraphics guiGraphics, int slotX, int slotY, float alpha) {
		SkillBarArt.chosen(guiGraphics.pose(), slotX, slotY, false, ARGB.white(alpha));
	}

	/** The arrow beside a row that goes on past its left or its right end. */
	public static void arrow(GuiGraphics guiGraphics, int rowX, int rowY, int slots, boolean left, float alpha) {
		SkillBarArt.arrow(guiGraphics.pose(), rowX, rowY, slots, left, ARGB.white(alpha));
	}

	/** The padlock in a slot's lower right corner, over its icon. */
	public static void padlock(GuiGraphics guiGraphics, int slotX, int slotY, float alpha) {
		SkillBarArt.padlock(guiGraphics.pose(), slotX, slotY, ARGB.white(alpha));
	}

	/**
	 * What is left of a time, as a line of two pixels in the slot's lower edge that shrinks to the left; the last three tenths
	 * are red. Draw it after {@link #chosen}.
	 *
	 * @param share the share of the time still to run, 1 for all of it
	 */
	public static void timeLeft(GuiGraphics guiGraphics, int slotX, int slotY, float share, float alpha) {
		SkillBarArt.timeEdge(guiGraphics.pose(), slotX, slotY, share, ARGB.white(alpha));
	}
}
