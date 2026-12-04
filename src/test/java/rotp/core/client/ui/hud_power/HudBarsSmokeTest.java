package rotp.core.client.ui.hud_power;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import javax.imageio.ImageIO;

/**
 * R773 HUD bars in the unified style (owner, 12-03): a textured frame, a dark bed, light and shade in pixel blocks,
 * square corners, each bar keeping its own main colour and what changes in it. Checks the textures (sizes, cut
 * corners, the stamina gradient's hues along each bar, grey fills for the tinted bars, the scale marks and the notches
 * at them) and that the bars are still tinted and the Resolve strip is drawn from its texture.
 */
public final class HudBarsSmokeTest {
	private static final String BARS = "src/main/resources/assets/jojo_ripples/textures/hud/bars/";
	private static int checks;

	/** One bar shape: its length along the bar, its thickness, the old scale marks, the old gradient's hues. */
	private record Shape(String prefix, int length, int thickness, boolean vertical, int[] marks, int[] hues) {}

	/** Every long bar's length since the owner's "都縮短" (12-03): the mini bar's. */
	private static final int SHORT = 152;
	private static final int SHORT_VERTICAL = 77;
	private static final int[] MINI_MARKS = {15, 30, 45, 60, 75, 91, 106, 121, 136};
	private static final int[] MINI_HUES = {0, 11, 25, 39, 52, 66, 79, 93, 106, 113, 113, 112, 113, 113, 113};
	private static final int[] VERTICAL_MARKS = {15, 30, 46, 61};
	private static final int[] VERTICAL_HUES = {2, 30, 58, 85, 112, 113, 113};
	/** The exp and soul bars: ten equal cells of 14, a notch every 15 columns. */
	private static final int[] EQUAL_NOTCHES = {15, 30, 45, 60, 75, 90, 105, 120, 135};

	// Scale marks and stamina hues (every 10 steps from step 5) of the mini textures before this change (core
	// 9bce928d): the new textures keep them, the long bars now at the mini length too.
	private static final Shape[] SHAPES = {
		new Shape("bar_horizontal", SHORT, 8, false, MINI_MARKS, MINI_HUES),
		new Shape("bar_horizontal_mini", SHORT, 5, false, MINI_MARKS, MINI_HUES),
		new Shape("bar_vertical", SHORT_VERTICAL, 8, true, VERTICAL_MARKS, VERTICAL_HUES),
		new Shape("bar_vertical_mini", SHORT_VERTICAL, 5, true, VERTICAL_MARKS, VERTICAL_HUES),
	};

	private HudBarsSmokeTest() {}

	public static void main(String[] args) throws IOException {
		for (Shape shape : SHAPES) {
			verifyShape(shape);
		}
		verifyExpBar();
		verifySoulBar();
		verifyLengths();
		verifyTint();
		verifyResolveStrip();
		System.out.println("HUD bars smoke test passed (" + checks + " checks)");
	}

	private static void verifyShape(Shape s) throws IOException {
		BufferedImage empty = image(BARS + s.prefix + "_empty.png");
		BufferedImage fill = image(BARS + s.prefix + "_fill.png");
		BufferedImage stamina = image(BARS + s.prefix + "_stamina.png");
		BufferedImage scale = image(BARS + s.prefix + "_scale.png");
		for (BufferedImage im : new BufferedImage[] {empty, fill, stamina, scale}) {
			require(im.getWidth() == (s.vertical ? s.thickness : s.length) && im.getHeight() == (s.vertical ? s.length : s.thickness),
					s.prefix + ": the bar keeps its size");
		}
		int last = s.thickness - 1;
		require(along(empty, s, 0, 0) >>> 24 == 0 && along(empty, s, s.length - 1, last) >>> 24 == 0
						&& along(empty, s, 1, 0) >>> 24 == 255 && along(empty, s, 0, 1) >>> 24 == 255,
				s.prefix + ": the frame's corners are cut by one pixel and its edges are square");
		int middle = s.thickness / 2;
		for (int i = 1; i < s.length - 1; i++) {
			int bed = along(empty, s, i, middle);
			require(bed >>> 24 == 255 && light(bed) < 70, s.prefix + ": the empty bar is a dark bed at step " + i);
			int f = along(fill, s, i, middle);
			require(f >>> 24 == 0 || grey(f), s.prefix + ": the fill is grey, for the code's tint, at step " + i);
		}
		// the stamina gradient keeps its hues where they were along the bar
		for (int k = 0; k < s.hues.length; k++) {
			int step = 5 + 10 * k;
			float hue = hue(alongNotch(stamina, s, step, middle));
			float off = Math.abs(hue - s.hues[k]);
			require(Math.min(off, 360 - off) <= 14,
					s.prefix + ": the stamina colour at step " + step + " has hue " + hue + ", was " + s.hues[k]);
		}
		// the scale marks the old places, and the fill and the bed have their notch there
		int[] marked = new int[s.length];
		int n = 0;
		for (int i = 0; i < s.length; i++) {
			if (along(scale, s, i, middle) >>> 24 > 0) {
				marked[n++] = i;
			}
		}
		require(Arrays.equals(Arrays.copyOf(marked, n), s.marks),
				s.prefix + ": the scale marks " + Arrays.toString(Arrays.copyOf(marked, n)) + ", expected "
						+ Arrays.toString(s.marks));
		for (int m : s.marks) {
			require(light(along(stamina, s, m, middle)) < light(along(stamina, s, m - 3, middle))
							&& light(along(stamina, s, m, middle)) < light(along(stamina, s, m + 3, middle))
							&& light(along(empty, s, m, middle)) <= light(along(empty, s, m + 3, middle)),
					s.prefix + ": the bar has a notch at the mark " + m);
		}
	}

