package rotp.core.client.ui.hud_power;

import java.util.Arrays;

import rotp.core.client.ui.hud_power.BarSprites.Shaft;

/**
 * Paints the inside of the stamina bar, its trough and its fill, as {@link StaminaFlow} has them: a pixel for a GUI unit, all
 * of them ARGB, not premultiplied. Its colours are its own: the other bars have pictures. The tables and the picture are
 * made once for a length of the bar. One thread. Free of the game's classes.
 */
final class StaminaPaint {
	/** Red, orange, gold, lime and green, each from its light to its shadow. */
	static final int[][] RAMPS = {
			{0xFFFFA395, 0xFFF5604F, 0xFFD83940, 0xFFA22434, 0xFF6B1829},
			{0xFFFFCB92, 0xFFF8923C, 0xFFD96C28, 0xFFA54721, 0xFF6E2D1E},
			{0xFFFFE797, 0xFFF8C13D, 0xFFD79822, 0xFFA4691D, 0xFF6D431C},
			{0xFFDCED8C, 0xFFABD23E, 0xFF7DAE2F, 0xFF548028, 0xFF375524},
			{0xFFB0EA96, 0xFF62D15D, 0xFF3AA74B, 0xFF287C3F, 0xFF1C5435}
	};
	private static final int STEPS = 5;
	private static final int ROWS = 5;
	/** Where a colour gives way to the next, and by how many columns each row is before or behind that. */
	private static final float[] SEAM_SHARES = {0.2F, 0.4F, 0.6F, 0.7F};
	private static final int[][] SEAM_COLUMNS = {{-1, 1, 0, 1, -1}, {0, 1, -1, 0, -1}, {-1, 0, 1, 0, -1}, {0, -1, 1, 1, 0}};
	/** The still body: each row's step of its colour, and a lighter or darker patch in most stretches of the middle rows. */
	private static final int[] BODY = {1, 2, 2, 3, 4};
	private static final int[] PATCH_STRETCH = {0, 37, 43, 41, 0};
	private static final int PATCH_PERCENT = 82;
	private static final int PATCH_LIGHTER_PERCENT = 55;

	private static final int[] TROUGH = {0xDF11141B, 0xCC232833, 0xCC232833, 0xD21B1F28, 0xDF11141B};
	/** In the trough right after the fill. */
	private static final int SHADOW = 0xC40C0E14;

	/** The bar breaks at every tenth column, but the last. */
	static final int CRACK_DISTANCE = 10;
	private static final int HAIRLINE = 0xDC14161E;
	private static final int CRACK = 0xF211141B;
	private static final int NOTCH_FAINT = 0xC40E1118;
	private static final int NOTCH = 0xF20D1016;
	private static final int NOTCH_EDGE_FAINT = 0xC02C3240;
	private static final int NOTCH_EDGE = 0xD43B404E;

	private static final int WHITE = 0xFFFFFFFF;
	/** The gold metal's light. */
	private static final int GLEAM = 0xFFFFF6C2;
	private static final int SPARK = 0xFFFFFCE0;

	/** The churning body: each row's step without the noise, and how the two layers of the noise lie and drift. */
	private static final float[] CHURN = {2.02F - 0.65F, 2.02F - 0.10F, 2.02F + 0.08F, 2.02F + 0.48F, 2.02F + 0.92F};
	private static final float CHURN_DEPTH = 1.42F;
	private static final float LARGE = 0.62F;
	private static final float SMALL = 1 - LARGE;
	private static final float LARGE_COLUMNS = 19;
	private static final float SMALL_COLUMNS = 7.2F;
	/** The most steps the waves light a pixel together. */
	private static final float WAVE_MOST = 1.45F;
	/** How far the noise bends a wave's front and the charge's, in columns. */
	private static final float WAVE_BEND = 3.8F;
	private static final float CHARGE_BEND = 4.2F;
	/** How strong a wave is behind its front, by the share of its length: up within a quarter, then a long tail. */
	private static final float[] WAVE = new float[64];

