package rotp.core.subsystems.soul.client.real;

import java.util.Random;

/**
 * The realistic soul clouds' noise, baked on the CPU (no file ships): a tileable 64^3 volume of four channels, each in
 * [0, 255] and high where there is cloud, and a 64^2 tile of blue-noise ranks for the march's jitter.
 * <ul>
 * <li>R: Perlin-Worley, four octaves of gradient noise (4, 8, 16, 32 cells a tile) lifted by three of inverted Worley
 * (4, 8, 16 cells): the large billows;</li>
 * <li>G: inverted Worley, 6/12/24 cells weighted .625/.25/.125: the middle erosion;</li>
 * <li>B: inverted Worley, 10/20 cells weighted .65/.35: the fine erosion;</li>
 * <li>A: smooth gradient noise, 4 and 8 cells: the swirl that bends the erosion's coordinates.</li>
 * </ul>
 * The volume is the offline prototype's bake (tools/real_noise.py) step for step, in the same order of floating-point
 * operations, so the two give the same bytes. Public techniques: Perlin-Worley (Schneider and Vos, SIGGRAPH 2015), void
 * and cluster (Ulichney, 1993). Pure Java, any thread.
 */
public final class SoulRealNoise {
	public static final int N = 64;
	private static final int[][] GRADIENTS = {{1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}, {1, 0, 1}, {-1, 0, 1},
			{1, 0, -1}, {-1, 0, -1}, {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}};
	// the stretched erosion channels' ranges and weights, as the march reads them (soul_cloud.glsl)
	private static final double G_LO = 0.30;
	private static final double G_HI = 0.70;
	private static final double B_LO = 0.25;
	private static final double B_HI = 0.75;
	private static final double E_G = 0.62;
	private static final double E_B = 0.40;
	private static final double BLUE_SIGMA = 1.5;
	private static final long BLUE_SEED = 0x5EEDL;

	private SoulRealNoise() {}

	/** The volume, RGBA bytes with x fastest, then y, then z (a GL 3D texture's order). */
	public static byte[] bakeVolume() {
		double[] perlin = new double[N * N * N];
		int[] cells = {4, 8, 16, 32};
		double[] weights = {1.0, 0.5, 0.25, 0.125};
		for (int i = 0; i < cells.length; i++) {
			double[] g = gradientNoise(cells[i], 11 + i);
			for (int t = 0; t < perlin.length; t++) {
				perlin[t] += weights[i] * g[t];
			}
		}
		stretch(perlin);
		double[] w4 = worley(4, 21);
		double[] w8 = worley(8, 22);
		double[] w16 = worley(16, 23);
		double[] r = new double[perlin.length];
		for (int t = 0; t < r.length; t++) {
			double cellsW = 0.625 * w4[t] + 0.25 * w8[t] + 0.125 * w16[t];
			r[t] = clamp01((perlin[t] - (cellsW - 1.0)) / (2.0 - cellsW));
		}
		double[] g6 = worley(6, 31);
		double[] g12 = worley(12, 32);
		double[] g24 = worley(24, 33);
		double[] g = new double[r.length];
		for (int t = 0; t < g.length; t++) {
			g[t] = 0.625 * g6[t] + 0.25 * g12[t] + 0.125 * g24[t];
		}
		double[] b10 = worley(10, 41);
		double[] b20 = worley(20, 42);
		double[] b = new double[r.length];
		for (int t = 0; t < b.length; t++) {
			b[t] = 0.65 * b10[t] + 0.35 * b20[t];
		}
		double[] a4 = gradientNoise(4, 51);
		double[] a8 = gradientNoise(8, 52);
		double[] a = new double[r.length];
		for (int t = 0; t < a.length; t++) {
			a[t] = 0.7 * a4[t] + 0.3 * a8[t];
		}
		stretch(r);
		stretch(g);
		stretch(b);
		stretch(a);
		byte[] out = new byte[r.length * 4];
		for (int t = 0; t < r.length; t++) {
			out[t * 4] = (byte) Math.rint(r[t] * 255.0);
			out[t * 4 + 1] = (byte) Math.rint(g[t] * 255.0);
			out[t * 4 + 2] = (byte) Math.rint(b[t] * 255.0);
			out[t * 4 + 3] = (byte) Math.rint(a[t] * 255.0);
		}
		return out;
	}