	private static void verifyExpBar() throws IOException {
		BufferedImage background = image(BARS + "stand_exp_bar_background.png");
		BufferedImage progress = image(BARS + "stand_exp_bar_progress.png");
		require(background.getWidth() == SHORT && background.getHeight() == 5 && progress.getWidth() == SHORT
				&& progress.getHeight() == 5, "the Stand exp bar is " + SHORT + " x 5");
		for (int x = 1; x < SHORT - 1; x++) {
			int p = progress.getRGB(x, 2);
			require(p >>> 24 == 255 && grey(p), "the exp progress is grey, for the skin's tint, at " + x);
		}
		require((background.getRGB(0, 0) >>> 24) == 0, "the exp bar's corners are cut");
		require(Arrays.equals(notches(progress), EQUAL_NOTCHES),
				"the exp bar is cut into equal cells: notches at " + Arrays.toString(notches(progress)));
	}

	/** The soul's ascent bar (ControllerSoul): drawn untinted, its olive yellow kept in bed and fill. */
	private static void verifySoulBar() throws IOException {
		BufferedImage background = image("src/main/resources/assets/jojo_ripples/textures/hud/soul_bar_background.png");
		BufferedImage progress = image("src/main/resources/assets/jojo_ripples/textures/hud/soul_bar_progress.png");
		require(background.getWidth() == SHORT && background.getHeight() == 5 && progress.getWidth() == SHORT
				&& progress.getHeight() == 5, "the soul bar is " + SHORT + " x 5");
		require((background.getRGB(0, 0) >>> 24) == 0 && (background.getRGB(SHORT - 1, 4) >>> 24) == 0
				&& (background.getRGB(1, 0) >>> 24) == 255, "the soul bar's corners are cut, its edges square");
		for (int x = 1; x < SHORT - 1; x++) {
			int bed = background.getRGB(x, 2);
			require(light(bed) < 70 && (bed >> 16 & 255) == (bed >> 8 & 255) && (bed & 255) < (bed >> 16 & 255),
					"the soul bar's bed is a dark olive at " + x);
			int fill = progress.getRGB(x, 2);
			float[] hsb = java.awt.Color.RGBtoHSB(fill >> 16 & 255, fill >> 8 & 255, fill & 255, null);
			require(fill >>> 24 == 255 && Math.abs(hsb[0] * 360 - 60) <= 8 && hsb[1] > 0.6F,
					"the soul fill keeps its olive yellow at " + x);
		}
		require(Arrays.equals(notches(progress), EQUAL_NOTCHES),
				"the soul bar is cut into equal cells: notches at " + Arrays.toString(notches(progress)));
	}

	/** The long bars at the mini length, in their constants; the exp and soul bars centred over the hotbar. */
	private static void verifyLengths() {
		String bars = compact(source("client/ui/hud_power/Bars.java"));
		require(bars.contains("publicstaticfinalintHORIZONTAL_LENGTH=" + SHORT + ";")
						&& bars.contains("publicstaticfinalintHORIZONTAL_LENGTH_MINI=" + SHORT + ";")
						&& bars.contains("publicstaticfinalintVERTICAL_HEIGHT=" + SHORT_VERTICAL + ";")
						&& bars.contains("publicstaticfinalintVERTICAL_HEIGHT_MINI=" + SHORT_VERTICAL + ";"),
				"every long bar has the mini bar's length");
		String exp = compact(source("client/ui/hud_misc/StandExpBar.java"));
		require(exp.contains("publicstaticfinalintWIDTH=" + SHORT + ";") && exp.contains("intx=guiGraphics.guiWidth()/2-WIDTH/2;"),
				"the Stand exp bar is " + SHORT + " wide, centred over the hotbar");
		String soul = compact(source("subsystems/soul/client/ControllerSoul.java"));
		require(soul.contains("privatestaticfinalintSOUL_BAR_WIDTH=" + SHORT + ";")
						&& soul.contains("intxPos=guiGraphics.guiWidth()/2-SOUL_BAR_WIDTH/2;"),
				"the soul bar is " + SHORT + " wide, centred over the hotbar");
	}

