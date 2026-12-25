package rotp.core.client.ui.hud_power;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.util.FastColor.ARGB32;
import net.minecraft.util.Mth;

/**
 * The gold round the slot of a skill that stays on for a set time (Ability#cl_timeLeftShare): it stands still and gets
 * darker as a whole, little by little, and is gone when the time is. Never wider than the chosen slot's frame: one column
 * further and it would lie over the neighbour's icon. Kept free of client classes for the tests.
 */
public final class RunningRim {
	/** Where it lies on a chosen slot of the R775 look. */
	enum Way {
		/** Round the chosen frame, which stays. */
		AROUND_CHOSEN,
		/** In the place of the chosen frame, whose shape it takes. */
		AS_CHOSEN
	}

	static final Way SHOWN = Way.AS_CHOSEN;

	/**
	 * What it goes through from the end of the time to its beginning, as far from one to the next: the gold, the ink round it,
	 * and the bevel in it, towards the light and away from it.
	 */
	private static final int[] GOLD = { 0xFF78541A, 0xFF9E7222, 0xFFC4932C, 0xFFE5B53A, 0xFFFFD64C };
	private static final int[] INK = { 0xFF1A140C, 0xFF20180F, 0xFF261D11, 0xFF2A2012, 0xFF2E220E };
	private static final int[] BEVEL_LIT_SIDE = { 0xFF2A1E0E, 0xFF342611, 0xFF403014, 0xFF4C3714, 0xFF584016 };
	private static final int[] BEVEL_FAR_SIDE = { 0xFF4E3612, 0xFF624617, 0xFF78571B, 0xFF8F6920, 0xFFA67C24 };

	/** A filled rectangle from the slot's corner, {@code x1} and {@code y1} past its last pixel; ARGB. */
	public record Fill(int x0, int y0, int x1, int y1, int color) {}

	private RunningRim() {}

	private static int tone(int[] tones, float left) {
		float at = Mth.clamp(left, 0, 1) * (tones.length - 1);
		int under = Math.min((int) at, tones.length - 2);
		return ARGB32.lerp(at - under, tones[under], tones[under + 1]);
	}

	/** Beside a chosen slot in the R775 look, whose frame is open in the middle: the column that would show in there is left out. */
	static List<Fill> steelBesideChosen(Way way, float left, boolean chosenIsToTheRight) {
		List<Fill> fills = steel(way, left, false, false);
		int column = chosenIsToTheRight ? SkillSprite.SLOT_SIZE : -1;
		return fills.stream().filter(fill -> fill.x0() != column).toList();
	}

	/** In the R775 look. {@code left}: share of the time; none is left, nothing is drawn. */
	static List<Fill> steel(Way way, float left, boolean chosen, boolean pressed) {
		if (left <= 0) {
			return List.of();
		}
		List<Fill> fills = new ArrayList<>();
		int size = SkillSprite.SLOT_SIZE;
		int gold = tone(GOLD, left);
		if (way == Way.AROUND_CHOSEN) {
			if (chosen) {
				frame(fills, -1, -2, size + 1, size + 2, false, gold);
			}
			else {
				frame(fills, -1, -1, size + 1, size + 1, false, gold);
				corners(fills, 0, 0, size, size, gold);
			}
			return fills;
		}
		int ink = tone(INK, left);
		frame(fills, -1, -1, size + 1, size + 1, false, ink);
		frame(fills, 0, 0, size, size, true, gold);
		if (chosen) {
			int litSide = pressed ? ink : tone(BEVEL_LIT_SIDE, left);
			int farSide = pressed ? gold : tone(BEVEL_FAR_SIDE, left);
			fills.add(new Fill(1, 1, size - 1, 2, litSide));
			fills.add(new Fill(1, 2, 2, size - 1, litSide));
			fills.add(new Fill(2, size - 2, size - 1, size - 1, farSide));
			fills.add(new Fill(size - 2, 2, size - 1, size - 2, farSide));
		}
		return fills;
	}

	/** In the classic look, square as the official frames, which all stay. {@code left}: as in the other. */
	static List<Fill> classic(float left, boolean chosen) {
		if (left <= 0) {
			return List.of();
		}
		List<Fill> fills = new ArrayList<>();
		int size = SkillSprite.SLOT_SIZE;
		int over = chosen ? 2 : 1;
		frame(fills, -1, -over, size + 1, size + over, true, tone(GOLD, left));
		return fills;
	}

	private static void frame(List<Fill> fills, int x0, int y0, int x1, int y1, boolean withCorners, int color) {
		int in = withCorners ? 0 : 1;
		fills.add(new Fill(x0 + in, y0, x1 - in, y0 + 1, color));
		fills.add(new Fill(x0 + in, y1 - 1, x1 - in, y1, color));
		fills.add(new Fill(x0, y0 + 1, x0 + 1, y1 - 1, color));
		fills.add(new Fill(x1 - 1, y0 + 1, x1, y1 - 1, color));
	}

	private static void corners(List<Fill> fills, int x0, int y0, int x1, int y1, int color) {
		fills.add(new Fill(x0, y0, x0 + 1, y0 + 1, color));
		fills.add(new Fill(x1 - 1, y0, x1, y0 + 1, color));
		fills.add(new Fill(x0, y1 - 1, x0 + 1, y1, color));
		fills.add(new Fill(x1 - 1, y1 - 1, x1, y1, color));
	}
}
