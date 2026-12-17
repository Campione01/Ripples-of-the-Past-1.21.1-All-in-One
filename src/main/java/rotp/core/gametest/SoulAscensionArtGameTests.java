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
import rotp.core.subsystems.soul.SoulAscensionLook.Cell;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The golden ascension's pixel art against Neon's art guide (GUIDE B.1 to B.4, D.2), read from the textures the client
 * draws at SoulAscensionLook's cells: every texel in GUIDE's five golds; the light at the opening a round glow in GUIDE's
 * four steps and the soul's glow an upright ellipse in its three, without rays; the cloud sheets solid inside, in gold
 * tones lit from above, with no hole in them and loose only along their rim (the holes turned black against the night
 * sky); the veil thinning out toward the ground; the filaments a white-gold core tapered at both ends; motes of a few
 * texels and grains of mist of three to six. The light's cells are stored premultiplied by their alpha, as the light's
 * screen blending (SoulLightRenderType) takes them: their texels are read back to the gold they were painted in. The
 * glow atlas, the light the clouds give off as they fade, is their cells premultiplied and nothing else.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulAscensionArtGameTests {
	private static final String BATCH = "soul_art";
	private static final String ASSETS = "/assets/" + JojoMod.MOD_ID + "/";
	private static final String PARTICLES = ASSETS + "textures/particle/soul/";
	private static final int FRAMES = 4;
	private static final int SECTORS = 8;
	// a well lit ring with a sector under this share of its mean alpha has rays, or gaps between them
	private static final double RAY_SHARE = 0.25D;
	private static final int IVORY = 0xFFFDF2;
	private static final int CREAM = 0xFFF5B8;
	private static final int GOLD = 0xFFE156;
	private static final int HONEY = 0xF5B82E;
	private static final int AMBER = 0xDF9218;
	private static final Set<Integer> GOLD_PALETTE = Set.of(IVORY, CREAM, GOLD, HONEY, AMBER);
	private static final Set<Integer> CLOUD_TONES = Set.of(CREAM, GOLD, HONEY, AMBER);
	// GUIDE D.2: the inner part of a sheet shows at 0.65 or more
	private static final int SOLID = 166;
	private static final Set<Cell> LIGHT_CELLS = Set.of(Cell.GLOW, Cell.GLOW_RESOLVE_UP, Cell.SOURCE,
			Cell.SOURCE_RESOLVE_UP, Cell.SOURCE_BACK, Cell.VEIL, Cell.FILAMENT_0, Cell.FILAMENT_1, Cell.FILAMENT_2,
			Cell.FILAMENT_3);
	private static final Set<Cell> CLOUD_CELLS = Set.of(Cell.CLOUD_0, Cell.CLOUD_1, Cell.CLOUD_2, Cell.CLOUD_BRIGHT_0,
			Cell.CLOUD_BRIGHT_1, Cell.CLOUD_BRIGHT_2, Cell.CURTAIN_0, Cell.CURTAIN_1, Cell.CURTAIN_BRIGHT_0,
			Cell.CURTAIN_BRIGHT_1, Cell.WISP_0, Cell.WISP_1);

	/** A step of a stepped glow: colour, alpha (0-255), radius band and the share of its texels shown. */
	private record Step(int rgb, int alpha, double from, double to, double minShare, double maxShare) {}

	// GUIDE B.3.1, radii in texels from the middle of the 32 texel cell
	private static final List<Step> SOURCE_STEPS = List.of(new Step(IVORY, 224, 0.0D, 4.5D, 1.0D, 1.0D),
			new Step(CREAM, 158, 4.5D, 8.5D, 0.75D, 0.95D), new Step(GOLD, 82, 8.5D, 12.5D, 0.4D, 0.6D),
			new Step(HONEY, 36, 12.5D, 15.5D, 0.1D, 0.3D));
	// GUIDE B.3.2, radii of the upright ellipse of the 24 by 32 texel cell, 1 at its edge
	private static final List<Step> GLOW_STEPS = List.of(new Step(IVORY, 107, 0.0D, 0.36D, 1.0D, 1.0D),
			new Step(CREAM, 66, 0.36D, 0.66D, 0.6D, 0.9D), new Step(GOLD, 36, 0.66D, 1.0D, 0.4D, 0.6D));

	private SoulAscensionArtGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulArtKeepsTheGuidesGoldsWithSmallMotes(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		palette(image(helper, ASSETS + SoulAscensionLook.ATLAS_PATH), "the atlas", true, faults);
		for (int i = 0; i < FRAMES; i++) {
			BufferedImage mote = image(helper, PARTICLES + "soul_mote_" + i + ".png");
			BufferedImage dust = image(helper, PARTICLES + "soul_puff_" + i + ".png");
			palette(mote, "mote " + i, false, faults);
			palette(dust, "grains of mist " + i, false, faults);
			int[] box = extent(mote, 0, 0, mote.getWidth(), mote.getHeight());
			int grains = visible(dust);
			if (mote.getWidth() != 8 || box[0] > 3 || box[1] > 3 || visible(mote) == 0) {
				faults.add("mote " + i + " is " + box[0] + "x" + box[1] + " texels of " + mote.getWidth()
						+ "; a point of 1 to 3 texels on an 8 texel canvas");
			}
			if (dust.getWidth() != 8 || grains < 3 || grains > 6) {
				faults.add("grains of mist " + i + ": " + grains + " texels of " + dust.getWidth()
						+ "; 3 to 6 loose texels on an 8 texel canvas");
			}
		}
		helper.assertTrue(faults.isEmpty(), "The soul's art leaves GUIDE's golds or crowds its motes: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulLightIsARoundSteppedGlowWithoutSunOrStar(GameTestHelper helper) {
		BufferedImage atlas = image(helper, ASSETS + SoulAscensionLook.ATLAS_PATH);
		List<String> faults = new ArrayList<>();
		steps(atlas, Cell.SOURCE, SOURCE_STEPS, 1.0D, 1.0D, "the light", faults);
		rays(atlas, Cell.SOURCE, 1.0D, 1.0D, 2.0D, "the light", faults);
		rays(atlas, Cell.SOURCE_RESOLVE_UP, 1.0D, 1.0D, 2.0D, "the resolve-up's light", faults);
		rays(atlas, Cell.SOURCE_BACK, 1.0D, 1.0D, 2.0D, "the light's backing", faults);
		steps(atlas, Cell.GLOW, GLOW_STEPS, Cell.GLOW.width / 2.0D, Cell.GLOW.height / 2.0D, "the soul's glow", faults);
		rays(atlas, Cell.GLOW, 0.75D, 1.0D, 2.0D, "the soul's glow", faults);
		rays(atlas, Cell.GLOW_RESOLVE_UP, 0.75D, 1.0D, 2.0D, "the resolve-up's glow", faults);
		int heart = count(atlas, Cell.SOURCE, IVORY);
		int fullHeart = count(atlas, Cell.SOURCE_RESOLVE_UP, IVORY);
		int glowHeart = count(atlas, Cell.GLOW, IVORY);
		int fullGlowHeart = count(atlas, Cell.GLOW_RESOLVE_UP, IVORY);
		if (fullHeart <= heart || fullGlowHeart <= glowHeart) {
			faults.add("white-gold hearts of the light and the glow: " + heart + " and " + glowHeart + " texels, in the"
					+ " resolve-up " + fullHeart + " and " + fullGlowHeart + "; the resolve-up's are wider");
		}
		int[] glow = extent(atlas, Cell.GLOW.u, Cell.GLOW.v, Cell.GLOW.width, Cell.GLOW.height);
		if (glow[1] * 4 < glow[0] * 5) {
			faults.add("the soul's glow is " + glow[0] + "x" + glow[1] + " texels; it stands round the body, taller than"
					+ " wide");
		}
		for (Cell cell : new Cell[] {Cell.GLOW, Cell.GLOW_RESOLVE_UP, Cell.SOURCE_BACK}) {
			int strongest = 0;
			for (int y = 0; y < cell.height; y++) {
				for (int x = 0; x < cell.width; x++) {
					strongest = Math.max(strongest, alpha(atlas.getRGB(cell.u + x, cell.v + y)));
				}
			}
			if (strongest > (cell == Cell.SOURCE_BACK ? 64 : 128)) {
				faults.add(cell + " has a texel of alpha " + strongest + "; it is a thin veil of light");
			}
		}
		helper.assertTrue(faults.isEmpty(), "The soul's light is not GUIDE's quiet stepped glow: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulCloudsAreSolidInsideAndLooseAtTheRim(GameTestHelper helper) {
		BufferedImage atlas = image(helper, ASSETS + SoulAscensionLook.ATLAS_PATH);
		List<String> faults = new ArrayList<>();
		Cell[][] sheets = {{Cell.CLOUD_0, Cell.CLOUD_BRIGHT_0}, {Cell.CLOUD_1, Cell.CLOUD_BRIGHT_1},
				{Cell.CLOUD_2, Cell.CLOUD_BRIGHT_2}, {Cell.CURTAIN_0, Cell.CURTAIN_BRIGHT_0},
				{Cell.CURTAIN_1, Cell.CURTAIN_BRIGHT_1}};
		for (Cell[] pair : sheets) {
			double normal = sheet(atlas, pair[0], 16.0D, true, faults);
			double bright = sheet(atlas, pair[1], 8.0D, true, faults);
			boolean sameShape = true;
			for (int y = 0; y < pair[0].height && sameShape; y++) {
				for (int x = 0; x < pair[0].width; x++) {
					if (alpha(atlas.getRGB(pair[0].u + x, pair[0].v + y)) != alpha(atlas.getRGB(pair[1].u + x, pair[1].v + y))) {
						sameShape = false;
						break;
					}
				}
			}
			if (!sameShape || bright < normal + 10.0D) {
				faults.add(String.format("%s is lit %.1f against %s's %.1f%s; the brighter sheet is the same cloud, lit"
						+ " 10 or more higher", pair[1], bright, pair[0], normal, sameShape ? "" : " and has another shape"));
			}
		}
		for (Cell wisp : new Cell[] {Cell.WISP_0, Cell.WISP_1}) {
			sheet(atlas, wisp, 16.0D, false, faults);
			int middle = rowTexels(atlas, wisp, wisp.height / 2 - 1) + rowTexels(atlas, wisp, wisp.height / 2);
			int ends = rowTexels(atlas, wisp, 1) + rowTexels(atlas, wisp, wisp.height - 2);
			if (ends >= middle) {
				faults.add(wisp + ": " + ends + " texels across its ends, " + middle + " across its middle; a strand"
						+ " tapered at both ends");
			}
		}
		helper.assertTrue(faults.isEmpty(), "The soul's clouds are not solid inside and loose at the rim: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulCloudGlowIsTheCloudsPremultiplied(GameTestHelper helper) {
		BufferedImage atlas = image(helper, ASSETS + SoulAscensionLook.ATLAS_PATH);
		BufferedImage glow = image(helper, ASSETS + SoulAscensionLook.GLOW_ATLAS_PATH);
		List<String> faults = new ArrayList<>();
		if (glow.getWidth() != atlas.getWidth() || glow.getHeight() != atlas.getHeight()) {
			faults.add("the glow atlas is " + glow.getWidth() + "x" + glow.getHeight() + "; the atlas's size");
		}
		int shown = 0;
		int stray = 0;
		List<String> wrong = new ArrayList<>();
		for (int y = 0; y < Math.min(glow.getHeight(), atlas.getHeight()); y++) {
			for (int x = 0; x < Math.min(glow.getWidth(), atlas.getWidth()); x++) {
				int argb = glow.getRGB(x, y);
				if (!inCells(CLOUD_CELLS, x, y)) {
					stray += alpha(argb) > 0 ? 1 : 0;
					continue;
				}
				int painted = atlas.getRGB(x, y);
				int a = alpha(painted);
				shown += a > 0 ? 1 : 0;
				if (alpha(argb) != a || a > 0 && (argb & 0xFFFFFF) != premultiplied(painted & 0xFFFFFF, a)) {
					if (wrong.size() < 3) {
						wrong.add(String.format("%d,%d: %08x for %08x", x, y, argb, painted));
					}
					else if (wrong.size() == 3) {
						wrong.add("...");
					}
				}
			}
		}
		if (shown == 0 || stray > 0 || !wrong.isEmpty()) {
			faults.add(shown + " cloud texels; " + stray + " texels outside the cloud, curtain and strand cells; "
					+ (wrong.isEmpty() ? "none" : wrong) + " unlike the atlas's texel premultiplied");
		}
		helper.assertTrue(faults.isEmpty(), "The clouds' glow atlas is not their cells premultiplied: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulSkyLightIsAFaintVeilAndThinFilaments(GameTestHelper helper) {
		BufferedImage atlas = image(helper, ASSETS + SoulAscensionLook.ATLAS_PATH);
		List<String> faults = new ArrayList<>();
		int[] previousCore = null;
		for (int frame = 0; frame < FRAMES; frame++) {
			Cell cell = Cell.filament(frame);
			String name = "filament frame " + frame;
			int[] core = new int[cell.height];
			int middle = 0;
			int tips = 0;
			for (int y = 0; y < cell.height; y++) {
				int row = 0;
				for (int x = 0; x < cell.width; x++) {
					int argb = atlas.getRGB(cell.u + x, cell.v + y);
					if (alpha(argb) == 0) {
						continue;
					}
					row += alpha(argb);
					int rgb = lightColour(argb);
					if (rgb != IVORY && rgb != CREAM && rgb != GOLD || x == 0 || x == cell.width - 1) {
						faults.add(name + ": texel " + x + "," + y + " " + Integer.toHexString(rgb) + "; white-gold, cream"
								+ " and gold only, clear of the strip's sides");
					}
					if ((x == 3 || x == 4) && rgb == IVORY) {
						core[y] += alpha(argb);
					}
				}
				if (y >= 12 && y < 20) {
					middle += row;
				}
				if (y < 2 || y >= cell.height - 2) {
					tips += row;
				}
				if (y >= 6 && y < cell.height - 6 && core[y] == 0) {
					faults.add(name + ": row " + y + " has no white-gold core in texels 3 and 4");
				}
			}
			// a tip row holds 0.6 of a middle row at most
			if (tips * 10 > middle * 3) {
				faults.add(name + ": its four tip rows hold " + tips + " alpha against " + middle + " over eight middle"
						+ " rows; it tapers at both ends");
			}
			if (previousCore != null) {
				boolean steps = true;
				for (int y = 7; y < cell.height - 7; y++) {
					steps &= core[y] == previousCore[y - 1];
				}
				if (!steps) {
					faults.add(name + ": its core's pulse does not step one texel down from frame " + (frame - 1));
				}
			}
			previousCore = core;
		}
		Cell veil = Cell.VEIL;
		double middleShare = rowShare(atlas, veil, 8, 20);
		double footShare = rowShare(atlas, veil, 23, veil.height);
		double lastShare = rowShare(atlas, veil, veil.height - 3, veil.height);
		for (int y = 0; y < veil.height; y++) {
			for (int x = 0; x < veil.width; x++) {
				int argb = atlas.getRGB(veil.u + x, veil.v + y);
				int rgb = lightColour(argb);
				if (alpha(argb) > 0 && rgb != GOLD && rgb != HONEY) {
					faults.add("the veil's texel " + x + "," + y + " is " + Integer.toHexString(rgb) + "; gold and honey");
					y = veil.height;
					break;
				}
			}
		}
		if (middleShare < 0.85D || footShare > middleShare * 0.75D || lastShare > 0.3D) {
			faults.add(String.format("the veil fills %.2f of its middle rows, %.2f of its lowest 28%% and %.2f of its"
					+ " last three; it thins out toward the ground, under 0.3 at its foot", middleShare, footShare, lastShare));
		}
		helper.assertTrue(faults.isEmpty(), "The soul's sky light is not a faint veil and thin filaments: " + faults);
		helper.succeed();
	}

	/**
	 * Checks a cloud sheet: no hole closed in by its texels; within two texels of its outside only, translucent texels;
	 * 65% of its texels or more solid, in cloud tones lit from above; a soft rim with loose points; nothing on the cell's
	 * edge. Returns its mean luma.
	 */
	private static double sheet(BufferedImage atlas, Cell cell, double litFromAbove, boolean full, List<String> faults) {
		int w = cell.width;
		int h = cell.height;
		int[][] a = new int[h][w];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				a[y][x] = alpha(atlas.getRGB(cell.u + x, cell.v + y));
			}
		}
		// the outside: transparent texels reached from the cell's border through transparent texels
		boolean[][] outside = new boolean[h][w];
		List<int[]> stack = new ArrayList<>();
		for (int x = 0; x < w; x++) {
			stack.add(new int[] {x, 0});
			stack.add(new int[] {x, h - 1});
		}
		for (int y = 0; y < h; y++) {
			stack.add(new int[] {0, y});
			stack.add(new int[] {w - 1, y});
		}
		while (!stack.isEmpty()) {
			int[] p = stack.remove(stack.size() - 1);
			int x = p[0];
			int y = p[1];
			if (x >= 0 && x < w && y >= 0 && y < h && !outside[y][x] && a[y][x] == 0) {
				outside[y][x] = true;
				stack.add(new int[] {x + 1, y});
				stack.add(new int[] {x - 1, y});
				stack.add(new int[] {x, y + 1});
				stack.add(new int[] {x, y - 1});
			}
		}
		int[][] depth = depths(outside, w, h);
		int visible = 0;
		int solid = 0;
		int enclosed = 0;
		int deepSoft = 0;
		int rim = 0;
		int softRim = 0;
		int notches = 0;
		int onEdge = 0;
		double luma = 0.0D;
		Map<Integer, Integer> tones = new HashMap<>();
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int argb = atlas.getRGB(cell.u + x, cell.v + y);
				if (a[y][x] == 0) {
					enclosed += outside[y][x] ? 0 : 1;
					int seen = 0;
					for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
						int nx = x + side[0];
						int ny = y + side[1];
						seen += nx >= 0 && nx < w && ny >= 0 && ny < h && a[ny][nx] > 0 ? 1 : 0;
					}
					notches += seen >= 2 ? 1 : 0;
					continue;
				}
				visible++;
				solid += a[y][x] >= SOLID ? 1 : 0;
				deepSoft += depth[y][x] >= 3 && a[y][x] < SOLID ? 1 : 0;
				rim += depth[y][x] == 1 ? 1 : 0;
				softRim += depth[y][x] == 1 && a[y][x] < SOLID ? 1 : 0;
				onEdge += x == 0 || y == 0 || x == w - 1 || y == h - 1 ? 1 : 0;
				luma += luma(argb);
				tones.merge(argb & 0xFFFFFF, 1, Integer::sum);
			}
		}
		String name = cell.toString();
		if (visible == 0) {
			faults.add(name + " is empty");
			return 0.0D;
		}
		if (enclosed > 0 || deepSoft > 0) {
			faults.add(name + ": " + enclosed + " transparent texels closed in by the cloud, " + deepSoft + " translucent"
					+ " texels deeper than its outer two; GUIDE allows neither, they show the night sky through the cloud");
		}
		if (full && (solid * 100 < visible * 65 || visible * 2 < w * h)) {
			faults.add(name + ": " + solid + " of " + visible + " texels solid (alpha 0.65 or more), " + visible + " of "
					+ w * h + " shown; 65% or more solid, a sheet half full or more");
		}
		if (softRim * 10 < rim * 6 || notches * 16 < visible || onEdge > 0) {
			faults.add(name + ": " + softRim + " of its " + rim + " outermost texels translucent, " + notches + " loose"
					+ " notches, " + onEdge + " texels on the cell's edge; a soft rim of loose points, none cut by the quad");
		}
		int amber = tones.getOrDefault(AMBER, 0);
		int steps = 0;
		for (Map.Entry<Integer, Integer> tone : tones.entrySet()) {
			if (!CLOUD_TONES.contains(tone.getKey())) {
				faults.add(name + ": " + tone.getValue() + " texels of " + Integer.toHexString(tone.getKey())
						+ "; clouds keep to cream, gold, honey and amber");
			}
			steps += tone.getValue() * 20 >= visible ? 1 : 0;
		}
		if (steps < 3 || amber * 100 > visible * 15) {
			faults.add(name + ": " + steps + " tones of 5% or more, " + amber + " of " + visible + " texels amber; three"
					+ " tones or more, amber 15% at most");
		}
		double top = 0.0D;
		double bottom = 0.0D;
		int columns = 0;
		for (int x = 0; x < w; x++) {
			int first = -1;
			int last = -1;
			for (int y = 0; y < h; y++) {
				if (a[y][x] >= SOLID) {
					first = first < 0 ? y : first;
					last = y;
				}
			}
			if (first >= 0) {
				columns++;
				top += luma(atlas.getRGB(cell.u + x, cell.v + first));
				bottom += luma(atlas.getRGB(cell.u + x, cell.v + last));
			}
		}
		if (columns > 0 && top / columns < bottom / columns + litFromAbove) {
			faults.add(String.format("%s: its solid tops are lit %.1f, its solid bellies %.1f; lit from above, the tops"
					+ " brighter by %.0f or more", name, top / columns, bottom / columns, litFromAbove));
		}
		return luma / visible;
	}

	// 4-neighbour steps from each texel to the nearest outside texel or the cell's border (1 next to it)
	private static int[][] depths(boolean[][] outside, int w, int h) {
		int[][] depth = new int[h][w];
		List<int[]> frontier = new ArrayList<>();
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				depth[y][x] = outside[y][x] ? 0 : Integer.MAX_VALUE;
				if (outside[y][x]) {
					frontier.add(new int[] {x, y});
				}
			}
		}
		for (int x = 0; x < w; x++) {
			frontier.add(new int[] {x, -1});
			frontier.add(new int[] {x, h});
		}
		for (int y = 0; y < h; y++) {
			frontier.add(new int[] {-1, y});
			frontier.add(new int[] {w, y});
		}
		for (int level = 1; !frontier.isEmpty(); level++) {
			List<int[]> next = new ArrayList<>();
			for (int[] p : frontier) {
				for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
					int nx = p[0] + side[0];
					int ny = p[1] + side[1];
					if (nx >= 0 && nx < w && ny >= 0 && ny < h && depth[ny][nx] > level) {
						depth[ny][nx] = level;
						next.add(new int[] {nx, ny});
					}
				}
			}
			frontier = next;
		}
		return depth;
	}

	/**
	 * Checks a stepped glow against its steps: every texel one of the steps' colour and alpha, inside its band (radius
	 * scaled by {@code sx}, {@code sy} about the cell's middle), each band as full as its step says.
	 */
	private static void steps(BufferedImage atlas, Cell cell, List<Step> steps, double sx, double sy, String name,
			List<String> faults) {
		int[] shown = new int[steps.size()];
		int[] texels = new int[steps.size()];
		int stray = 0;
		for (int y = 0; y < cell.height; y++) {
			for (int x = 0; x < cell.width; x++) {
				double r = Math.hypot((x + 0.5D - cell.width / 2.0D) / sx, (y + 0.5D - cell.height / 2.0D) / sy);
				int band = -1;
				for (int i = 0; i < steps.size(); i++) {
					band = r >= steps.get(i).from() && r < steps.get(i).to() ? i : band;
				}
				int argb = atlas.getRGB(cell.u + x, cell.v + y);
				if (band >= 0) {
					texels[band]++;
				}
				if (alpha(argb) == 0) {
					continue;
				}
				Step step = band >= 0 ? steps.get(band) : null;
				if (step == null || lightColour(argb) != step.rgb() || Math.abs(alpha(argb) - step.alpha()) > 1) {
					if (stray++ == 0) {
						faults.add(String.format("%s: texel %d,%d is %s alpha %d at radius %.2f, not its step's %s", name,
								x, y, Integer.toHexString(lightColour(argb)), alpha(argb), r,
								step == null ? "(none)" : Integer.toHexString(step.rgb()) + " alpha " + step.alpha()));
					}
					continue;
				}
				shown[band]++;
			}
		}
		for (int i = 0; i < steps.size(); i++) {
			double share = texels[i] > 0 ? (double) shown[i] / texels[i] : 0.0D;
			if (share < steps.get(i).minShare() - 1.0E-9D || share > steps.get(i).maxShare() + 1.0E-9D) {
				faults.add(String.format("%s: step %d (%s) fills %.2f of its band; GUIDE's is %.2f to %.2f", name, i + 1,
						Integer.toHexString(steps.get(i).rgb()), share, steps.get(i).minShare(), steps.get(i).maxShare()));
			}
		}
		if (stray > 1) {
			faults.add(name + ": " + stray + " texels off their steps in all");
		}
	}

	/** Notes where a glow's rings gather into rays, grow outward into a rim, or end in an edge. */
	private static void rays(BufferedImage atlas, Cell cell, double sx, double sy, double width, String name,
			List<String> faults) {
		double cx = cell.width / 2.0D;
		double cy = cell.height / 2.0D;
		int count = (int) (Math.hypot(cx / sx, cy / sy) / width) + 1;
		long[][] sums = new long[count][SECTORS];
		int[][] pixels = new int[count][SECTORS];
		for (int y = 0; y < cell.height; y++) {
			for (int x = 0; x < cell.width; x++) {
				double dx = (x + 0.5D - cx) / sx;
				double dy = (y + 0.5D - cy) / sy;
				int ring = (int) (Math.hypot(dx, dy) / width);
				int sector = (int) ((Math.atan2(dy, dx) + Math.PI) / (2.0D * Math.PI) * SECTORS) % SECTORS;
				sums[ring][sector] += alpha(atlas.getRGB(cell.u + x, cell.v + y));
				pixels[ring][sector]++;
			}
		}
		int outermost = -1;
		double[] means = new double[count];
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
			if (means[ring] < 24.0D) {
				continue;
			}
			for (int sector = 0; sector < SECTORS; sector++) {
				double mean = pixels[ring][sector] > 0 ? (double) sums[ring][sector] / pixels[ring][sector] : 0.0D;
				if (mean < RAY_SHARE * means[ring]) {
					faults.add(String.format("%s: sector %d of ring %d is lit %.1f against the ring's %.1f; rays", name,
							sector, ring, mean, means[ring]));
				}
			}
		}
		if (outermost < 0) {
			faults.add(name + " is empty");
		}
		else if (means[outermost] > 24.0D) {
			faults.add(String.format("%s: its outermost ring %d is still lit %.1f; it ends in an edge instead of fading"
					+ " out", name, outermost, means[outermost]));
		}
	}

	private static void palette(BufferedImage image, String name, boolean atlas, List<String> faults) {
		int wrong = 0;
		String first = null;
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int argb = image.getRGB(x, y);
				int rgb = atlas && inLight(x, y) ? lightColour(argb) : argb & 0xFFFFFF;
				if (alpha(argb) > 0 && !GOLD_PALETTE.contains(rgb)) {
					wrong++;
					first = first == null ? x + "," + y + " " + Integer.toHexString(argb & 0xFFFFFF) : first;
				}
			}
		}
		if (wrong > 0) {
			faults.add(name + ": " + wrong + " texels outside GUIDE's five golds, first at " + first);
		}
	}

	private static int count(BufferedImage atlas, Cell cell, int rgb) {
		int n = 0;
		for (int y = 0; y < cell.height; y++) {
			for (int x = 0; x < cell.width; x++) {
				int argb = atlas.getRGB(cell.u + x, cell.v + y);
				n += alpha(argb) > 0 && lightColour(argb) == rgb ? 1 : 0;
			}
		}
		return n;
	}

	private static boolean inLight(int x, int y) {
		return inCells(LIGHT_CELLS, x, y);
	}

	private static boolean inCells(Set<Cell> cells, int x, int y) {
		for (Cell cell : cells) {
			if (x >= cell.u && x < cell.u + cell.width && y >= cell.v && y < cell.v + cell.height) {
				return true;
			}
		}
		return false;
	}

	/** The gold a light texel was painted in, read back from its premultiplied colour; the stored colour if none fits. */
	private static int lightColour(int argb) {
		int a = alpha(argb);
		for (int rgb : List.of(IVORY, CREAM, GOLD, HONEY, AMBER)) {
			if (premultiplied(rgb, a) == (argb & 0xFFFFFF)) {
				return rgb;
			}
		}
		return argb & 0xFFFFFF;
	}

	private static int premultiplied(int rgb, int a) {
		return ((rgb >> 16 & 0xFF) * a + 127) / 255 << 16 | ((rgb >> 8 & 0xFF) * a + 127) / 255 << 8
				| ((rgb & 0xFF) * a + 127) / 255;
	}

	private static int rowTexels(BufferedImage atlas, Cell cell, int y) {
		int n = 0;
		for (int x = 0; x < cell.width; x++) {
			n += alpha(atlas.getRGB(cell.u + x, cell.v + y)) > 0 ? 1 : 0;
		}
		return n;
	}

	// the share of the inner columns (all but the outermost) shown over rows [from, to)
	private static double rowShare(BufferedImage atlas, Cell cell, int from, int to) {
		int shown = 0;
		int all = 0;
		for (int y = from; y < to; y++) {
			for (int x = 1; x < cell.width - 1; x++) {
				shown += alpha(atlas.getRGB(cell.u + x, cell.v + y)) > 0 ? 1 : 0;
				all++;
			}
		}
		return (double) shown / all;
	}

	// the visible texels' width and height in a region
	private static int[] extent(BufferedImage image, int u, int v, int width, int height) {
		int minX = width;
		int maxX = -1;
		int minY = height;
		int maxY = -1;
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				if (alpha(image.getRGB(u + x, v + y)) > 0) {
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
		return 0.299D * (argb >> 16 & 0xFF) + 0.587D * (argb >> 8 & 0xFF) + 0.114D * (argb & 0xFF);
	}

	private static int alpha(int argb) {
		return argb >>> 24;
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
