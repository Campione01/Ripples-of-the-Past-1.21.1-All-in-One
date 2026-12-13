package rotp.core.client.ui.hamonkit;

import java.util.Locale;

import javax.annotation.Nullable;

/**
 * The grain of a themed frame: a 16 x 16 multiplier around 1 over the body of the Hamon window and its tabs (their
 * pixels 198, 198, 198), never over the bevel's light, shade or outline. Brushed for metal, speckled for stone, a weave
 * for cloth, fine for slate, mottled for leather.
 */
public enum HamonGrain {
	METAL, STONE, CLOTH, SLATE, LEATHER;

	// made on first use: a switch on this enum cannot run while its constants are being built
	private double[] tile;
	private double worst;

	private double[] tile() {
		if (tile == null) {
			double[] values = new double[256];
			double darkest = Double.MAX_VALUE;
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					values[y * 16 + x] = compute(x, y);
					darkest = Math.min(darkest, values[y * 16 + x]);
				}
			}
			worst = darkest;
			tile = values;
		}
		return tile;
	}

	/** The multiplier at a pixel of the source texture; the tile repeats every 16 pixels. */
	public double at(int x, int y) {
		return tile()[Math.floorMod(y, 16) * 16 + Math.floorMod(x, 16)];
	}

	/** The darkest multiplier of the tile. */
	public double worst() {
		tile();
		return worst;
	}

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	@Nullable
	public static HamonGrain byKey(String key) {
		for (HamonGrain grain : values()) {
			if (grain.key().equals(key)) {
				return grain;
			}
		}
		return null;
	}

	private double compute(int x, int y) {
		return switch (this) {
		case METAL -> 0.97 + 0.05 * noise(x / 4, y, 61) + 0.015 * noise(x, y, 62);
		case STONE -> 0.965 + 0.06 * noise(x, y, 63) - (noise(x, y, 64) < 0.05 ? 0.04 : 0.0);
		case CLOTH -> 0.975 + ((x + y) % 2 == 0 ? 0.035 : 0.0) + 0.01 * noise(x, y, 65);
		case SLATE -> 0.975 + 0.045 * noise(x, y, 66);
		case LEATHER -> 0.96 + 0.07 * mottle(x, y, 67, 4) + 0.015 * noise(x, y, 68);
		};
	}

	/** A hash of the pixel and the seed, 0 to 1. */
	static double noise(int x, int y, int seed) {
		long n = ((long) x * 374761393L + (long) y * 668265263L + (long) seed * 982451653L) & 0xFFFFFFFFL;
		n = ((n ^ (n >>> 13)) * 1274126177L) & 0xFFFFFFFFL;
		return ((n ^ (n >>> 16)) & 0xFFFF) / 65535.0;
	}

	/** Value noise on a lattice of {@code cell} pixels that wraps every 16, bilinear between its points. */
	static double mottle(int x, int y, int seed, int cell) {
		int cells = 16 / cell;
		double gx = (double) x / cell;
		double gy = (double) y / cell;
		int x0 = Math.floorMod((int) gx, cells);
		int y0 = Math.floorMod((int) gy, cells);
		int x1 = (x0 + 1) % cells;
		int y1 = (y0 + 1) % cells;
		double fx = gx - (int) gx;
		double fy = gy - (int) gy;
		double a = noise(x0, y0, seed);
		double b = noise(x1, y0, seed);
		double c = noise(x0, y1, seed);
		double d = noise(x1, y1, seed);
		double top = a + (b - a) * fx;
		double bottom = c + (d - c) * fx;
		return top + (bottom - top) * fy;
	}
}