	/** The mean of the march's erosion over the volume: the far shadow steps take it instead of sampling it. */
	public static float erosionMean(byte[] volume) {
		double sum = 0.0;
		int texels = volume.length / 4;
		for (int t = 0; t < texels; t++) {
			double g = clamp01(((volume[t * 4 + 1] & 0xFF) / 255.0 - G_LO) / (G_HI - G_LO));
			double b = clamp01(((volume[t * 4 + 2] & 0xFF) / 255.0 - B_LO) / (B_HI - B_LO));
			sum += E_G * (1.0 - g) * (1.0 - g) + E_B * (1.0 - b) * (1.0 - b);
		}
		return (float) (sum / texels);
	}

	/**
	 * The blue-noise tile by void and cluster: each texel's rank, 0 to 4095, x fastest; at any threshold the texels
	 * under it spread evenly.
	 */
	public static short[] bakeBlue() {
		int n = N;
		int count = n * n;
		double[] kernel = new double[count];
		for (int y = 0; y < n; y++) {
			int dy = Math.min(y, n - y);
			for (int x = 0; x < n; x++) {
				int dx = Math.min(x, n - x);
				kernel[y * n + x] = Math.exp(-(dx * dx + dy * dy) / (2.0 * BLUE_SIGMA * BLUE_SIGMA));
			}
		}
		boolean[] ones = new boolean[count];
		Random random = new Random(BLUE_SEED);
		int start = count / 10;
		for (int placed = 0; placed < start;) {
			int i = random.nextInt(count);
			if (!ones[i]) {
				ones[i] = true;
				placed++;
			}
		}
		double[] energy = new double[count];
		for (int i = 0; i < count; i++) {
			if (ones[i]) {
				splat(energy, kernel, i, 1.0);
			}
		}
		for (int round = 0; round < 4 * count; round++) {
			int cluster = tightest(energy, ones, true);
			ones[cluster] = false;
			splat(energy, kernel, cluster, -1.0);
			int voidAt = tightest(energy, ones, false);
			ones[voidAt] = true;
			splat(energy, kernel, voidAt, 1.0);
			if (voidAt == cluster) {
				break;
			}
		}
		short[] rank = new short[count];
		boolean[] pattern = ones.clone();
		double[] e = energy.clone();
		int placedOnes = 0;
		for (boolean one : ones) {
			placedOnes += one ? 1 : 0;
		}
		for (int r = placedOnes - 1; r >= 0; r--) {
			int cluster = tightest(e, pattern, true);
			pattern[cluster] = false;
			splat(e, kernel, cluster, -1.0);
			rank[cluster] = (short) r;
		}
		pattern = ones.clone();
		e = energy.clone();
		for (int r = placedOnes; r < count; r++) {
			int voidAt = tightest(e, pattern, false);
			pattern[voidAt] = true;
			splat(e, kernel, voidAt, 1.0);
			rank[voidAt] = (short) r;
		}
		return rank;
	}

	// the set texel with the most energy (a cluster), or the empty one with the least (a void); the first on a tie
	private static int tightest(double[] energy, boolean[] ones, boolean cluster) {
		int best = -1;
		double value = cluster ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
		for (int i = 0; i < energy.length; i++) {
			if (ones[i] == cluster && (cluster ? energy[i] > value : energy[i] < value)) {
				value = energy[i];
				best = i;
			}
		}
		return best;
	}

	private static void splat(double[] energy, double[] kernel, int at, double sign) {
		int n = N;
		int ax = at % n;
		int ay = at / n;
		for (int y = 0; y < n; y++) {
			int row = ((y + ay) % n) * n;
			for (int x = 0; x < n; x++) {
				energy[row + (x + ax) % n] += sign * kernel[y * n + x];
			}
		}
	}

	static int lowbias32(int x) {
		x ^= x >>> 16;
		x *= 0x7FEB352D;
		x ^= x >>> 15;
		x *= 0x846CA68B;
		x ^= x >>> 16;
		return x;
	}

	/** A 32-bit hash of an integer lattice point. */
	static int lattice(int ix, int iy, int iz, int salt) {
		int h = lowbias32(iz + salt);
		h = lowbias32(iy + h);
		return lowbias32(ix + h);
	}

	private static double unit(int h) {
		return (h & 0xFFFFFF) / 16777216.0;
	}

	private static double clamp01(double v) {
		return v < 0.0 ? 0.0 : v > 1.0 ? 1.0 : v;
	}

