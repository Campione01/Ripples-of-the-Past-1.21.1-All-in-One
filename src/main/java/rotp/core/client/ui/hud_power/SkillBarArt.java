package rotp.core.client.ui.hud_power;

import rotp.core.api.client.hud.SkillFrames;
import rotp.core.client.ui.utils.GuiSprites;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.Util;
import net.minecraft.util.FastColor.ARGB32;

/** Draws the skill bar's pieces ({@link SkillSprite}) at a slot's corner; add-ons use {@link SkillFrames}. Tints are ARGB. */
public final class SkillBarArt {
	/** The last of the time breathes between two steps, the lower one this grey in its tint. */
	private static final int BREATH_STEP_MILLIS = 500;
	private static final int BREATH_LOW = 0xFFC4C4C4;

	private SkillBarArt() {}

	public static void draw(PoseStack pose, SkillSprite sprite, float x, float y, int tint) {
		GuiSprites.draw(pose, sprite.id, x, y, sprite.width, sprite.height, tint);
	}

	public static void row(PoseStack pose, float x, float y, int slots, SkillFrames.Material material, int tint) {
		if (slots <= 0) {
			return;
		}
		boolean platinum = material == SkillFrames.Material.PLATINUM;
		SkillSprite strip = platinum ? SkillSprite.ROW_PLATINUM : SkillSprite.ROW_STONE;
		SkillSprite end = platinum ? SkillSprite.ROW_PLATINUM_END : SkillSprite.ROW_STONE_END;
		for (int[] piece : SkillSprite.rowPieces(slots)) {
			part(pose, strip, piece[1], x + piece[0], y, piece[2], tint);
		}
		draw(pose, end, x + SkillSprite.rowWidth(slots) - end.width, y, tint);
	}

	public static void chosen(PoseStack pose, float x, float y, int tint) {
		draw(pose, SkillSprite.CHOSEN, x + SkillSprite.CHOSEN_OFFSET, y + SkillSprite.CHOSEN_OFFSET, tint);
	}

	/** What a chosen slot does, over its gold frame ({@link SkillBarFrames#overChosen}). */
	public static void overChosen(PoseStack pose, float x, float y, SkillSprite sprite, int tint) {
		boolean lamp = sprite.height == SkillSprite.LAMP_ACTIVE.height;
		draw(pose, sprite, lamp ? x + SkillSprite.LAMP_X : x, lamp ? y + SkillSprite.EDGE_Y : y, tint);
	}

	public static void padlock(PoseStack pose, float x, float y, int tint) {
		draw(pose, SkillSprite.PADLOCK, x + SkillSprite.PADLOCK_X, y + SkillSprite.PADLOCK_Y, tint);
	}

	public static void arrow(PoseStack pose, int rowX, int rowY, int slots, boolean left, int tint) {
		draw(pose, left ? SkillSprite.ARROW_LEFT : SkillSprite.ARROW_RIGHT, SkillSprite.arrowX(rowX, slots, left),
				rowY + SkillSprite.ARROW_Y, tint);
	}

	/** A cooldown in the lower edge, light from the left as it runs out; {@code ratio}: the share still to run. */
	public static void cooldownEdge(PoseStack pose, float x, float y, float ratio, int tint) {
		int ready = SkillSprite.edgeColumns(1 - ratio);
		edge(pose, x, y, SkillSprite.COOLDOWN_READY, SkillSprite.COOLDOWN_REST, ready, tint);
		if (ready > 0 && ready < SkillSprite.COOLDOWN_READY.width) {
			draw(pose, SkillSprite.COOLDOWN_HEAD, x + SkillSprite.EDGE_X + ready - 1, y + SkillSprite.EDGE_Y, tint);
		}
	}

	/** What is left of a time in the lower edge, its line shrinking to the left; the last of it in red with lit corners. */
	public static void timeEdge(PoseStack pose, float x, float y, float share, int tint) {
		boolean low = share <= SkillSprite.LOW_TIME_SHARE;
		int breath = low && Util.getMillis() / BREATH_STEP_MILLIS % 2 == 1 ? ARGB32.multiply(tint, BREATH_LOW) : tint;
		edge(pose, x, y, low ? SkillSprite.TIME_LEFT_LOW : SkillSprite.TIME_LEFT, SkillSprite.TIME_REST,
				SkillSprite.edgeColumns(share), breath);
		if (low) {
			draw(pose, SkillSprite.TIME_LOW_CORNERS, x, y, breath);
		}
	}

	private static void edge(PoseStack pose, float x, float y, SkillSprite full, SkillSprite rest, int columns, int tint) {
		part(pose, full, 0, x + SkillSprite.EDGE_X, y + SkillSprite.EDGE_Y, columns, tint);
		part(pose, rest, columns, x + SkillSprite.EDGE_X + columns, y + SkillSprite.EDGE_Y, rest.width - columns, tint);
	}

	private static void part(PoseStack pose, SkillSprite sprite, int u, float x, float y, int width, int tint) {
		GuiSprites.drawPart(pose, sprite.id, sprite.width, sprite.height, u, 0, x, y, width, sprite.height, tint);
	}
}
