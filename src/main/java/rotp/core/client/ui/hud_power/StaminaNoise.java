package rotp.core.client.ui.hud_power;

/** The stamina bar's chance: the same numbers for the same seeds on every machine. Free of the game's classes. */
final class StaminaNoise {
	/** The table is square and repeats after so many cells, a power of two. */
	private static final int SIDE = 64;
	private static final int MASK = SIDE - 1;
	private static final float[] CELLS = new float[SIDE * SIDE];

	static {
		for (int y = 0; y < SIDE; y++) {
			for (int x = 0; x < SIDE; x++) {
				CELLS[y * SIDE + x] = (hash(x * 0x9E3779B1 ^ y * 0x85EBCA6B ^ 0x1357) & 0xFFFF) / 32767.5F - 1;
			}
		}
	}

	private StaminaNoise() {}

	/** 32 bits that look random, of which each one hangs on the whole seed. */
	static int hash(int seed) {
		int n = seed ^ 0x27D4EB2D;
		n = (n ^ n >>> 15) * 0x85EBCA6B;
		n = (n ^ n >>> 13) * 0xC2B2AE35;
		return n ^ n >>> 16;
	}

	/** One of {@code count} numbers from 0 on, by all 32 bits of a hash. */
	static int pick(int bits, int count) {
		return Integer.remainderUnsigned(bits, count);
	}

	/**
	 * A line through the noise, from -1 to 1 and smooth in both directions, places in cells of its table.
	 *
	 * @param out  gets {@code count} values, at {@code x} and every {@code step} cells after it
	 * @param step more than 0
	 */
	static void line(float[] out, int count, double x, float step, double y) {
		double row = Math.floor(y);
		float down = smooth((float) (y - row));
		int upper = ((int) (long) row & MASK) * SIDE;
		int lower = ((int) (long) row + 1 & MASK) * SIDE;
		float at = (float) (x - Math.floor(x / SIDE) * SIDE);
		int cell = -1;
		float left = 0;
		float right = 0;
		for (int i = 0; i < count; i++, at += step) {
			int now = (int) at;
			if (now != cell) {
				cell = now;
				left = between(upper, lower, now & MASK, down);
				right = between(upper, lower, now + 1 & MASK, down);
			}
			out[i] = left + (right - left) * smooth(at - now);
		}
	}

	private static float between(int upper, int lower, int column, float down) {
		return CELLS[upper + column] * (1 - down) + CELLS[lower + column] * down;
	}

	private static float smooth(float share) {
		return share * share * (3 - 2 * share);
	}
}