	static final int LONGEST_FLASH = 36;
	private static final int LONGEST_FORK = 9;
	/** How far a discharge runs before it steps up or down. */
	private static final int[] RUNS = {1, 2, 2, 3, 4, 5, 7, 9};
	/** A discharge keeps off the body's deepest row. */
	private static final int FLASH_ROWS = 4;

	static {
		float rise = 0.24F;
		for (int i = 0; i < WAVE.length; i++) {
			float at = (i + 0.5F) / WAVE.length;
			WAVE[i] = at < rise ? at / rise : (float) Math.pow(1 - (at - rise) / (1 - rise), 1.6);
		}
	}

	/** What {@link #paintSparks} may write: three numbers for each of a spark's two pixels. */
	static final int SPARK_NUMBERS = StaminaFlow.SPARKS * 2 * 3;

	private int columns;
	private int[] pixels = {};
	private byte[] colours = {};
	private byte[] steps = {};
	private float[] large = {};
	private float[] small = {};

	private final int[] trunk = new int[LONGEST_FLASH];
	private final int[] bends = new int[LONGEST_FLASH];
	private final int[] forkColumns = new int[LONGEST_FORK];
	private final int[] forkRows = new int[LONGEST_FORK];
	private int fork;

	/** The bar's inside: rows of {@code flow.shaft().inner()} pixels, the picture of the next call too. */
	int[] paint(StaminaFlow flow) {
		measure(flow.shaft());
		boolean churns = flow.churns();
		for (int row = 0; row < ROWS; row++) {
			int first = row * columns;
			int rowEnd = flow.end(row);
			if (churns) {
				churn(flow, row, rowEnd);
			}
			else {
				for (int column = 0; column < rowEnd; column++) {
					pixels[first + column] = RAMPS[colours[first + column]][steps[first + column]];
				}
			}
			Arrays.fill(pixels, first + rowEnd, first + columns, TROUGH[row]);
		}
		bevels(flow);
		tip(flow);
		cracks(flow);
		shadow(flow);
		if (flow.healedMillis() < StaminaFlow.HEAL_GLOW_MILLIS) {
			heal(flow.end(), flow.healedMillis() < StaminaFlow.HEAL_GLOW_MILLIS / 2);
		}
		for (StaminaFlow.Dot dot : flow.dots()) {
			if (dot.glows() && !churns && dot.column < columns && dot.column >= flow.end(dot.row)) {
				int at = dot.row * columns + dot.column;
				int[] ramp = ramp(dot.from, dot.row);
				pixels[at] = over(dot.fades() ? alpha(0xB8, ramp[3]) : alpha(0xE8, ramp[1]), pixels[at]);
			}
		}
		if (churns && flow.flashes()) {
			flash(flow);
		}
		return pixels;
	}

	/**
	 * The sparks that fly now.
	 *
	 * @param out gets column, row and colour of one pixel after the other, from the shaft's upper left corner; at least
	 *            {@link #SPARK_NUMBERS} long
	 * @return how many pixels
	 */
	int paintSparks(StaminaFlow flow, int[] out) {
		measure(flow.shaft());
		int count = 0;
		for (StaminaFlow.Spark spark : flow.sparks()) {
			if (!spark.flies()) {
				continue;
			}
			int quarter = spark.quarter();
			int column = Math.min(flow.shaft().length + 2, spark.column + spark.aside * quarter);
			int row = Math.max(-4, Math.min(ROWS, spark.row - spark.up * quarter));
			int body = ramp(spark.from, 1)[2];
			int light = switch (quarter) {
				case 0 -> spark.gold ? WHITE : SPARK;
				case 1 -> alpha(0xF0, SPARK);
				case 2 -> spark.gold ? GLEAM : alpha(0xE0, body);
				default -> alpha(0x9C, body);
			};
			count = pixel(out, count, column, row, light);
			if (quarter < 2) {
				count = pixel(out, count, column - 1, row, alpha(quarter == 0 ? 0xD8 : 0xC0, body));
			}
		}
		return count;
	}