	private static void stretch(double[] v) {
		double lo = Double.POSITIVE_INFINITY;
		double hi = Double.NEGATIVE_INFINITY;
		for (double x : v) {
			lo = Math.min(lo, x);
			hi = Math.max(hi, x);
		}
		for (int i = 0; i < v.length; i++) {
			v[i] = (v[i] - lo) / (hi - lo);
		}
	}

	// each texel centre's cell and its place in it along one axis
	private static int[] cellsOf(int cells, double[] place) {
		int[] cell = new int[N];
		for (int i = 0; i < N; i++) {
			double t = (i + 0.5) * cells / N;
			cell[i] = (int) Math.floor(t);
			place[i] = t - cell[i];
		}
		return cell;
	}

	/** Tileable gradient noise, about [-1, 1], x fastest. */
	private static double[] gradientNoise(int cells, int salt) {
		double[] f = new double[N];
		int[] c = cellsOf(cells, f);
		double[] q = new double[N];
		for (int i = 0; i < N; i++) {
			q[i] = f[i] * f[i] * f[i] * (f[i] * (f[i] * 6 - 15) + 10);
		}
		int[] gradient = new int[cells * cells * cells];
		for (int iz = 0; iz < cells; iz++) {
			for (int iy = 0; iy < cells; iy++) {
				for (int ix = 0; ix < cells; ix++) {
					gradient[(iz * cells + iy) * cells + ix] = Integer.remainderUnsigned(lattice(ix, iy, iz, salt), 12);
				}
			}
		}
		double[] out = new double[N * N * N];
		for (int z = 0; z < N; z++) {
			for (int y = 0; y < N; y++) {
				for (int x = 0; x < N; x++) {
					double sum = 0.0;
					for (int dz = 0; dz < 2; dz++) {
						for (int dy = 0; dy < 2; dy++) {
							for (int dx = 0; dx < 2; dx++) {
								int ix = (c[x] + dx) % cells;
								int iy = (c[y] + dy) % cells;
								int iz = (c[z] + dz) % cells;
								int[] g = GRADIENTS[gradient[(iz * cells + iy) * cells + ix]];
								double dot = g[0] * (f[x] - dx) + g[1] * (f[y] - dy) + g[2] * (f[z] - dz);
								double w = (dx == 1 ? q[x] : 1 - q[x]) * (dy == 1 ? q[y] : 1 - q[y])
										* (dz == 1 ? q[z] : 1 - q[z]);
								sum += w * dot;
							}
						}
					}
					out[(z * N + y) * N + x] = sum;
				}
			}
		}
		return out;
	}

	/** Tileable inverted Worley, 1 - F1 in cell units, x fastest. */
	private static double[] worley(int cells, int salt) {
		double[] f = new double[N];
		int[] c = cellsOf(cells, f);
		int cubes = cells * cells * cells;
		double[] fx = new double[cubes];
		double[] fy = new double[cubes];
		double[] fz = new double[cubes];
		for (int iz = 0; iz < cells; iz++) {
			for (int iy = 0; iy < cells; iy++) {
				for (int ix = 0; ix < cells; ix++) {
					int i = (iz * cells + iy) * cells + ix;
					int h = lattice(ix, iy, iz, salt);
					fx[i] = unit(h);
					fy[i] = unit(lowbias32(h + 1));
					fz[i] = unit(lowbias32(h + 2));
				}
			}
		}
		double[] out = new double[N * N * N];
		for (int z = 0; z < N; z++) {
			for (int y = 0; y < N; y++) {
				for (int x = 0; x < N; x++) {
					double best = 9.0;
					for (int oz = -1; oz <= 1; oz++) {
						int iz = Math.floorMod(c[z] + oz, cells);
						for (int oy = -1; oy <= 1; oy++) {
							int iy = Math.floorMod(c[y] + oy, cells);
							for (int ox = -1; ox <= 1; ox++) {
								int i = (iz * cells + iy) * cells + Math.floorMod(c[x] + ox, cells);
								double px = ox + fx[i] - f[x];
								double py = oy + fy[i] - f[y];
								double pz = oz + fz[i] - f[z];
								best = Math.min(best, px * px + py * py + pz * pz);
							}
						}
					}
					out[(z * N + y) * N + x] = 1.0 - clamp01(Math.sqrt(best));
				}
			}
		}
		return out;
	}
}
