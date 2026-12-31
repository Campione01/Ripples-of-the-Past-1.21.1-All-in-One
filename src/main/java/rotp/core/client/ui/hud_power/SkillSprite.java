package rotp.core.client.ui.hud_power;

import java.util.ArrayList;
import java.util.List;

import rotp.core.core.JojoMod;

import net.minecraft.resources.ResourceLocation;

/**
 * The skill bar's pieces in the R775 look, each a sprite of the GUI atlas in {@code skillbar/}, with their sizes, and where
 * they lie on a slot. A slot is 22 x 22 at its corner, its neighbour's corner 20 further, its icon at (+3, +3). No piece but
 * the padlock and the arrow's ink touches the 16 x 16 inside of a slot: that is the official hotbar's, pixel for pixel (owner 12-22). Kept free
 * of client classes for the tests.
 */
public enum SkillSprite {
	/** The longest official row without its right rail: every shorter row is the left part of it, its grain included. */
	ROW_STONE("row_stone", 379, 22), ROW_STONE_END("row_stone_end", 3, 22),
	ROW_PLATINUM("row_platinum", 379, 22), ROW_PLATINUM_END("row_platinum_end", 3, 22),
	/** Over the chosen slot and a pixel past it on every side. */
	CHOSEN("chosen", 24, 24), CHOSEN_PRESSED("chosen_pressed", 24, 24),
	PRESSED("pressed", 22, 22), HELD("held", 22, 22), HELD_LIT("held_lit", 22, 22), ACTIVE("active", 22, 22),
	UNUSABLE("unusable", 22, 22), LOCKED("locked", 22, 22), RECALLED("recalled", 22, 22),
	/** In the lower edge of the chosen slot's gold frame, which hides ACTIVE and RECALLED. */
	LAMP_ACTIVE("lamp_active", 6, 2), LAMP_RECALLED("lamp_recalled", 6, 2),
	PADLOCK("padlock", 7, 7),
	/** The ink round the white arrow of a ready Temporary Cancel, in its icon's pixels: two to a GUI unit, drawn over the icon. */
	RETURN_OUTLINE("return_outline", 32, 32),
	ARROW_LEFT("arrow_left", 5, 7), ARROW_RIGHT("arrow_right", 5, 7),
	/** The grey of the mouse beside a row, for {@link ArmsModeMouse}. */
	LEFT_CLICK_ARMS("left_click_arms", 16, 16), RIGHT_CLICK_ARMS("right_click_arms", 16, 16),
	/** The lower edge's line of an opener: its share that is over, its last pixel, the share still to run. */
	COOLDOWN_READY("cooldown_ready", 16, 2), COOLDOWN_HEAD("cooldown_head", 1, 2), COOLDOWN_REST("cooldown_rest", 16, 2),
	/** The line of something that goes away, over the lower edge of the chosen slot's gold frame too: the time left, the last of it, the time gone. */
	TIME_LEFT("time_left", 16, 2), TIME_LEFT_LOW("time_left_low", 16, 2), TIME_REST("time_rest", 16, 2);

	public static final int SLOT_STEP = 20;
	public static final int SLOT_SIZE = 22;
	public static final int ICON_OFFSET = 3;
	public static final int ICON_SIZE = 16;
	/** The lower edge's line on a slot: under the icon's sixteen columns, in the frame. */
	public static final int EDGE_X = 3;
	public static final int EDGE_Y = 19;
	/** The same for what goes away: in the two lowest rows, which the gold frame leaves its own edge in. */
	public static final int TIME_Y = 20;
	public static final int LAMP_X = 8;
	public static final int LAMP_Y = 20;
	public static final int PADLOCK_X = 15;
	public static final int PADLOCK_Y = 14;
	public static final int CHOSEN_OFFSET = -1;
	/** How far an icon goes down with its key. */
	public static final int PRESSED_DROP = 1;
	/** Between an arrow and the row. */
	public static final int ARROW_GAP = 2;
	public static final int ARROW_Y = 7;
	/** From this share of its time on, what goes away warns in red. */
	public static final float LOW_TIME_SHARE = 0.3F;

	public final String path;
	public final int width;
	public final int height;
	public final ResourceLocation id;

	SkillSprite(String name, int width, int height) {
		this.path = "skillbar/" + name;
		this.width = width;
		this.height = height;
		this.id = ResourceLocation.fromNamespaceAndPath(JojoMod.MOD_ID, path);
	}

	/** A row's width in GUI units: its slots and the rail that closes the last one. */
	public static int rowWidth(int slots) {
		return slots * SLOT_STEP + SLOT_SIZE - SLOT_STEP;
	}

	/**
	 * What of {@link #ROW_STONE} or {@link #ROW_PLATINUM} lies under {@code slots} slots, each {x in the row, u, width}; the
	 * end piece closes the row. A row past the longest repeats its middle slots.
	 */
	public static List<int[]> rowPieces(int slots) {
		List<int[]> pieces = new ArrayList<>();
		int columns = rowWidth(slots) - ROW_STONE_END.width;
		int at = 0;
		while (slots > 0 && at < columns) {
			int u = at == 0 ? 0 : SLOT_STEP;
			int room = ROW_STONE.width - u;
			int width = columns - at <= room ? columns - at : room / SLOT_STEP * SLOT_STEP;
			pieces.add(new int[] { at, u, width });
			at += width;
		}
		return pieces;
	}

	/** The left of an arrow beside a row at {@code rowX}. */
	public static int arrowX(int rowX, int slots, boolean left) {
		return left ? rowX - ARROW_GAP - ARROW_LEFT.width : rowX + rowWidth(slots) + ARROW_GAP;
	}

	/** How many of the lower edge's columns a share (0 to 1) fills. */
	public static int edgeColumns(float share) {
		return Math.round(TIME_LEFT.width * Math.max(0.0F, Math.min(1.0F, share)));
	}
}