	private static int pixel(int[] out, int count, int column, int row, int argb) {
		out[count * 3] = column;
		out[count * 3 + 1] = row;
		out[count * 3 + 2] = argb;
		return count + 1;
	}

	private void measure(Shaft shaft) {
		int inner = shaft.inner();
		if (inner == columns) {
			return;
		}
		columns = inner;
		pixels = new int[inner * ROWS];
		colours = new byte[inner * ROWS];
		steps = new byte[inner * ROWS];
		large = new float[inner];
		small = new float[inner];
		for (int row = 0; row < ROWS; row++) {
			for (int column = 0; column < inner; column++) {
				int colour = 0;
				while (colour < SEAM_SHARES.length && column >= Math.round(inner * SEAM_SHARES[colour]) + SEAM_COLUMNS[colour][row]) {
					colour++;
				}
				colours[row * inner + column] = (byte) colour;
				steps[row * inner + column] = (byte) (BODY[row] + patch(column, row));
			}
		}
	}

	/** -1 in a lighter patch of the still body, 1 in a darker one, 0 outside them: always at the same columns. */
	private static int patch(int column, int row) {
		int stretch = PATCH_STRETCH[row];
		if (stretch == 0) {
			return 0;
		}
		int place = column / stretch;
		int chance = StaminaNoise.hash(place * 0x9E3779B1 ^ row * 0x45D9F3B ^ 0x71B3);
		if (StaminaNoise.pick(chance, 100) >= PATCH_PERCENT) {
			return 0;
		}
		int length = 4 + (chance >>> 8) % 9;
		int from = (chance >>> 12) % (stretch - length + 1);
		int at = column - place * stretch;
		return at < from || at >= from + length ? 0 : (chance >>> 20) % 100 < PATCH_LIGHTER_PERCENT ? -1 : 1;
	}

	private int[] ramp(int column, int row) {
		return RAMPS[colours[row * columns + Math.max(0, Math.min(columns - 1, column))]];
	}

	private void churn(StaminaFlow flow, int row, int rowEnd) {
		double time = flow.churnedMillis();
		StaminaNoise.line(large, rowEnd, row * 0.14 - time * 0.044 / LARGE_COLUMNS, 1 / LARGE_COLUMNS, row / 3.0 + time * 0.0015);
		StaminaNoise.line(small, rowEnd, row * 0.26 + 3.7 - time * 0.074 / SMALL_COLUMNS, 1 / SMALL_COLUMNS,
				row / 1.9 + 5.1 - time * 0.0024);
		StaminaFlow.Wave[] waves = flow.waves();
		float strength = flow.strength();
		float charge = flow.charge();
		int first = row * columns;
		for (int column = 0; column < rowEnd; column++) {
			int at = first + column;
			int still = steps[at];
			int[] ramp = RAMPS[colours[at]];
			if (column > charge) {
				pixels[at] = ramp[still];
				continue;
			}
			float bend = small[column];
			float churning = CHURN[row] - CHURN_DEPTH * (LARGE * large[column] + SMALL * bend);
			float lit = 0;
			for (StaminaFlow.Wave wave : waves) {
				if (wave.runs()) {
					float behind = wave.front - column + bend * WAVE_BEND;
					if (behind >= 0 && behind < wave.columns) {
						lit += WAVE[(int) (behind / wave.columns * WAVE.length)] * wave.strength;
					}
				}
			}
			float step = still + (churning - still - Math.min(WAVE_MOST, lit)) * strength;
			float charging = charge - column + bend * CHARGE_BEND;
			if (charging >= 0 && charging < 2.2F) {
				pixels[at] = row == 1 || row == 2 ? WHITE : GLEAM;
				continue;
			}
			if (charging >= 2.2F && charging < 10) {
				step -= 1.5F * (1 - (charging - 2.2F) / 7.8F);
			}
			pixels[at] = step < -0.3F && row <= 2 && lit > 0.65F ? GLEAM : ramp[Math.max(0, Math.min(STEPS - 1, Math.round(step)))];
		}
	}