	/** Columns darker than both neighbours along the middle row, inside the outline (the cells' notches). */
	private static int[] notches(BufferedImage bar) {
		int[] found = new int[bar.getWidth()];
		int n = 0;
		for (int x = 2; x < bar.getWidth() - 2; x++) {
			double here = light(bar.getRGB(x, 2));
			if (here < 0.75 * Math.min(light(bar.getRGB(x - 1, 2)), light(bar.getRGB(x + 1, 2)))) {
				found[n++] = x;
			}
		}
		return Arrays.copyOf(found, n);
	}

	private static void verifyTint() {
		String bars = compact(source("client/ui/hud_power/Bars.java"));
		require(count(bars, "blitHorizontalFill(poseStack,mc,x,y,barFill,length,width,barFillSprite,ARGB.color(alpha,fillTint));") == 2,
				"both horizontal bars (plain and with the translucent part) draw their fill in its tint");
		require(bars.contains("renderHorizontalMiniFill(poseStack,x,y,length,0,barFill,ARGB.color(alpha,fillTint));"),
				"the mini bar at any length draws its fill in its tint");
		require(bars.contains("0,height-fillVHeight,width,fillVHeight,width,height,fillTint);"),
				"a vertical bar's fill is drawn in its tint");
	}

	private static void verifyResolveStrip() throws IOException {
		require(ResolveLevelStrip.WIDTH == 32 && ResolveLevelStrip.HEIGHT == 3, "the Resolve strip is 32 x 3");
		require(ResolveLevelStrip.notchX(1, 4) == 8 && ResolveLevelStrip.notchX(2, 4) == 16 && ResolveLevelStrip.notchX(1, 3) == 10,
				"the strip's notches split it into equal levels");
		require(ResolveLevelStrip.showsLevels(4) && !ResolveLevelStrip.showsLevels(1) && !ResolveLevelStrip.showsLevels(11),
				"the strip is split only while each level keeps three columns");
		require(ResolveLevelStrip.fillWidth(0.5F) == 16 && ResolveLevelStrip.fillWidth(1.5F) == 32 && ResolveLevelStrip.fillWidth(-1) == 0,
				"the fill covers the share of levels reached");
		BufferedImage strip = image("src/main/resources/assets/jojo_ripples/" + ResolveLevelStrip.TEXTURE);
		require(strip.getWidth() == ResolveLevelStrip.TEXTURE_WIDTH && strip.getHeight() == ResolveLevelStrip.TEXTURE_HEIGHT,
				"the strip texture is " + ResolveLevelStrip.TEXTURE_WIDTH + " x " + ResolveLevelStrip.TEXTURE_HEIGHT);
		int red = strip.getRGB(12, ResolveLevelStrip.V_FILL + 1);
		int bed = strip.getRGB(12, ResolveLevelStrip.V_EMPTY + 1);
		require((red >> 16 & 255) > (red >> 8 & 255) + 80 && light(bed) < 70, "the strip's fill is red over a dark bed");
		String hud = compact(source("client/ui/hud_power/PowerHud.java"));
		require(hud.contains("renderLevelStrip(guiGraphics.pose(),mc,x,y+height+1,ResolveLevelStrip.fillWidth(StandUtil.resolveLevelFill(standPower)),maxLevel);")
						&& !hud.contains("LEVEL_FILL_COLOR") && !hud.contains("LEVEL_EMPTY_COLOR"),
				"the Resolve strip is drawn from its texture, for the levels reached");
		require(hud.contains("notchX<fillWidth?ResolveLevelStrip.V_FILL:ResolveLevelStrip.V_EMPTY"),
				"a notch over the fill takes the fill's own notch");
	}

	/** The pixel at a step along the bar (from its left, or its bottom when vertical) and a row across it. */
	private static int along(BufferedImage im, Shape s, int step, int across) {
		return s.vertical ? im.getRGB(across, s.length - 1 - step) : im.getRGB(step, across);
	}

	/** Like {@link #along} but one step on when the step falls on a notch, to read the cell's own colour. */
	private static int alongNotch(BufferedImage im, Shape s, int step, int across) {
		int here = along(im, s, step, across);
		int next = along(im, s, step + 1, across);
		return light(here) < light(next) - 30 ? next : here;
	}

	private static boolean grey(int argb) {
		int r = argb >> 16 & 255;
		int g = argb >> 8 & 255;
		int b = argb & 255;
		return r == g && g == b;
	}

	private static double light(int argb) {
		return 0.299 * (argb >> 16 & 255) + 0.587 * (argb >> 8 & 255) + 0.114 * (argb & 255);
	}

	private static float hue(int argb) {
		float[] hsb = java.awt.Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null);
		return hsb[0] * 360;
	}

	private static BufferedImage image(String relative) throws IOException {
		return ImageIO.read(Path.of(System.getProperty("user.dir")).resolve(relative).toFile());
	}

	private static int count(String text, String part) {
		int n = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
			n++;
		}
		return n;
	}

	static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("HudBarsSmokeTest: cannot read " + path, e);
		}
	}

	static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("HudBarsSmokeTest: " + message);
		}
		checks++;
	}
}
