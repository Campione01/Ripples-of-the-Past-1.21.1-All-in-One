package rotp.core.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.soul.SoulAscensionLook;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The golden ascension's pixel art after the owner's feedback of 12-17: the gold of the golden spirit, made more
 * artful in form, with a warm gold light instead of a cartoon sun or star. Read from the textures the client draws, at
 * SoulAscensionLook's atlas rows: every pixel in SPEC's gold palette; the light at the clouds' opening and the soul's
 * glow are stepped concentric glows, a small heart thinning out to nothing, without rays, disc or rim; the clouds are
 * full clouds of fine gold grains, densest at their hearts and thinning out to their edges, in steps of gold, lit from
 * below, with gaps between the grains and a translucent fringe, without a solid mass or a dark outline; motes and wisps
 * are a few pixels each.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulAscensionArtGameTests {
	private static final String BATCH = "soul_art";
	private static final String ASSETS = "/assets/" + JojoMod.MOD_ID + "/";
	private static final String PARTICLES = ASSETS + "textures/particle/soul/";
	private static final int CELL = 32;
	private static final int FRAMES = 4;
	private static final int CLOUD_CELLS = 6;
	private static final int CLOUD_HEIGHT = CELL / 2;
	private static final int SECTORS = 8;
	// a well lit ring with a sector under this share of its mean alpha has rays, or gaps between them
	private static final double RAY_SHARE = 0.25D;
	// the outermost ring of a glow stays under this mean alpha: the light fades out instead of ending in an edge
	private static final double FAINT_EDGE = 40.0D;
	// SPEC's palette: white-gold, pale sun gold, golden wind, warm amber, deep sunset, burnt amber, soul tint and
	// beam base
	private static final Set<Integer> GOLD_PALETTE = Set.of(0xFFFDF0, 0xFFF199, 0xFFD23F, 0xF4A81D, 0xD67B12,
			0x9E4B0C, 0xFFE866, 0xFFE37A);
	private static final int BURNT_AMBER = 0x9E4B0C;

	private SoulAscensionArtGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulArtKeepsTheGoldPaletteWithSparseMotes(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		palette(image(helper, ASSETS + SoulAscensionLook.ATLAS_PATH), "the atlas", faults);
		for (int i = 0; i < FRAMES; i++) {
			BufferedImage mote = image(helper, PARTICLES + "soul_mote_" + i + ".png");
			BufferedImage wisp = image(helper, PARTICLES + "soul_puff_" + i + ".png");
			palette(mote, "mote " + i, faults);
			palette(wisp, "wisp " + i, faults);
			int motePixels = visible(mote);
			int wispPixels = visible(wisp);
			if (motePixels > 4 || wispPixels > 16) {
				faults.add("mote " + i + " has " + motePixels + " pixels and wisp " + i + " " + wispPixels
						+ "; they stay sparse, at most 4 and 16");
			}
		}
		helper.assertTrue(faults.isEmpty(), "The soul's art leaves its gold or crowds its motes: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulLightIsASteppedGlowWithoutSunOrStar(GameTestHelper helper) {
		BufferedImage atlas = image(helper, ASSETS + SoulAscensionLook.ATLAS_PATH);
		List<String> faults = new ArrayList<>();
		for (int frame = 0; frame < FRAMES; frame++) {
			int u = frame * CELL;
			String source = "light source frame " + frame;
			int[] box = extent(atlas, u, SoulAscensionLook.SOURCE_ROW);
			if (box[0] < box[1]) {
				faults.add(source + " is " + box[0] + "x" + box[1] + " texels, taller than wide");
			}
			for (int y = CELL / 2 - 1; y <= CELL / 2; y++) {
				for (int x = CELL / 2 - 1; x <= CELL / 2; x++) {
					int argb = atlas.getRGB(u + x, SoulAscensionLook.SOURCE_ROW + y);
					if (alpha(argb) < 240 || red(argb) < 250 || green(argb) < 240 || blue(argb) < 220) {
						faults.add(source + ": its heart at " + x + "," + y + " is " + Integer.toHexString(argb)
								+ ", not an opaque white-gold");
					}
				}
			}
			double[] rings = concentric(atlas, u, SoulAscensionLook.SOURCE_ROW, 1.0D, 1.0D, 2.0D, source, faults);
			int lastFull = -1;
			int steps = 0;
			for (int ring = 0; ring < rings.length; ring++) {
				lastFull = rings[ring] >= 250.0D ? ring : lastFull;
				steps += rings[ring] > 4.0D && rings[ring] < 250.0D ? 1 : 0;
			}
			if (lastFull > 1 || steps < 4) {
				faults.add(source + ": full light out to ring " + lastFull + " of 2 texels, then " + steps
						+ " steps; a small heart (rings 0-1) that thins out in 4 or more steps, not a disc");
			}

			String glow = "soul glow frame " + frame;
			box = extent(atlas, u, SoulAscensionLook.GLOW_ROW);
			if (box[1] * 10 < box[0] * 14) {
				faults.add(glow + " is " + box[0] + "x" + box[1] + " texels; it stands round the body, 1.4 times"
						+ " as tall as wide or more");
			}
			int opaque = 0;
			for (int y = 0; y < CELL; y++) {
				for (int x = 0; x < CELL; x++) {
					opaque += alpha(atlas.getRGB(u + x, SoulAscensionLook.GLOW_ROW + y)) > 240 ? 1 : 0;
				}
			}
			if (opaque > 0) {
				faults.add(glow + " has " + opaque + " near opaque pixels; it is a veil behind the body");
			}
			concentric(atlas, u, SoulAscensionLook.GLOW_ROW, 8.0D, 14.0D, 0.2D, glow, faults);
		}
		helper.assertTrue(faults.isEmpty(), "The soul's light is not a quiet stepped glow: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulCloudsAreFullOfFineGrainsLitFromBelow(GameTestHelper helper) {
		BufferedImage atlas = image(helper, ASSETS + SoulAscensionLook.ATLAS_PATH);
		List<String> faults = new ArrayList<>();
		for (int cell = 0; cell < CLOUD_CELLS; cell++) {
			int u = (cell % 4) * CELL;
			int v = SoulAscensionLook.CLOUD_ROW + (cell / 4) * CLOUD_HEIGHT;
			int visible = 0;
			int translucent = 0;
			int gaps = 0;
			int burnt = 0;
			int onEdge = 0;
			int[] heart = new int[2];
			int[] rim = new int[2];
			Map<Integer, Integer> colours = new HashMap<>();
			int columns = 0;
			double topLuma = 0.0D;
			double bottomLuma = 0.0D;
			for (int x = 0; x < CELL; x++) {
				int top = -1;
				int bottom = -1;
				for (int y = 0; y < CLOUD_HEIGHT; y++) {
					// the heart and the rim of the cell, on an ellipse round its middle
					double e = Math.hypot((x + 0.5D - CELL / 2.0D) / (CELL / 2.0D),
							(y + 0.5D - CLOUD_HEIGHT / 2.0D) / (CLOUD_HEIGHT / 2.0D));
					int[] region = e < 0.5D ? heart : e >= 0.8D && e < 1.1D ? rim : null;
					int argb = atlas.getRGB(u + x, v + y);
					boolean seen = alpha(argb) > 0;
					if (region != null) {
						region[0] += seen ? 1 : 0;
						region[1]++;
					}
					if (!seen) {
						gaps += neighbours(atlas, u, v, x, y) >= 3 ? 1 : 0;
						continue;
					}
					top = top < 0 ? y : top;
					bottom = y;
					visible++;
					translucent += alpha(argb) < 255 ? 1 : 0;
					burnt += (argb & 0xFFFFFF) == BURNT_AMBER ? 1 : 0;
					onEdge += x == 0 || x == CELL - 1 || y == 0 || y == CLOUD_HEIGHT - 1 ? 1 : 0;
					colours.merge(argb & 0xFFFFFF, 1, Integer::sum);
				}
				if (top >= 0) {
					columns++;
					topLuma += luma(atlas.getRGB(u + x, v + top));
					bottomLuma += luma(atlas.getRGB(u + x, v + bottom));
				}
			}
			String name = "cloud cell " + cell + " at " + u + "," + v;
			if (columns == 0) {
				faults.add(name + " is empty");
				continue;
			}
			int area = CELL * CLOUD_HEIGHT;
			if (visible * 4 < area || visible * 5 > area * 4) {
				faults.add(name + ": " + visible + " of " + area + " pixels; a full cloud covers a quarter of its cell or"
						+ " more, and 4/5 at most");
			}
			double heartShare = (double) heart[0] / heart[1];
			double rimShare = (double) rim[0] / rim[1];
			if (heartShare < 0.6D || heartShare > 0.92D || rimShare * 3.0D > heartShare) {
				faults.add(String.format("%s: %.2f of its heart and %.2f of its rim in grains; the heart 0.6 to 0.92 full,"
						+ " the rim a third of that at most", name, heartShare, rimShare));
			}
			if (gaps * 8 < visible || translucent * 10 < visible) {
				faults.add(name + ": " + gaps + " gaps among " + visible + " grains, " + translucent + " translucent; a"
						+ " crowd of grains with a gap per 8 grains or more and a tenth or more translucent, not a solid mass");
			}
			int steps = 0;
			for (int count : colours.values()) {
				steps += count * 20 >= visible ? 1 : 0;
			}
			if (steps < 3 || burnt > 0 || onEdge > 0) {
				faults.add(name + ": " + steps + " steps of gold, " + burnt + " burnt amber grains, " + onEdge + " grains on"
						+ " the cell's edge; 3 steps or more, none dark as an outline, none cut by the quad's edge");
			}
			topLuma /= columns;
			bottomLuma /= columns;
			if (bottomLuma < topLuma + 16.0D) {
				faults.add(String.format("%s: its lowest grains are lit %.1f, its highest %.1f; lit from below, the"
						+ " lowest are brighter by 16 or more", name, bottomLuma, topLuma));
			}
		}
		helper.assertTrue(faults.isEmpty(), "The soul's clouds are not full clouds of fine gold grains lit from below: "
				+ faults);
		helper.succeed();
	}

	/**
	 * Mean alpha of the rings of a 32 texel cell round its middle (radius scaled by {@code sx}, {@code sy}; rings
	 * {@code width} wide), noting where the light does not fall off outward, gathers into rays, or ends in an edge.
	 */
	private static double[] concentric(BufferedImage atlas, int u, int v, double sx, double sy, double width,
			String name, List<String> faults) {
		double half = CELL / 2.0D;
		int count = (int) (Math.hypot(half / sx, half / sy) / width) + 1;
		long[][] sums = new long[count][SECTORS];
		int[][] pixels = new int[count][SECTORS];
		for (int y = 0; y < CELL; y++) {
			for (int x = 0; x < CELL; x++) {
				double dx = (x + 0.5D - half) / sx;
				double dy = (y + 0.5D - half) / sy;
				int ring = (int) (Math.hypot(dx, dy) / width);
				int sector = (int) ((Math.atan2(dy, dx) + Math.PI) / (2.0D * Math.PI) * SECTORS) % SECTORS;
				sums[ring][sector] += alpha(atlas.getRGB(u + x, v + y));
				pixels[ring][sector]++;
			}
		}
		double[] means = new double[count];
		int outermost = -1;
		for (int ring = 0; ring < count; ring++) {
			long sum = 0;
			int n = 0;
			for (int sector = 0; sector < SECTORS; sector++) {
				sum += sums[ring][sector];
				n += pixels[ring][sector];
			}
			means[ring] = n > 0 ? (double) sum / n : 0.0D;
			outermost = means[ring] > 0.0D ? ring : outermost;
			if (ring > 0 && means[ring] > means[ring - 1] + 2.0D) {
				faults.add(String.format("%s: ring %d is lit %.1f, more than ring %d within it (%.1f); a rim or a band",
						name, ring, means[ring], ring - 1, means[ring - 1]));
			}
			if (means[ring] < 32.0D) {
				continue;
			}
			for (int sector = 0; sector < SECTORS; sector++) {
				double mean = pixels[ring][sector] > 0 ? (double) sums[ring][sector] / pixels[ring][sector] : 0.0D;
				if (mean < RAY_SHARE * means[ring]) {
					faults.add(String.format("%s: sector %d of ring %d is lit %.1f against the ring's %.1f; rays",
							name, sector, ring, mean, means[ring]));
				}
			}
		}
		if (outermost < 0) {
			faults.add(name + " is empty");
		}
		else if (means[outermost] > FAINT_EDGE) {
			faults.add(String.format("%s: its outermost ring %d is still lit %.1f; it ends in an edge instead of"
					+ " fading out", name, outermost, means[outermost]));
		}
		return means;
	}

	private static void palette(BufferedImage image, String name, List<String> faults) {
		int wrong = 0;
		String first = null;
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int argb = image.getRGB(x, y);
				if (alpha(argb) > 0 && !GOLD_PALETTE.contains(argb & 0xFFFFFF)) {
					wrong++;
					first = first == null ? x + "," + y + " " + Integer.toHexString(argb & 0xFFFFFF) : first;
				}
			}
		}
		if (wrong > 0) {
			faults.add(name + ": " + wrong + " pixels outside SPEC's gold palette, first at " + first);
		}
	}

	// grains beside a texel of a cloud cell, of its four sides: three or four round an empty texel make a gap in the cloud
	private static int neighbours(BufferedImage atlas, int u, int v, int x, int y) {
		int n = 0;
		for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
			int nx = x + side[0];
			int ny = y + side[1];
			n += nx >= 0 && nx < CELL && ny >= 0 && ny < CLOUD_HEIGHT && alpha(atlas.getRGB(u + nx, v + ny)) > 0 ? 1 : 0;
		}
		return n;
	}

	// the visible texels' width and height in a 32 texel cell
	private static int[] extent(BufferedImage atlas, int u, int v) {
		int minX = CELL;
		int maxX = -1;
		int minY = CELL;
		int maxY = -1;
		for (int y = 0; y < CELL; y++) {
			for (int x = 0; x < CELL; x++) {
				if (alpha(atlas.getRGB(u + x, v + y)) > 0) {
					minX = Math.min(minX, x);
					maxX = Math.max(maxX, x);
					minY = Math.min(minY, y);
					maxY = Math.max(maxY, y);
				}
			}
		}
		return maxX < 0 ? new int[] {0, 0} : new int[] {maxX - minX + 1, maxY - minY + 1};
	}

	private static int visible(BufferedImage image) {
		int n = 0;
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				n += alpha(image.getRGB(x, y)) > 0 ? 1 : 0;
			}
		}
		return n;
	}

	private static double luma(int argb) {
		return 0.299D * red(argb) + 0.587D * green(argb) + 0.114D * blue(argb);
	}

	private static int alpha(int argb) {
		return argb >>> 24;
	}

	private static int red(int argb) {
		return argb >> 16 & 0xFF;
	}

	private static int green(int argb) {
		return argb >> 8 & 0xFF;
	}

	private static int blue(int argb) {
		return argb & 0xFF;
	}

	private static BufferedImage image(GameTestHelper helper, String resource) {
		try (InputStream in = SoulAscensionArtGameTests.class.getResourceAsStream(resource)) {
			helper.assertTrue(in != null, "Missing texture " + resource);
			BufferedImage image = ImageIO.read(in);
			helper.assertTrue(image != null, "Unreadable texture " + resource);
			return image;
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + resource, e);
		}
	}
}