	/** The fill's last columns are lit. */
	private void tip(StaminaFlow flow) {
		if (flow.end() == 0 || flow.end() == columns) {
			return;
		}
		for (int row = 0; row < ROWS - 1; row++) {
			int last = flow.end(row) - 1;
			int[] ramp = ramp(last, row);
			pixels[row * columns + last] = row > 2 ? ramp[1] : flow.swells() ? GLEAM : flow.stand(row) >= 0 ? ramp[0] : ramp[1];
			if (row <= 1 && last > 0 && flow.direction() != 0) {
				pixels[row * columns + last - 1] = ramp(last - 1, row)[1];
			}
		}
	}

	private void shadow(StaminaFlow flow) {
		if (flow.end() == 0 || flow.end() == columns) {
			return;
		}
		for (int row = 0; row < ROWS; row++) {
			int at = flow.end(row);
			if (at < columns) {
				pixels[row * columns + at] = over(SHADOW, pixels[row * columns + at]);
			}
		}
	}

	/** Whether the bar is broken at that column: not in the last columns of the fill, where a sliver would be left of it. */
	private static boolean breaks(int column, int end) {
		return column < end - 2;
	}

	/** Beside an open crack the fill's edges are cut: dark before it, light above after it. */
	private void bevels(StaminaFlow flow) {
		if (flow.cracks() < 2) {
			return;
		}
		int open = flow.cracks() - 1;
		for (int crack = CRACK_DISTANCE - 1; crack < columns - CRACK_DISTANCE && breaks(crack, flow.end()); crack += CRACK_DISTANCE) {
			for (int row = 0; row < ROWS; row++) {
				step(crack - open, row, 1);
				if (row <= 1 && crack + 1 < flow.end(row)) {
					step(crack + 1, row, -1);
				}
			}
		}
	}

	private void step(int column, int row, int by) {
		int at = row * columns + column;
		pixels[at] = RAMPS[colours[at]][Math.max(0, Math.min(STEPS - 1, steps[at] + by))];
	}

	/** The marks: a hairline in the fill, then a crack through it, then the trough in it; and notches in the empty trough. */
	private void cracks(StaminaFlow flow) {
		int cracks = flow.cracks();
		if (cracks == 0) {
			return;
		}
		for (int crack = CRACK_DISTANCE - 1; crack < columns - CRACK_DISTANCE; crack += CRACK_DISTANCE) {
			boolean filled = breaks(crack, flow.end());
			for (int row = 0; row < ROWS; row++) {
				int at = row * columns + crack;
				if (filled && cracks == 1) {
					if (row <= 1) {
						pixels[at] = over(HAIRLINE, pixels[at]);
					}
				}
				else if (filled && cracks == 2) {
					pixels[at] = over(CRACK, TROUGH[row]);
				}
				else if (filled) {
					pixels[at - 1] = TROUGH[row];
					pixels[at] = over(NOTCH, TROUGH[row]);
				}
				else if (crack >= flow.end(row)) {
					pixels[at] = over(cracks == 1 ? NOTCH_FAINT : NOTCH, TROUGH[row]);
				}
				if (row >= 1 && row <= 3 && crack + 1 >= flow.end(row)) {
					pixels[at + 1] = over(cracks == 1 ? NOTCH_EDGE_FAINT : NOTCH_EDGE, TROUGH[row]);
				}
			}
		}
	}

	/** Where cracks have closed the fill glows for a moment. */
	private void heal(int end, boolean first) {
		for (int crack = CRACK_DISTANCE - 1; crack < columns - CRACK_DISTANCE && breaks(crack, end); crack += CRACK_DISTANCE) {
			pixels[columns + crack] = ramp(crack, 1)[first ? 0 : 1];
			pixels[2 * columns + crack] = ramp(crack, 2)[1];
		}
	}

