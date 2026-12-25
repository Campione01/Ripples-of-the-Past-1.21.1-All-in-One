package rotp.core.client.ui.hud_power;

import java.util.ArrayList;
import java.util.List;

/**
 * The gold round the slot of a skill that stays on for a set time (Ability#cl_timeLeftShare): it stands still and gets
 * darker as a whole, in steps, and is gone when the time is. Never wider than the chosen slot's frame: one column further
 * and it would lie over the neighbour's icon. Kept free of client classes for the tests.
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
	/** Of what is left of the time each is as long. */
	static final int STEPS = 5;

	/** By step, the darkest first: the gold, the ink round it, and the bevel in it, towards the light and away from it. */
	private static final int[] GOLD = { 0xFF78541A, 0xFF9E7222, 0xFFC4932C, 0xFFE5B53A, 0xFFFFD64C };
	private static final int[] INK = { 0xFF1A140C, 0xFF20180F, 0xFF261D11, 0xFF2A2012, 0xFF2E220E };
	private static final int[] BEVEL_LIT_SIDE = { 0xFF2A1E0E, 0xFF342611, 0xFF403014, 0xFF4C3714, 0xFF584016 };
	private static final int[] BEVEL_FAR_SIDE = { 0xFF4E3612, 0xFF624617, 0xFF78571B, 0xFF8F6920, 0xFFA67C24 };

	/** A filled rectangle from the slot's corner, {@code x1} and {@code y1} past its last pixel; ARGB. */
	public record Fill(int x0, int y0, int x1, int y1, int color) {}

	private RunningRim() {}

	/** How bright it is: {@link #STEPS} at the beginning, 1 at the end, 0 when nothing runs. {@code left}: 1 to 0. */
	public static int step(float left) {
		return left > 0 ? Math.min(STEPS, (int) Math.ceil(left * STEPS)) : 0;
	}

	/** In the R775 look. {@code step}: 1 or more. */
	static List<Fill> steel(Way way, int step, boolean chosen, boolean pressed) {
		List<Fill> fills = new ArrayList<>();
		int size = SkillSprite.SLOT_SIZE;
		int gold = GOLD[step - 1];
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
		int ink = INK[step - 1];
		frame(fills, -1, -1, size + 1, size + 1, false, ink);
		frame(fills, 0, 0, size, size, true, gold);
		if (chosen) {
			int litSide = pressed ? ink : BEVEL_LIT_SIDE[step - 1];
			int farSide = pressed ? gold : BEVEL_FAR_SIDE[step - 1];
			fills.add(new Fill(1, 1, size - 1, 2, litSide));
			fills.add(new Fill(1, 2, 2, size - 1, litSide));
			fills.add(new Fill(2, size - 2, size - 1, size - 1, farSide));
			fills.add(new Fill(size - 2, 2, size - 1, size - 2, farSide));
		}
		return fills;
	}

	/** In the classic look, square as the official frames, which all stay. {@code step}: 1 or more. */
	static List<Fill> classic(int step, boolean chosen) {
		List<Fill> fills = new ArrayList<>();
		int size = SkillSprite.SLOT_SIZE;
		int over = chosen ? 2 : 1;
		frame(fills, -1, -over, size + 1, size + over, true, GOLD[step - 1]);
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