	/** A discharge: white in its middle with a light edge there, thinner and darker to both its ends. */
	private void flash(StaminaFlow flow) {
		int first = flow.flashColumn();
		int length = flow.flashColumns();
		bolt(first, length, flow.flashSeed());
		for (int i = 0; i < length; i++) {
			float at = i / (float) (length - 1);
			if (at >= 0.28F && at <= 0.72F) {
				int row = trunk[i] >= 2 ? trunk[i] - 1 : trunk[i] + 1;
				light(flow, first + i, row, at >= 0.4F && at <= 0.6F ? GLEAM : ramp(first + i, row)[0]);
			}
		}
		for (int i = 0; i < fork; i++) {
			light(flow, forkColumns[i], forkRows[i], i < 0.55F * (fork - 1) ? GLEAM : ramp(forkColumns[i], forkRows[i])[0]);
		}
		for (int i = 0; i < length; i++) {
			float at = i / (float) (length - 1);
			light(flow, first + i, trunk[i], at >= 0.18F && at <= 0.82F ? WHITE : at >= 0.08F && at <= 0.92F ? GLEAM : ramp(first + i, trunk[i])[0]);
		}
	}

	private void light(StaminaFlow flow, int column, int row, int argb) {
		if (column >= 0 && column < flow.end(row)) {
			pixels[row * columns + column] = argb;
		}
	}

	/** Works out a discharge's shape: the row of its every column, and for one in three a short arm off its middle. */
	private void bolt(int first, int length, int seed) {
		int chance = StaminaNoise.hash(seed);
		int row = 1 + (chance >>> 4) % 3;
		int left = RUNS[chance >>> 8 & 7];
		int bent = 0;
		trunk[0] = row;
		for (int i = 1; i < length; i++) {
			if (--left <= 0) {
				int turn = StaminaNoise.hash(chance + i * 79 + 13);
				int by = (turn & 1) == 0 ? 1 : -1;
				row += row + by < 0 || row + by >= FLASH_ROWS ? -by : by;
				left = RUNS[turn >>> 4 & 7];
				if (i >= (int) (length * 0.25) && i <= (int) (length * 0.72)) {
					bends[bent++] = i;
				}
			}
			trunk[i] = row;
		}
		fork = 0;
		if (length < 16 || StaminaNoise.pick(StaminaNoise.hash(chance + 503), 3) != 0) {
			return;
		}
		int root = bent > 0 ? bends[StaminaNoise.pick(StaminaNoise.hash(chance + 617), bent)] : length / 2;
		int aside = (StaminaNoise.hash(chance + 701) & 1) == 0 ? 1 : -1;
		int away = trunk[root] >= 2 ? -1 : 1;
		int at = trunk[root] + away;
		fork = 4 + StaminaNoise.pick(StaminaNoise.hash(chance + 733), LONGEST_FORK - 3);
		boolean kinks = (StaminaNoise.hash(chance + 769) & 1) == 0;
		for (int i = 0; i < fork; i++) {
			if (i == fork / 2 && kinks && at + away >= 0 && at + away < FLASH_ROWS) {
				at += away;
			}
			forkColumns[i] = first + root + (i + 1) * aside;
			forkRows[i] = at;
		}
	}

	private static int alpha(int alpha, int argb) {
		return alpha << 24 | argb & 0xFFFFFF;
	}

	/** One colour laid over another, both ARGB. */
	static int over(int top, int bottom) {
		int a = top >>> 24;
		int under = (bottom >>> 24) * (255 - a);
		int all = a * 255 + under;
		if (all == 0) {
			return 0;
		}
		int argb = (all + 127) / 255 << 24;
		for (int shift = 0; shift <= 16; shift += 8) {
			argb |= ((top >>> shift & 0xFF) * a * 255 + (bottom >>> shift & 0xFF) * under + all / 2) / all << shift;
		}
		return argb;
	}
}
