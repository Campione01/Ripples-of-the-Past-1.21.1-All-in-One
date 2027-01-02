package rotp.core.client.ui.hud_power;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrameState;
import rotp.core.client.ui.hud_misc.LongGauge;
import rotp.core.client.ui.hud_misc.StandExpBar;
import rotp.core.client.ui.utils.DarkShadowText;
import rotp.core.client.ui.utils.ElementTransparency;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.HudBarNumbers;
import rotp.core.config.client.StandToggle;
import rotp.core.config.client.UiStyle;

/**
 * The HUD bars in their two looks (owner 12-15). The R775 look, the default: the ability bars out of the GUI atlas's sprites
 * (AbilityBars, BarSprites, textures/gui/sprites/bars), slim shafts of ten cells with a forged piece at either end, each
 * power in its own colours, their place and length by the screen's width, and the number beside each; and the
 * thin bar of the stamina while the Stand is away (SteelBars, textures/hud/v1/bars). The classic look (Bars,
 * textures/hud/bars): the official 1.21.1 port's bars, textures and places (owner 12-16: the classic look is the official
 * one, nothing lengthened or shortened). Checks the textures, that every bar draws in both looks, and that every housing
 * add-ons hook still goes through the blit they hook.
 */
public final class HudBarsSmokeTest {
	private static final String ASSETS = "src/main/resources/assets/jojo_ripples/textures/hud/";
	private static final String V1 = ASSETS + "v1/bars/";
	private static final String CLASSIC = ASSETS + "bars/";
	private static final String SPRITES = "src/main/resources/assets/jojo_ripples/textures/gui/sprites/";
	private static int checks;

	/** The Stand exp and soul bars' length since both were shortened (12-03): the mini bar's. */
	private static final int SHORT = 152;
	private static final int[] MINI_NOTCHES = {15, 30, 45, 60, 75, 76, 91, 106, 121, 136};
	/** The spec's oxidised bronze (12-20): only at the structural nodes, never brighter than L 0.48 at rest. */
	private static final int[] BRONZE = {0x524126, 0x755E38, 0x917748, 0x8C7245, 0x876E42};

	/**
	 * The classic look's textures: the official 1.21.1 port's (StandoByte's repository at 47ca1ce1), unchanged, in place of
	 * the R773 bars of the same names. Each with its size: the bars 202 x 8 and 8 x 102, the mini bars 152 x 5 and 5 x 77.
	 */
	private static final String[][] OFFICIAL_SHA256 = {
		{"bar_horizontal_empty.png", "f0b44ea0667170e82bfafc7b19aeb46a759c6670cb943ef88deec0d92098e60a", "202", "8"},
		{"bar_horizontal_fill.png", "c5b364e731e558cd836c0c86ad82e8fc7f61f2477a2ba55ed1cfffa7c4792b7e", "202", "8"},
		{"bar_horizontal_scale.png", "615f444c6be2b375c33137405e55e42a7d937ed54d09ee7009c6414bdbaea120", "202", "8"},
		{"bar_horizontal_stamina.png", "81a3f70a50d820891271e5c7aeee648b46f3e82fb4c6e4613b195836fafb8940", "202", "8"},
		{"bar_horizontal_mini_empty.png", "0b8d0ee8bec202e5bd46bca2c3127ebe13ad1a5c5356216021e2cee0142237a7", "152", "5"},
		{"bar_horizontal_mini_fill.png", "b17405ec3c5dedb5d2d6f914469c0c4db4d7300f18d415ab73f618a3bcf7941d", "152", "5"},
		{"bar_horizontal_mini_scale.png", "7b6b8d58ca08361d10be290e2525eab0648c6fdb4962181373329daf04635674", "152", "5"},
		{"bar_horizontal_mini_stamina.png", "88977bd183149dc7fa4e3b2bde762477eadb0c90207d3a41b9454a1912340524", "152", "5"},
		{"bar_vertical_empty.png", "d02f805afea94f313b1a37b05255f53e43e1d12e1b6aede0472886dced0f29e7", "8", "102"},
		{"bar_vertical_fill.png", "324b6ab6e37f53f07e7c5fc97a1b79826e845c467c0b92437e1d67245bacd745", "8", "102"},
		{"bar_vertical_scale.png", "d79592479dc16a1e1f9d4833741d04767fd004b5086a89931b583f1f9bd87fa3", "8", "102"},
		{"bar_vertical_stamina.png", "9cdd41ac2ca80c18eb0701e0aa970a38626e411c5a2a03c42e5895411b944110", "8", "102"},
		{"bar_vertical_mini_empty.png", "de1b7dea873f09258fa14edd2a809550aa07ac57a77f14dfa020bd47771d6ecb", "5", "77"},
		{"bar_vertical_mini_fill.png", "82585fd75e5190e65bd800cdcc2e5301146d779e1bc5be221ea9b43cbece4ea8", "5", "77"},
		{"bar_vertical_mini_scale.png", "f253a4586657b5b9c9d619c9b4798b27ba88e7c713766c9e7d2acc1328e75ab7", "5", "77"},
		{"bar_vertical_mini_stamina.png", "ca1202bd5897035e6cf6d92dcf485e238171762e2884f6d2faa44ee69f17d68a", "5", "77"},
	};

	private HudBarsSmokeTest() {}

	public static void main(String[] args) throws IOException {
		// first: the Resolve pips' paths are made when the class loads
		verifyPipPathsInAnyLocale();
		verifyLooks();
		verifySprites();
		verifyShafts();
		verifyKinds();
		verifyMini();
		verifyFillGeometry();
		verifyMotion();
		verifyStaminaGlide();
		verifyStaminaResolve();
		verifyReadout();
		verifyReadoutRoom();
		verifyTogglesRow();
		verifyClassicTextures();
		verifyLengths();
		verifyHooksAndTints();
		verifyBothLooksDrawn();
		verifyHeldEnergies();
		verifyPageBars();
		verifyLayout();
		verifyClassicLayout();
		verifyClassicMiniFade();
		verifyShrinkingBar();
		verifyResolveStrip();
		verifyResolveArt();
		verifyGauges();
		System.out.println("HUD bars smoke test passed (" + checks + " checks)");
	}

	/** A player whose locale writes numbers in other digits (Persian here) still gets the pips' files, 1 to 3. */
	private static void verifyPipPathsInAnyLocale() {
		Locale format = Locale.getDefault(Locale.Category.FORMAT);
		Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag("fa-IR"));
		try {
			require(!String.format("%d", 1).equals("1"), "the Persian locale writes 1 in its own digit");
			for (int i = 0; i < PowerHud.Resolve.PIPS_FILLED.length; i++) {
				require(PowerHud.Resolve.PIPS_FILLED[i].file.getPath().endsWith("stand_resolve_stage_" + (i + 1) + "_h.png")
								&& PowerHud.Resolve.PIPS_OUTLINED[i].file.getPath().endsWith("stand_resolve_stage_unlocked" + (i + 1) + "_h.png")
								&& PowerHud.Resolve.PIPS_MODE[i].file.getPath().endsWith("stand_resolve_lvl_" + (i + 1) + "_h.png"),
						"pip " + (i + 1) + "'s files are numbered in ASCII digits");
			}
		}
		finally {
			Locale.setDefault(Locale.Category.FORMAT, format);
		}
	}

	/** The R775 look is the default; the classic one is the other choice. */
	private static void verifyLooks() {
		require(UiLook.DEFAULT == UiLook.NEW && Arrays.equals(UiLook.values(), new UiLook[] {UiLook.NEW, UiLook.CLASSIC}),
				"a new install shows the R775 look, the classic look is the one other choice");
		require(UiLook.current() == UiLook.DEFAULT && !UiLook.classic(), "with no settings loaded the R775 look shows");
		require(UiLook.of(new ClientModSettings.Settings().uiStyle) == UiLook.DEFAULT && UiLook.of(null) == UiLook.DEFAULT,
				"the setting's default is the default look");
		require(UiLook.of(UiStyle.CLASSIC) == UiLook.CLASSIC && UiLook.of(UiStyle.NEW) == UiLook.NEW, "each choice its look");
		require(BarReadout.visibility() == BarReadout.Visibility.ON_CHANGE
						&& BarReadout.visibility(new ClientModSettings.Settings().hudBarNumbers) == BarReadout.Visibility.ON_CHANGE
						&& BarReadout.visibility(HudBarNumbers.ALWAYS) == BarReadout.Visibility.ALWAYS
						&& BarReadout.visibility(HudBarNumbers.OFF) == BarReadout.Visibility.OFF
						&& BarReadout.visibility((HudBarNumbers) null) == BarReadout.Visibility.ON_CHANGE,
				"the bars' numbers follow the setting, while the value changes by default");
		String look = compact(source("client/ui/UiLook.java"));
		String readout = compact(source("client/ui/hud_power/BarReadout.java"));
		require(look.contains("returnsettings!=null?of(ClientModSettings.getSettingsReadOnly().uiStyle):DEFAULT;")
						&& readout.contains("returnsettings!=null?visibility(ClientModSettings.getSettingsReadOnly().hudBarNumbers):Visibility.ON_CHANGE;"),
				"the look and the numbers read the client settings once they are loaded");
	}

	/** The table of the bars' pictures and the files are the same, each picture as large as the table says. */
	private static void verifySprites() throws IOException {
		Set<String> known = new TreeSet<>();
		for (BarSprites.Sprite sprite : BarSprites.all()) {
			require(known.add(sprite.path()), sprite.path() + " is in the table once");
			BufferedImage im = image(SPRITES + sprite.path() + ".png");
			require(im.getWidth() == sprite.width() && im.getHeight() == sprite.height()
							&& sprite.id().getNamespace().equals("jojo_ripples") && sprite.id().getPath().equals(sprite.path()),
					sprite.path() + " is " + sprite.width() + " x " + sprite.height());
		}
		Path root = Path.of(System.getProperty("user.dir")).resolve(SPRITES);
		try (Stream<Path> files = Files.list(root.resolve("bars"))) {
			Set<String> there = new TreeSet<>(files.map(file -> "bars/" + file.getFileName().toString().replace(".png", "")).toList());
			require(there.equals(known), "every picture in the folder is drawn: " + there);
		}
	}

	/** The shafts' lengths by the screen, the fill's columns and cells, and rims that leave the trough free. */
	private static void verifyShafts() throws IOException {
		require(BarSprites.Shaft.HAMON_PAGE.length == 156 && BarSprites.Shaft.VAMPIRE_PAGE.length == 164, "the pages' bars are 156 and 164 long");
		for (BarSprites.Shaft shaft : BarSprites.Shaft.values()) {
			int inner = shaft.inner();
			require(shaft.columns(0) == 0 && shaft.columns(-1) == 0 && shaft.columns(1) == inner && shaft.columns(3) == inner
							&& shaft.columns(0.5F) == inner / 2 && shaft.columns(Float.NaN) == 0,
					shaft + ": the fill runs from wall to wall and no further");
			int cell = 0;
			for (int x = 0; x < inner; x++) {
				int at = shaft.cell(x);
				require(at == cell || at == cell + 1, shaft + ": the cells follow one another at " + x);
				cell = at;
			}
			require(cell == BarSprites.CELLS - 1 && shaft.cell(shaft.halfColumn()) == 4 && shaft.cell(shaft.halfColumn() + 1) == 5,
					shaft + ": ten cells, five on either side of the middle notch");
			BufferedImage trough = image(SPRITES + shaft.trough.path() + ".png");
			for (int x = 0; x < inner; x++) {
				for (int y = 0; y < shaft.rows; y++) {
					require(alpha(trough, x, y) > 180 && alpha(trough, x, y) < 255, shaft + ": the trough is translucent at " + x + "," + y);
				}
			}
		}
		for (boolean slim : new boolean[] {false, true}) {
			BarSprites.Shaft wide = BarSprites.Shaft.of(slim, 640);
			BarSprites.Shaft narrow = BarSprites.Shaft.of(slim, 639);
			require(wide.length == 182 && narrow.length == (slim ? 68 : 118) && wide.height() == (slim ? 6 : 7) && narrow.height() == wide.height()
							&& wide.slim == slim && narrow.slim == slim && BarSprites.wide(640) && !BarSprites.wide(639),
					"a bar is 182 long from 640 GUI units on, a big one 118 and a slim one 68 under it");
		}
		for (BarSprites.Metal metal : BarSprites.Metal.values()) {
			if (metal != BarSprites.Metal.LOW) {
				hollow(metal.rim);
			}
		}
		require(BarSprites.Metal.LOW.rim == null, "what is low keeps its iron rim");
		hollow(BarSprites.RIM_SLIM);
		int gold = image(SPRITES + BarSprites.Metal.RESOLVE.rim.path() + ".png").getRGB(40, 0);
		int iron = image(SPRITES + BarSprites.Metal.LOCKED.rim.path() + ".png").getRGB(40, 0);
		BufferedImage alert = image(SPRITES + BarSprites.Metal.ALERT.rim.path() + ".png");
		require((alert.getRGB(40, 0) & 0xFFFFFF) == 0xDC5854 && (alert.getRGB(40, 6) & 0xFFFFFF) == 0xDC5854,
				"after a try without energy the rim is bright red above and below");
		require(hue(gold) > 30 && hue(gold) < 50 && saturation(gold) > 0.5F && saturation(iron) < 0.3F,
				"resolve mode is gold, what is out of use dull iron");
	}

	private static void hollow(BarSprites.Sprite rim) throws IOException {
		BufferedImage im = image(SPRITES + rim.path() + ".png");
		for (int x = 0; x < rim.width(); x++) {
			for (int y = 0; y < rim.height(); y++) {
				boolean side = x == 0 || x == rim.width() - 1;
				boolean edge = y == 0 || y == rim.height() - 1;
				require((alpha(im, x, y) == 255) == (side != edge) && (alpha(im, x, y) > 0) == (side != edge),
						rim.path() + ": one pixel round the trough with cut corners, nothing over it, at " + x + "," + y);
			}
		}
	}

	/** What each power's bar is made of stays inside the box the layout keeps for a bar, and the box is no larger. */
	private static void verifyKinds() throws IOException {
		int[] big = {0, 0, 0, 0};
		int[] slim = {0, 0, 0, 0};
		Set<String> fills = new TreeSet<>();
		for (BarSprites.Kind kind : BarSprites.Kind.values()) {
			BarSprites.Shaft shaft = kind.shaft(true);
			int[] most = kind.slim ? slim : big;
			BarSprites.Sprite end = kind.end(BarSprites.Metal.NORMAL);
			BarSprites.Sprite emblem = kind.emblem(BarSprites.Metal.NORMAL);
			most[0] = Math.max(most[0], -kind.emblemX);
			most[1] = Math.max(most[1], -Math.min(kind.emblemY, kind.endY) - shaft.drop());
			most[2] = Math.max(most[2], end.width() - BarSprites.END_OVERLAP);
			most[3] = Math.max(most[3], shaft.drop() + Math.max(kind.emblemY + emblem.height(), kind.endY + end.height()));
			if (kind == BarSprites.Kind.STAMINA) {
				require(kind.fill(shaft) == null && kind.edge == null, "the stamina bar's inside is painted");
				continue;
			}
			for (BarSprites.Shaft narrow : new BarSprites.Shaft[] {kind.shaft(true), kind.shaft(false)}) {
				require(kind.fill(narrow) != null && kind.fill(narrow).width() == narrow.inner(), kind + " has a fill for " + narrow);
			}
			BufferedImage fill = image(SPRITES + kind.fill(shaft).path() + ".png");
			BufferedImage edge = image(SPRITES + kind.edge.path() + ".png");
			require(fills.add(String.valueOf(fill.getRGB(12, 2))), kind + " has a colour of its own");
			for (int x = 0; x < fill.getWidth(); x++) {
				for (int y = 0; y < fill.getHeight(); y++) {
					require(alpha(fill, x, y) == 255, kind + ": the fill has no hole at " + x + "," + y);
				}
			}
			for (int cell = 0; cell < BarSprites.CELLS; cell++) {
				require(light(edge.getRGB(cell, 1)) >= light(fill.getRGB(cell * 18 + 9, 1)), kind + ": the fill ends in a bright column, cell " + cell);
			}
		}
		require(Arrays.equals(big, new int[] {BarSprites.BIG_LEFT, BarSprites.BIG_RISE, BarSprites.BIG_PAST_END,
						BarSprites.BIG_ROWS - BarSprites.BIG_RISE}), "a big bar's box is what its pieces cover: " + Arrays.toString(big));
		require(Arrays.equals(slim, new int[] {BarSprites.SLIM_LEFT, 0, BarSprites.SLIM_PAST_END, BarSprites.SLIM_ROWS}),
				"a slim bar's box is what its pieces cover: " + Arrays.toString(slim));
		require(BarSprites.Kind.STAMINA.has(BarSprites.Metal.LOW) && BarSprites.Kind.STAMINA.has(BarSprites.Metal.RESOLVE)
						&& BarSprites.Kind.HAMON.has(BarSprites.Metal.ALERT) && BarSprites.Kind.HAMON.has(BarSprites.Metal.LOCKED)
						&& BarSprites.Kind.PILLARMAN.has(BarSprites.Metal.LOCKED),
				"the states the HUD shows have an emblem and an end piece of their own");
		require(BarSprites.Kind.HAMON.fill(BarSprites.Shaft.HAMON_PAGE) != null && BarSprites.Shaft.HAMON_PAGE.reserve != null
						&& BarSprites.Kind.VAMPIRE.fill(BarSprites.Shaft.VAMPIRE_PAGE) != null, "the two pages' bars have what they show");
		BufferedImage iron = image(SPRITES + BarSprites.Kind.HAMON.end(BarSprites.Metal.LOCKED).path() + ".png");
		BufferedImage sun = image(SPRITES + BarSprites.Kind.HAMON.end(BarSprites.Metal.NORMAL).path() + ".png");
		BufferedImage lit = image(SPRITES + BarSprites.Kind.HAMON.end(BarSprites.Metal.ALERT).path() + ".png");
		int collar = 0;
		for (int x = 0; x < iron.getWidth(); x++) {
			for (int y = 0; y < iron.getHeight(); y++) {
				require(alpha(iron, x, y) == 0 || saturation(iron.getRGB(x, y)) < 0.35F, "out of breath the whole sun is iron, at " + x + "," + y);
				if (lit.getRGB(x, y) != sun.getRGB(x, y)) {
					collar++;
					require((lit.getRGB(x, y) & 0xFFFFFF) == 0x9E3038, "the flash reddens the sun's collar alone, at " + x + "," + y);
				}
			}
		}
		require(collar > 4, "the flash reddens the sun's collar: " + collar);
		int[] stamina = picture(StaminaFlow.at(1), BarSprites.Shaft.WIDE);
		float last = -90;
		for (int cell : new int[] {0, 2, 4, 6, 8}) {
			float hue = hue(stamina[2 * 180 + cell * 18 + 9]);
			hue = hue > 300 ? hue - 360 : hue;
			require(hue > last, "the stamina fill turns from red to green along the bar: " + hue + " in cell " + cell);
			last = hue;
		}
	}

	private static void verifyMini() throws IOException {
		BufferedImage empty = image(V1 + "bar_horizontal_mini_empty.png");
		BufferedImage stamina = image(V1 + "bar_horizontal_mini_stamina.png");
		BufferedImage scale = image(V1 + "bar_horizontal_mini_scale.png");
		require(empty.getWidth() == 152 && empty.getHeight() == 5 && stamina.getWidth() == 152 && stamina.getHeight() == 10
				&& scale.getWidth() == 152 && scale.getHeight() == 10,
				"the mini housing is 152 x 5, the stamina atlas and the notches 152 x 10");
		require(alpha(empty, 0, 0) == 0 && alpha(empty, 151, 4) == 0 && alpha(empty, 1, 0) == 255 && alpha(empty, 0, 1) == 255,
				"the mini frame's corners are cut");
		for (int x = 1; x < 151; x++) {
			require(empty.getRGB(x, 0) == empty.getRGB(x, 4) && empty.getRGB(x, 0) == empty.getRGB(151 - x, 0),
					"the mini frame is the same above and below, left and right, at " + x);
			require(empty.getRGB(x, 2) == empty.getRGB(75, 2) && empty.getRGB(x, 1) == empty.getRGB(75, 1),
					"no divider baked into the mini bed, so it stretches at any length, at " + x);
			require(bronze(empty.getRGB(x, 0)) == (x <= 2 || x >= 149), "the mini frame's bronze is its two end pixels only, at " + x);
			int bed = empty.getRGB(x, 2) >>> 24;
			require(bed >= 196 && bed <= 218, "the mini bed is translucent at " + x);
		}
		require(empty.getRGB(1, 0) == empty.getRGB(150, 0) && light(empty.getRGB(1, 0)) > light(empty.getRGB(40, 0)),
				"the mini frame's ends are lit alike");
		float red = hue(stamina.getRGB(10, 2));
		require((red > 300 ? red - 360 : red) < hue(stamina.getRGB(130, 2)), "the mini stamina fill runs red to green");
		for (int x = 1; x < 151; x++) {
			require(alpha(stamina, x, 0) == 0 && alpha(stamina, x, 4) == 0 && alpha(stamina, x, 1) == 255
							&& light(stamina.getRGB(x, 1)) > light(stamina.getRGB(x, 3)) && luminance(stamina.getRGB(x, 1)) <= 0.84,
					"the mini fill keeps to rows 1..3, light over deep, off the frame, at " + x);
		}
		int[] marked = new int[152];
		int n = 0;
		for (int x = 0; x < 152; x++) {
			if (alpha(scale, x, 1) > 0) {
				marked[n++] = x;
				require(alpha(scale, x, 2) > 0 && alpha(scale, x, 3) > 0 && alpha(scale, x, 0) == 0 && alpha(scale, x, 4) == 0
								&& alpha(scale, x, 6) > 0 && alpha(scale, x, 8) > 0,
						"a notch crosses the fill and the bed between the frame's rows, at " + x);
			}
		}
		require(Arrays.equals(Arrays.copyOf(marked, n), MINI_NOTCHES), "the mini notches: " + Arrays.toString(Arrays.copyOf(marked, n)));
	}

	private static void verifyFillGeometry() {
		require(SteelBars.fillEnd(SteelBars.LENGTH_MINI, 1, 0.5F) == 76 && SteelBars.fillEnd(SteelBars.LENGTH_MINI, 1, 1) == 151,
				"the mini bar's fill ends between columns 1 and 151");
		require(SteelBars.LENGTH_MINI == 152 && SteelBars.WIDTH_MINI == 5, "the R775 mini bar is 152 x 5");
		require(Bars.HORIZONTAL_LENGTH == 202 && Bars.HORIZONTAL_WIDTH == 8 && Bars.HORIZONTAL_LENGTH_MINI == 152
						&& Bars.HORIZONTAL_WIDTH_MINI == 5 && Bars.VERTICAL_HEIGHT == 102 && Bars.VERTICAL_WIDTH == 8
						&& Bars.VERTICAL_HEIGHT_MINI == 77 && Bars.VERTICAL_WIDTH_MINI == 5 && Bars.HORIZONTAL_MINI_END == 6,
				"the classic bars are the official port's: 202 x 8, mini 152 x 5 (six fixed end columns at any length), 8 x 102, 5 x 77");
	}

	private static void verifyMotion() {
		BarMotion m = new BarMotion();
		m.tick(0.5F, false);
		require(!m.draining() && !m.rising(), "a first sample shows no motion");
		m.tick(0.4F, false);
		require(m.draining(), "a drop shows as draining");
		int ticks = 0;
		while (m.draining() && ticks < 20) {
			m.tick(0.4F, false);
			ticks++;
		}
		require(ticks >= BarMotion.GHOST_HOLD_TICKS + BarMotion.GHOST_CLOSE_TICKS - 1
				&& ticks <= BarMotion.GHOST_HOLD_TICKS + BarMotion.GHOST_CLOSE_TICKS + 1,
				"for about 8 ticks after it: " + ticks);
		m.tick(0.3F, false);
		m.tick(0.2F, false);
		m.tick(0.39F, false);
		require(m.draining() && m.rising(), "a run of drops lasts until the value is back where the run began");
		m.tick(0.45F, false);
		require(!m.draining() && m.rising(), "a rise past that ends it");
		m.tick(0.45F, false);
		require(!m.rising(), "a stop is no rise");
		m.tick(0.45F, true);
		require(m.rising(), "Hamon breath held shows as regenerating");
		BarMotion full = new BarMotion();
		for (int i = 0; i <= 70; i++) {
			full.tick(1, false);
		}
		require(full.stillTicks() == 70, "a full bar counts its still ticks");
		full.tick(0.5F, false);
		require(full.stillTicks() == 0, "a change starts them over");
		full.tick(0.5F, false);
		require(full.stillTicks() == 1, "at any fill");
		full.reset();
		require(full.stillTicks() == 0 && !full.draining(), "a reset forgets");
		require(BarMotion.flashLit(0, false) && BarMotion.flashLit(139, false) && !BarMotion.flashLit(140, false) && !BarMotion.flashLit(229, false)
						&& BarMotion.flashLit(230, false) && BarMotion.flashLit(369, false) && !BarMotion.flashLit(370, false)
						&& !BarMotion.flashLit(460, false) && !BarMotion.flashLit(1000, false) && !BarMotion.flashOver(459) && BarMotion.flashOver(460),
				"a try without energy: two flashes, each lit for 140 ms and dark for 90");
		require(BarMotion.flashLit(1000, true) && !BarMotion.flashLit(1140, true) && BarMotion.flashLit(1230, true) && !BarMotion.flashLit(1500, true),
				"while its cause lasts they come again every second");
	}

	private static final int FRAMES = 4;

	private static int[] picture(StaminaFlow flow, BarSprites.Shaft shaft) {
		flow.advance(shaft, 0, false);
		return new StaminaPaint().paint(flow).clone();
	}

	/** One client tick and its frames; {@code seen} after each of them. */
	private static void tick(StaminaFlow flow, float share, int resolveTicks, Runnable seen) {
		flow.tick(share, resolveTicks, false);
		for (int frame = 0; frame < FRAMES; frame++) {
			flow.advance(BarSprites.Shaft.WIDE, frame / (float) FRAMES, false);
			seen.run();
		}
	}

	private static void rest(StaminaFlow flow, float share) {
		for (int i = 0; i < 30; i++) {
			tick(flow, share, StaminaFlow.NO_RESOLVE, () -> {});
		}
		require(flow.share() == share && flow.direction() == 0, "the slide ends at the amount and the end comes to rest");
	}

	private static String ends(StaminaFlow flow) {
		int[] ends = new int[5];
		for (int row = 0; row < ends.length; row++) {
			ends[row] = flow.end(row) - flow.end();
		}
		return Arrays.toString(ends);
	}

	private static int flying(StaminaFlow flow) {
		return (int) Arrays.stream(flow.sparks()).filter(StaminaFlow.Spark::flies).count();
	}

	/** The stamina bar in use: its body lies still, its end goes by single columns, and its shape goes with the way. */
	private static void verifyStaminaGlide() {
		StaminaFlow flow = new StaminaFlow();
		flow.tick(1, StaminaFlow.NO_RESOLVE, false);
		int[] body = picture(flow, BarSprites.Shaft.WIDE);
		require(flow.end() == 180 && flow.end(4) == 180 && flow.cracks() == 0 && !flow.gold(), "the first amount shows at once, whole and straight");

		// a barrage takes 4 of 2250 a tick, which the client gets in uneven packets
		float[] stamina = {2250};
		int[] before = {180, 0, 0};
		String[] shape = {null};
		Set<String> shapes = new TreeSet<>();
		StaminaPaint paint = new StaminaPaint();
		for (int i = 0; i < 280; i++) {
			stamina[0] -= i % 4 == 1 ? 0 : i % 4 == 2 ? 8 : 4;
			tick(flow, stamina[0] / 2250, StaminaFlow.NO_RESOLVE, () -> {
				int step = before[0] - flow.end();
				require(step == 0 || step == 1, "by whole columns, one after the other: " + before[0] + " to " + flow.end());
				before[1] += step;
				before[0] = flow.end();
				int[] now = paint.paint(flow);
				for (int row = 0; row < 5; row++) {
					for (int column = 0; column < flow.end(row) - 2; column++) {
						require(now[row * 180 + column] == body[row * 180 + column], "the body lies still at " + column + "," + row);
					}
				}
				if (flow.end() < 170 && flow.direction() < 0 && before[1] / 2 == before[2] / 2 && shape[0] != null) {
					require(ends(flow).equals(shape[0]), "the end keeps its shape over two columns: " + shape[0] + " to " + ends(flow));
				}
				shape[0] = flow.direction() < 0 ? ends(flow) : null;
				before[2] = before[1];
				if (shape[0] != null) {
					shapes.add(shape[0]);
				}
				require(flying(flow) <= 2, "two sparks at most");
			});
		}
		require(flow.end() < 100 && shapes.size() >= 8, "the falling end goes through its eight shapes: " + shapes);
		rest(flow, stamina[0] / 2250);
		require(ends(flow).equals("[0, 0, 0, 0, -1]") && flying(flow) == 0, "at rest it has its one quiet shape: " + ends(flow));

		// a big cost: fast at first, there in 300 ms, by no column up
		int from = flow.end();
		int to = BarSprites.Shaft.WIDE.columns(0.27F);
		int[] ticks = {0};
		before[0] = from;
		while (flow.end() != to) {
			tick(flow, 0.27F, StaminaFlow.NO_RESOLVE, () -> {
				require(flow.end() <= before[0], "a big cost goes down only");
				before[0] = flow.end();
			});
			if (++ticks[0] == 3) {
				require(from - flow.end() > (from - to) * 0.7F, "the most of it first: " + from + " to " + flow.end() + " of " + to);
			}
		}
		require(ticks[0] >= 5 && ticks[0] <= 7, "a big cost is there after " + ticks[0] * StaminaFlow.TICK_MILLIS + " ms");

		float[] shares = {0.33F, 0.32F, 0.26F, 0.25F, 0.16F, 0.15F, 0.01F, 0.155F, 0.161F, 0.255F, 0.325F, 0.5F, 0};
		int[] cracks = {0, 1, 1, 2, 2, 3, 3, 3, 2, 2, 1, 0, 3};
		rest(flow, 0.5F);
		for (int i = 0; i < shares.length; i++) {
			rest(flow, shares[i]);
			require(flow.cracks() == cracks[i] && flow.low() == cracks[i] >= 2, "cracked " + cracks[i] + " times at " + shares[i] + ": " + flow.cracks());
		}
		require(flow.end() == 0 && flow.end(2) == 0, "nothing left of it at 0");

		// stopped time: nothing moves, whatever the amount does; then all of it goes on where it stood
		rest(flow, 0.6F);
		tick(flow, 0.4F, StaminaFlow.NO_RESOLVE, () -> {});
		flow.tick(0.1F, StaminaFlow.NO_RESOLVE, true);
		int[] held = picture(flow, BarSprites.Shaft.WIDE);
		int heldEnd = flow.end();
		for (int i = 0; i < 40; i++) {
			flow.tick(0.1F, StaminaFlow.NO_RESOLVE, true);
			flow.advance(BarSprites.Shaft.WIDE, i % 5 / 5F, false);
			require(Arrays.equals(held, paint.paint(flow)), "the bar stands still with the player");
		}
		flow.tick(0.4F, StaminaFlow.NO_RESOLVE, false);
		flow.advance(BarSprites.Shaft.WIDE, 0, false);
		require(flow.end() == heldEnd, "it goes on from there");

		// without distortion effects: straight and without a loose pixel, but it still cracks
		StaminaFlow calm = new StaminaFlow();
		int[] loose = new int[StaminaPaint.SPARK_NUMBERS];
		for (int i = 0; i < 100; i++) {
			calm.tick(1 - i * 0.009F, i < 50 ? StaminaFlow.NO_RESOLVE : 100, false);
			calm.advance(BarSprites.Shaft.NARROW, 0.5F, true);
			require(calm.end(0) == calm.end() && calm.end(4) == calm.end() && !calm.churns() && paint.paintSparks(calm, loose) == 0,
					"without distortion effects the bar is still");
		}
		calm.tick(0.1F, StaminaFlow.NO_RESOLVE, false);
		calm.advance(BarSprites.Shaft.WIDE, 0, true);
		require(calm.cracks() == 3 && calm.end() == 18, "and cracks: " + calm.cracks());
	}

	/** The still bar, resolve mode from its start to its end, and the same still bar again. */
	private static void verifyStaminaResolve() {
		StaminaFlow flow = new StaminaFlow();
		flow.tick(0.84F, StaminaFlow.NO_RESOLVE, false);
		int[] still = picture(flow, BarSprites.Shaft.WIDE);
		StaminaPaint paint = new StaminaPaint();
		int length = 300;
		int[] seen = new int[4];
		int[][] last = {still};
		float[] strength = {1};
		for (int i = 0; i < length; i++) {
			int left = length - i;
			tick(flow, 0.84F, left, () -> {
				int[] now = paint.paint(flow).clone();
				require(flow.gold() && flow.churns() && flow.cracks() == 0, "it is gold and churns");
				float charge = flow.charge();
				if (charge < 140) {
					seen[0]++;
					require(now[2 * 180 + 145] == still[2 * 180 + 145], "before the charge has come the body lies still");
				}
				seen[1] += Arrays.equals(now, last[0]) ? 0 : 1;
				last[0] = now;
				seen[2] += flow.swells() ? 1 : 0;
				seen[3] += flow.flashes() ? 1 : 0;
				require(flow.strength() <= strength[0] && (left <= 61 || flow.strength() == 1), "whole until its last three seconds, then less: " + flow.strength());
				strength[0] = flow.strength();
				require(flying(flow) <= 3, "three sparks at most");
			});
		}
		require(seen[0] >= 2 && seen[1] > length * FRAMES / 2 && seen[2] > 20 && seen[3] > 20,
				"the charge runs in, the body churns, waves swell the end, discharges flash: " + Arrays.toString(seen));
		require(strength[0] > 0.27F && strength[0] < 0.31F, "it ends weakened: " + strength[0]);

		int[] iron = {0, 0};
		for (int i = 0; i < 9; i++) {
			tick(flow, 0.84F, StaminaFlow.NO_RESOLVE, () -> {
				iron[0]++;
				iron[1] += flow.gold() ? 1 : 0;
				require(flow.strength() <= strength[0], "it settles");
				strength[0] = flow.strength();
			});
		}
		require(iron[1] >= 5 * FRAMES && iron[1] <= 6 * FRAMES + 1, "the metal is iron again after 300 ms: " + iron[1]);
		rest(flow, 0.84F);
		require(Arrays.equals(paint.paint(flow), still), "the same still bar again");

		// an end nobody knows: whole until it comes; stopped time holds it; a low bar shows its cracks only afterwards
		for (int i = 0; i < 40; i++) {
			tick(flow, 0.1F, StaminaFlow.ENDLESS, () -> {});
		}
		require(flow.strength() == 1 && flow.cracks() == 0, "no crack in resolve mode");
		flow.tick(0.1F, StaminaFlow.ENDLESS, true);
		int[] held = picture(flow, BarSprites.Shaft.WIDE);
		for (int i = 0; i < 20; i++) {
			flow.tick(0.1F, StaminaFlow.NO_RESOLVE, true);
			require(Arrays.equals(picture(flow, BarSprites.Shaft.WIDE), held) && flow.gold(), "stopped time holds the churning");
		}
		for (int i = 0; i < 9; i++) {
			tick(flow, 0.1F, StaminaFlow.NO_RESOLVE, () -> {});
		}
		require(!flow.gold() && !flow.churns() && flow.cracks() == 3, "it fades in 400 ms and is a low bar");
	}

	/** The number's room: as many of the font's widest digit as the maximum has, either side of the slash. */
	private static void verifyReadoutRoom() {
		require(BarReadout.numberWidth(text -> 6, 1000) == CoreHudLayout.READOUT_ROOM,
				"in the vanilla font, where every digit is 6 px, 1000 keeps the column's room: 0000/0000");
		require(BarReadout.numberWidth(text -> text.equals("7") ? 9 : 6, 100) == 2 * 3 * 9 + 6,
				"a font whose 7 is wider than its 0 gets room for 777/777");
	}

	/** The toggles' row: the layout editor's preview draws every toggle, and a narrow screen brings the row left to fit. */
	private static void verifyTogglesRow() {
		int all = StandToggle.values().length;
		require(StandTogglesHud.rowWidth(0) == CoreHudLayout.standToggles(all).w() && StandTogglesHud.rowWidth(1) == StandToggle.ICON_SIZE
						&& StandTogglesHud.rowWidth(2) == CoreHudLayout.standToggles(2).w(),
				"none shown (the editor's preview draws them all): the box holds every toggle; else the icons shown");
		int column = CoreHudLayout.rightColumnX(false, 480);
		require(StandTogglesHud.fittedX(column, 480) == column && StandTogglesHud.fittedX(column, 341) == column,
				"with room the row stays in the right column, at 341 (1024x768) wide too");
		require(StandTogglesHud.fittedX(column, 320) + StandTogglesHud.rowWidth(0) == 320,
				"at 320 (1280x1024) wide every toggle still shows: the row ends at the screen's edge");
		require(StandTogglesHud.fittedX(CoreHudLayout.SKILL_BAR_X, 320) == CoreHudLayout.SKILL_BAR_X,
				"the classic row under the skill bar stays");
	}

	private static void verifyReadout() {
		require(BarReadout.alpha(BarReadout.Visibility.ON_CHANGE, false, 999) == 255
				&& BarReadout.alpha(BarReadout.Visibility.ON_CHANGE, true, 59) == 255
				&& BarReadout.alpha(BarReadout.Visibility.ON_CHANGE, true, 60) == 0xAA
				&& BarReadout.alpha(BarReadout.Visibility.ON_CHANGE, true, 64) == 0xAA
				&& BarReadout.alpha(BarReadout.Visibility.ON_CHANGE, true, 65) == 0x55
				&& BarReadout.alpha(BarReadout.Visibility.ON_CHANGE, true, 70) == 0,
				"the number holds 3 s after the bar comes to rest, then steps out in three");
		require(BarReadout.alpha(BarReadout.Visibility.ALWAYS, true, 500) == 255
				&& BarReadout.alpha(BarReadout.Visibility.OFF, false, 0) == 0, "always and off");
		require(BarReadout.tone(true, true, 0, true, true, true) == BarReadout.Tone.INFINITE
				&& BarReadout.tone(false, true, 5, true, false, false) == BarReadout.Tone.LOCKED
				&& BarReadout.tone(false, false, 0, true, false, false) == BarReadout.Tone.EMPTY
				&& BarReadout.tone(false, false, 30, true, false, true) == BarReadout.Tone.LOW
				&& BarReadout.tone(false, false, 80, false, true, false) == BarReadout.Tone.LOW
				&& BarReadout.tone(false, false, 80, false, false, true) == BarReadout.Tone.REGEN
				&& BarReadout.tone(false, false, 80, false, false, false) == BarReadout.Tone.NORMAL,
				"the classic look's number: resolve, locked, empty, low or draining, rising, normal");
		require(BarReadout.tone(true, true, 0, 1000) == BarReadout.Tone.INFINITE && BarReadout.tone(false, true, 5, 1000) == BarReadout.Tone.LOCKED
						&& BarReadout.tone(false, false, 0, 1000) == BarReadout.Tone.LOW && BarReadout.tone(false, false, 250, 1000) == BarReadout.Tone.LOW
						&& BarReadout.tone(false, false, 251, 1000) == BarReadout.Tone.NORMAL,
				"the R775 look's: red at a quarter or less, at nothing too, whether it rises or falls");
		require(BarReadout.valueColor(BarReadout.Tone.NORMAL, 0, false) == 0xFFFFFF && BarReadout.denominatorColor(BarReadout.Tone.NORMAL, false) == 0xD0D4DC
						&& BarReadout.valueColor(BarReadout.Tone.LOW, 0, false) == 0xFF6666 && BarReadout.denominatorColor(BarReadout.Tone.LOW, false) == 0xD0D4DC
						&& BarReadout.valueColor(BarReadout.Tone.INFINITE, 0, false) == 0xDFC068,
				"white or red, the maximum in light grey beside both; resolve's INF in sunk gold");
		require(DarkShadowText.SHADOW == 0xF214161E && (DarkShadowText.SHADOW & 0xC0C0C0) == 0,
				"their shadow is near black, and four times its colour, which the font darkens to a quarter, still fits a channel");
		require(BarReadout.valueColor(BarReadout.Tone.REGEN, BarReadout.REGEN_STAMINA, true) == 0x8FF596
						&& BarReadout.valueColor(BarReadout.Tone.NORMAL, 0, true) == 0xE8ECF0 && BarReadout.denominatorColor(BarReadout.Tone.NORMAL, true) == 0x8E96A4
						&& BarReadout.denominatorColor(BarReadout.Tone.LOW, true) == 0xC28E94,
				"an add-on's number in the classic look keeps its colours");
		require(CoreHudLayout.staminaReadout(CoreHudLayout.BAR_X, CoreHudLayout.STAMINA_Y, 10, 640).y() == CoreHudLayout.STAMINA_Y,
				"the number stands level with the bar's top");
		require(BarReadout.value(999.7F).equals("999") && BarReadout.denominator(1000).equals("/1000"), "whole units");
	}

	/** The classic look draws the official port's textures, byte for byte; the R775 look's own sit in v1/bars. */
	private static void verifyClassicTextures() throws IOException {
		for (String[] pinned : OFFICIAL_SHA256) {
			require(sha256(CLASSIC + pinned[0]).equals(pinned[1]), "the classic " + pinned[0] + " is the official port's, unchanged");
			BufferedImage im = image(CLASSIC + pinned[0]);
			require(im.getWidth() == Integer.parseInt(pinned[2]) && im.getHeight() == Integer.parseInt(pinned[3]),
					pinned[0] + " is " + pinned[2] + " x " + pinned[3]);
		}
		String bars = compact(source("client/ui/hud_power/Bars.java"));
		String hud = compact(source("client/ui/hud_power/PowerHud.java"));
		for (String[] pinned : OFFICIAL_SHA256) {
			String path = "\"textures/hud/bars/" + pinned[0] + "\"";
			require(bars.contains(path) || hud.contains(path), "Bars or the stamina bar names " + pinned[0]);
		}
		String steel = compact(source("client/ui/hud_power/SteelBars.java"));
		require(steel.contains("JojoMod.resLoc(\"textures/hud/v1/bars/\"+name)") && !steel.contains("textures/hud/bars/"),
				"the R775 mini bar draws only its own textures");
	}

	/** The classic bars at the official port's lengths, in their constants; the R775 exp and soul gauges centred over the hotbar. */
	private static void verifyLengths() {
		String bars = compact(source("client/ui/hud_power/Bars.java"));
		require(bars.contains("publicstaticfinalintHORIZONTAL_LENGTH=202;")
						&& bars.contains("publicstaticfinalintHORIZONTAL_LENGTH_MINI=152;")
						&& bars.contains("publicstaticfinalintVERTICAL_HEIGHT=102;")
						&& bars.contains("publicstaticfinalintVERTICAL_HEIGHT_MINI=77;"),
				"the classic bars are as long as the official port's");
		String exp = compact(source("client/ui/hud_misc/StandExpBar.java"));
		require(exp.contains("publicstaticfinalintWIDTH=" + SHORT + ";") && exp.contains("intx=guiGraphics.guiWidth()/2-WIDTH/2;"),
				"the R775 Stand exp gauge is " + SHORT + " wide, centred over the hotbar");
		HudFrameState frame = HudFrameState.plain(640, 360, 2, text -> 0);
		HudBox gauge = new HudBox(640 / 2 - SHORT / 2, 360 - 32 + 3, SHORT, 5);
		require(CoreHudLayout.soulTimer(frame, false).equals(gauge) && CoreHudLayout.puppetGrip(frame, false).equals(gauge),
				"the R775 soul and puppet gauges are " + SHORT + " wide, centred over the hotbar");
	}

	/**
	 * The housing's blit stays the first one in _renderHorizontalBar (the Ultimate Lifeform's BarsBorderTintMixin
	 * redirects it) and the R775 mini bar draws its housing through it; ROTP's one-tint bars keep their tint.
	 */
	private static void verifyHooksAndTints() {
		String bars = compact(source("client/ui/hud_power/Bars.java"));
		int method = bars.indexOf("publicstaticvoid_renderHorizontalBar(");
		require(method >= 0 && bars.indexOf("BlitFloat.blit(", method) == bars.indexOf("BlitFloat.blit(poseStack,mc,barEmpty,x,y,length,width,0,colorMain);", method),
				"the housing is the first blit of _renderHorizontalBar");
		require(bars.indexOf("void_renderHorizontalBar(") == bars.lastIndexOf("void_renderHorizontalBar("),
				"_renderHorizontalBar has no overload for the hook to pick instead");
		require(count(bars, "blitHorizontalFill(poseStack,mc,x,y,barFill,length,width,barFillSprite,ARGB.color(alpha,fillTint));") == 2,
				"both horizontal bars (plain and with the translucent part) draw their fill in its tint");
		require(bars.contains("renderHorizontalMiniFill(poseStack,x,y,length,0,barFill,ARGB.color(alpha,fillTint));"),
				"the mini bar at any length draws its fill in its tint");
		require(bars.contains("0,height-fillVHeight,width,fillVHeight,width,height,fillTint);"),
				"a vertical bar's fill is drawn in its tint");
		String steel = compact(source("client/ui/hud_power/SteelBars.java"));
		int styled = steel.indexOf("publicstaticvoidrenderStyledMini(");
		require(styled >= 0 && steel.indexOf("Bars._renderHorizontalBar(", styled) >= 0
						&& steel.indexOf("Bars._renderHorizontalBar(", styled) < steel.indexOf("BlitFloat.blit(", styled),
				"the mini bar draws its housing through _renderHorizontalBar first");
	}

	/** Every bar draws in the look chosen: the R775 bar, or ROTP's bar with its icon over the left end. */
	private static void verifyBothLooksDrawn() {
		String hud = compact(source("client/ui/hud_power/PowerHud.java"));
		require(count(hud, "renderBar(guiGraphics,this,look.fill(") == 5 && count(hud, "renderBar(guiGraphics,this,PREVIEW);") == 5
						&& hud.contains("AbilityBars.render(guiGraphics.pose(),element.getX()+CoreHudLayout.SHAFT_X,element.getY(),"
								+ "BarSprites.wide(HudElement.screenWidth()),look);"),
				"the stamina bar and the four energy bars are drawn, live and in the preview, as long as the layout has them");
		require(count(hud, "if(UiLook.classic()){") >= 10, "and each of them, drawn and in the preview, has its classic look");
		require(hud.contains("BarReadout.alpha(BarReadout.visibility(),staminaRatio>=1&&!resolve,motion.stillTicks());")
						&& hud.contains("BarReadout.alpha(BarReadout.visibility(),true,motion.stillTicks())"),
				"the bars have their numbers, shown as the player chose: the stamina's until it is full, an energy's while it changes");
		require(count(hud, "extendsEnergyBar{") == 4 && count(hud, "renderPreviewNumber(guiGraphics);") == 4 && count(hud, "renderNumber(guiGraphics,locked);") == 2
						&& count(hud, "renderNumber(guiGraphics,false);") == 2 && hud.contains("staminaBar.tickMotion();energyBar().tickMotion();heldEnergies.tickMotion();"),
				"each of the four energy bars has one");
		require(hud.contains("privatestaticbooleanhasNumber(){return!UiLook.classic()&&BarReadout.visibility()!=BarReadout.Visibility.OFF;}"),
				"the classic look has no number: its column starts 10 px after the bar, so no room is kept for one");
		require(body(hud, "publicHudBoxoccupiedBox(){HudBoxbar=CoreHudLayout.bar(getX(),getY(),UiLook.classic(),CoreHudLayout.INK_STAMINA,screenWidth());")
						.contains("returnhasNumber()?bar.union(numberBox(false)):bar;")
						&& hud.contains("HudBoxbar=CoreHudLayout.bar(getX(),getY(),UiLook.classic(),ink,screenWidth());returnStamina.hasNumber()?bar.union(numberBox(false)):bar;"),
				"a bar's box has its number: one moved to the screen's right edge keeps the number on the screen");
		require(hud.contains(".compact(frame->isElementShown(staminaMiniBar)&&!isElementShown(staminaBar)?null:staminaBar.compactBox())")
						&& hud.contains("returnhasNumber()?CoreHudLayout.bar(getX(),getY(),screenWidth()).union(numberBox(true)):null;")
						&& hud.contains("returnnumberBox(HudLayout.compacted(CoreHudLayout.STAMINA));")
						&& hud.contains(".box(frame->energyBox(false)).compact(frame->Stamina.hasNumber()?energyBox(true):null)")
						&& hud.contains("HudBoxbar=numberUnder?chosen.compactBox():chosen.barBox();if(!isElementShown(heldEnergies)){returnbar;}")
						&& hud.contains("returnnumberBox(HudLayout.compacted(CoreHudLayout.POWER_ENERGY));")
						&& count(hud, "HudBoxnumber=drawnNumberBox();BarReadout.render(guiGraphics,Minecraft.getInstance().font,number.x(),"
								+ "number.y(),") == 4,
				"the number is drawn, live and in the preview, where the layout keeps its room: beside the bar or under it");
		String steelStamina = body(hud, "publicvoidrenderElement(GuiGraphicsguiGraphics,DeltaTrackerdeltaTracker){if(UiLook.classic()){renderClassic(guiGraphics,deltaTracker);");
		require(!steelStamina.contains("?0.5f:1") && steelStamina.contains("floatstaminaRatio=flow.share();")
						&& steelStamina.contains("look.fill(staminaRatio).low(flow.low()).resolve(flow.gold())") && BarLook.LOW_SHARE == 0.25F,
				"in the R775 look resolve mode turns the stamina bar gold instead of dimming it, a quarter or less turns its emblem red");
		String classicStamina = body(hud, "privatevoidrenderClassic(GuiGraphicsguiGraphics,DeltaTrackerdeltaTracker){");
		require(classicStamina.contains("floatalpha=ResolveModeEffect.getResolveEffectLvl(Minecraft.getInstance().player)>=0?0.5f:1;")
						&& classicStamina.contains("Bars.renderHorizontalBar(guiGraphics.pose(),x,y,staminaRatio,BAR_HORIZONTAL_FILL,BlitFloat.NO_TINT,alpha);")
						&& classicStamina.contains("ARGB.color(highlightAlpha*alpha,0xFF0000)")
						&& classicStamina.contains("ICON.render(guiGraphics.pose(),x-12,y-6,ARGB.white(alpha));"),
				"the classic stamina bar is ROTP's: dimmed in resolve mode, the flash a red box, the icon over the bar");
		String classicHamon = body(hud, "privatevoidrenderClassic(GuiGraphicsguiGraphics,DeltaTrackerdeltaTracker,intx,inty,floatenergy,");
		require(classicHamon.contains("if(stability<=0.0F){return;}floatratio=Mth.clamp(energy/stability,0.0F,1.0F);")
						&& classicHamon.contains("Bars.renderShrinkingHorizontalBar(guiGraphics.pose(),x,y,ratio,stabilityRatio,Bars.BAR_HORIZONTAL_FILL,HAMON_COLOR,1.0F);")
						&& classicHamon.contains("ICON.render(guiGraphics.pose(),x-12,y-6,BlitFloat.NO_TINT);")
						&& hud.contains("renderClassic(guiGraphics,deltaTracker,x,y,hamon.getEnergy(),hamon.getBreathStability(),stabilityRatio);")
						&& hud.contains("privatestaticfinalintHAMON_COLOR=0xFFFF00;"),
				"the classic Hamon bar is the official one: as long as the breath's stability, filled by the energy in it, in Hamon yellow");
		require(classicHamon.contains("floatlength=Bars.shrunkLength(stabilityRatio);")
						&& classicHamon.contains("guiGraphics.fill(x+1,y+1,x+Math.round(length)-1,y+Bars.HORIZONTAL_WIDTH-1,ARGB.color(alpha,0xFF0000));"),
				"the no-energy flash covers the shrunk bar only");
		for (String power : new String[] {"VampirismPowerType", "ZombiePowerType", "PillarmanPowerType"}) {
			require(hud.contains("renderClassicBar(guiGraphics,x,y,ratio," + power + ".COLOR,ICON);")
					&& hud.contains("renderClassicBar(guiGraphics,x,y,EnergyBar.PREVIEW_SHARE," + power + ".COLOR,ICON);"),
					"the classic " + power + " bar is ROTP's, in the power's colour, drawn and in the preview");
		}
		require(hud.contains("Bars.renderHorizontalBar(guiGraphics.pose(),x,y,ratio,Bars.BAR_HORIZONTAL_FILL,color,1.0F);icon.render(guiGraphics.pose(),x-12,y-6,BlitFloat.NO_TINT);"),
				"a classic bar is ROTP's one-tint bar with the icon at (bar x - 12, y - 6)");
		require(hud.contains("booleanlocked=hud.isPlayerOutOfBreath();renderBar(guiGraphics,this,look.fill(energyRatio).reserve(stabilityRatio).alert(alert).locked(locked));")
						&& hud.contains("booleanlocked=pillarman.isStoneFormEnabled();renderBar(guiGraphics,this,look.fill(ratio).locked(locked));"),
				"Hamon's breath is the reserve past its energy, being out of breath locks its bar, Stone Form the Pillar Man's");
		require(hud.contains("voidprepareMainPass(){applyLook(UiLook.current());") && hud.contains("booleanclassic=look==UiLook.CLASSIC;")
						&& hud.contains("CoreHudLayout.energyY(classic)") && hud.contains("CoreHudLayout.rightColumnX(classic,screenWidth)")
						&& hud.contains("HudBoxtoggles=CoreHudLayout.standToggles(1,classic,screenWidth);") && hud.contains("CoreHudLayout.skillBarY(classic)")
						&& hud.contains("intbarLength=CoreHudLayout.barLength(classic,screenWidth);")
						&& hud.contains("if(look==placedLook&&barLength==placedBarLength){return;}")
						&& hud.contains("intbarHeight=classic?Bars.HORIZONTAL_WIDTH:BarSprites.Shaft.WIDE.height();"),
				"each frame the bars, the column right of them and the skill bar go to the chosen look's places on this screen");
		require(hud.contains("placeRows(placedLook==UiLook.CLASSIC);")
						&& hud.contains("intenergyY=CoreHudLayout.energyY(classic,gate(staminaBar)||gate(staminaMiniBar));")
						&& hud.contains("if(!classic){return;}intskillBarBottom=gate(controls)?controls.occupiedBox().bottom():-1;HudBoxtoggles=CoreHudLayout.classicStandToggles(1,skillBarBottom);"),
				"the energy bar takes the stamina bar's row unless that shows; in the classic look the toggles go under the skill bar");
		require(count(hud, "super(name,x0,y0,width,height,CoreHudLayout.INK_") == 4,
				"the bars pack by the chosen look's boxes");
		String mini = compact(source("client/ui/hud_power/StaminaMiniBar.java"));
		require(mini.contains("SteelBars.renderStyledMini(guiGraphics.pose(),getX(),getY(),staminaRatio,SteelBars.MINI_STAMINA);")
						&& mini.contains("floatalpha=Math.max((ResolveModeEffect.getResolveEffectLvl(Minecraft.getInstance().player)>=0?0.5F:1)*classicFade.getAlpha(partialTick),ElementTransparency.MIN_ALPHA);")
						&& mini.contains("Bars.renderHorizontalBarMini(poseStack,x,y,staminaRatio,PowerHud.Stamina.BAR_HORIZONTAL_MINI_FILL,BlitFloat.NO_TINT,alpha);")
						&& mini.contains("poseStack.translate(x-6,y-3,0);poseStack.scale(0.5F,0.5F,1);PowerHud.Stamina.ICON.render(poseStack,0,0,ARGB.white(alpha));")
						&& mini.contains("returnUiLook.classic()?showsClassic(") && mini.contains(":shows("),
				"the stamina mini bar is styled, and the official one in the classic look: its icon at half size, dimmed in resolve mode, fading out once full");
		String controls = compact(source("client/ui/hud_power/PowerHudControlsElement.java"));
		require(controls.contains("CoreHudLayout.skillBarReserved(occupiedBox().h(),UiLook.classic())")
						&& controls.contains("PowerHudControlsElement.SLOT_HEIGHT+2,UiLook.classic());"),
				"the skill bar packs from the chosen look's place");
	}

	/**
	 * The small bars of the powers held beside the chosen one (sheet 133): shown while not at rest or just changed, in one row
	 * 15 under the energy bar and 58 apart, clear of that bar, of its number under it and of each other in either look; and
	 * placed with that bar by one box, as they are one element of the layout.
	 */
	private static void verifyHeldEnergies() {
		require(HeldEnergyRow.shows(false, 1000) && HeldEnergyRow.shows(true, 0) && HeldEnergyRow.shows(true, BarReadout.HOLD_TICKS - 1)
						&& !HeldEnergyRow.shows(true, BarReadout.HOLD_TICKS),
				"a small bar shows while its power is not at rest, or has changed in the last " + BarReadout.HOLD_TICKS + " ticks");
		int[] first = CoreHudLayout.heldEnergyAt(0, 16, false, false);
		int[] third = CoreHudLayout.heldEnergyAt(2, 16, false, false);
		require(first[0] == 89 && first[1] == 31 && third[0] == 89 + 2 * 58 && third[1] == 31,
				"the small bars lie in one row where the sheet has them: " + Arrays.toString(first) + ", " + Arrays.toString(third));
		for (boolean classic : new boolean[] {false, true}) {
			for (CoreHudLayout.Energy above : CoreHudLayout.Energy.values()) {
				for (boolean under : classic ? new boolean[] {false} : new boolean[] {false, true}) {
					List<HudBox> before = new ArrayList<>(List.of(CoreHudLayout.bar(CoreHudLayout.BAR_X, 16, classic, above.ink(), 640)));
					if (under) {
						before.add(CoreHudLayout.staminaReadoutUnder(CoreHudLayout.BAR_X, 16, 54, 640));
					}
					for (int i = 0; i < 6; i++) {
						HudBox small = CoreHudLayout.heldEnergy(CoreHudLayout.heldEnergyAt(i, 16, under, classic), classic, CoreHudLayout.INK_PILLARMAN);
						for (HudBox other : before) {
							require(!small.overlaps(other), "small bar " + i + " is clear of what stands before it, classic " + classic
									+ ", number under " + under + ": " + small + " and " + other);
						}
						before.add(small);
					}
				}
			}
		}
		// an add-on's own bar of the classic look, the Ultimate Lifeform's for one, stands in the chosen bar's row (energyRowY)
		for (boolean stamina : new boolean[] {false, true}) {
			int rowY = CoreHudLayout.classicEnergyY(stamina);
			HudBox addOns = new HudBox(CoreHudLayout.BAR_X, rowY, Bars.HORIZONTAL_LENGTH + 8, Bars.HORIZONTAL_WIDTH);
			for (int i = 0; i < 6; i++) {
				HudBox small = CoreHudLayout.heldEnergy(CoreHudLayout.heldEnergyAt(i, rowY, false, true), true, CoreHudLayout.INK_PILLARMAN);
				require(!small.overlaps(addOns), "small bar " + i + " is clear of an add-on's classic bar at y " + rowY + ": " + small
						+ " and " + addOns);
			}
		}
		for (BarSprites.Kind kind : BarSprites.Kind.values()) {
			require((kind.fill(BarSprites.Shaft.SMALL) != null) == (kind != BarSprites.Kind.STAMINA), kind + " has a small fill");
		}
		String hud = compact(source("client/ui/hud_power/PowerHud.java"));
		String row = compact(source("client/ui/hud_power/HeldEnergyRow.java"));
		require(count(hud, "publicHudBoxoccupiedBox(){returnhud.energyBox(false);}") == 1
						&& row.contains("publicHudBoxoccupiedBox(){returnhud.energyBox(false);}")
						&& hud.contains("returnisElementShown(chosen)?bar.union(small):small;"),
				"the energy bar and the small bars are placed by the box of the two together");
		require(hud.contains("return!hud.forContainerMenu.isTrue()&&hud.isChosen(this)&&hasSomethingToShow();")
						&& count(hud, "addHeldEnergy(") == 5 && hud.contains("heldEnergies.tickMotion();"),
				"a big energy bar is the chosen power's alone, and each of the four has its small one");
		require(hud.contains("protectedbooleanatRest(){returnenergy()>=maxEnergy();}")
						&& hud.contains("if(hamon==null||hamon.getForm().breathesByItself()){returnsuper.atRest();}returnhamon.getEnergy()<=0.0F&&isBreathWhole(hamon);"),
				"a power is at rest when it is full; Hamon that has to be breathed when its energy has run out and the breath is whole");
	}

	/**
	 * A page that shows a power's bar (Hamon's introduction, the vampire's stats) shows the HUD's own, or the official port's
	 * bar at its old place in the classic look. Nothing else draws the official bars.
	 */
	private static void verifyPageBars() throws IOException {
		Path root = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core");
		Pattern official = Pattern.compile("(?<![\\w.])Bars\\.render");
		List<String> drawers;
		try (Stream<Path> files = Files.walk(root)) {
			drawers = files.filter(file -> file.toString().endsWith(".java")).map(root::relativize)
					.map(file -> file.toString().replace('\\', '/'))
					.filter(file -> !file.startsWith("client/ui/hud_power/") && !file.startsWith("gametest/")
							&& official.matcher(source(file)).find())
					.sorted().toList();
		}
		require(drawers.equals(List.of("impl/powers/hamon/client/HamonIntroScreen.java",
						"impl/powers/vampirism/client/VampirismStatsScreen.java")),
				"outside the HUD the official port's bars are drawn by " + drawers);
		String intro = compact(source("impl/powers/hamon/client/HamonIntroScreen.java"));
		require(intro.contains("prepareImmediateBlit();if(UiLook.classic()){"
						+ "Bars.renderHorizontalBarWithTranslucent(gui.pose(),x,y,barFill,translucentFill,"
						+ "Bars.BAR_HORIZONTAL_FILL,HAMON_COLOR,1.0F);return;}"),
				"Hamon's introduction draws the official bar in both looks, or no longer in the classic one");
		require(intro.contains("AbilityBars.render(gui.pose(),x+BAR_X,y+BarSprites.BIG_RISE,BarSprites.Shaft.HAMON_PAGE,energyLook.fill(barFill).reserve(translucentFill));")
						&& intro.contains("BAR_X=TEXT_X+BarSprites.BIG_LEFT;")
						&& intro.contains("energyLook=newBarLook(BarSprites.Kind.HAMON);"),
				"Hamon's introduction does not show the bar the new HUD has, with its reserve, from the text's left edge on");
		require(intro.contains("if(UiLook.classic()){renderEnergyBar(gui,x,y,0.0F,1.0F);}else{renderEnergyBar(gui,x,y,0.7F,0.95F);}"),
				"the first example is mostly full in the new look, and the official empty one in the classic");
		require(intro.contains("intbarRoom=UiLook.classic()?0:BAR_ROOM;") && count(intro, "y+=14+barRoom;") == 2
						&& count(intro, "y+=16+barRoom;") == 1,
				"the introduction's text keeps the official places in the classic look and clears the bar's emblem in the new one");
		String stats = compact(source("impl/powers/vampirism/client/VampirismStatsScreen.java"));
		require(stats.contains("PaperKit.text(gui,font,bloodText,classic?windowX+CLASSIC_BAR_X:x,barY-(classic?CLASSIC_NUMBER_RISE:NUMBER_RISE),PaperKit.INK);"
						+ "RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();if(classic){"
						+ "Bars.renderHorizontalBar(gui.pose(),windowX+CLASSIC_BAR_X,barY,bloodRatio,Bars.BAR_HORIZONTAL_FILL,"
						+ "VampirismPowerType.COLOR,1.0F);}else{")
						&& stats.contains("CLASSIC_BAR_X=14;") && stats.contains("CLASSIC_NUMBER_RISE=11;"),
				"the vampire's stats draw the official bar in both looks, or no longer in the classic one");
		require(stats.contains("AbilityBars.render(gui.pose(),x+BarSprites.BIG_LEFT,barY,BarSprites.Shaft.VAMPIRE_PAGE,bloodLook.fill(bloodRatio));")
						&& stats.contains("bloodLook=newBarLook(BarSprites.Kind.VAMPIRE);"),
				"the vampire's stats do not show the bar the new HUD has, from the text's left edge on");
	}

	/** The layout's model of the bars (CoreHudLayout) is the R775 bars as drawn, on a wide screen and on a narrow one. */
	private static void verifyLayout() {
		for (int width : new int[] {640, 480}) {
			int length = width == 640 ? 182 : 118;
			int barX = CoreHudLayout.BAR_X + CoreHudLayout.SHAFT_X;
			HudBox stamina = CoreHudLayout.stamina(false, false, width);
			HudBox energy = CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, false, width);
			require(barX == 89 && stamina.equals(HudBox.ofEdges(barX - 8, CoreHudLayout.STAMINA_Y - 3, barX + length + 10, CoreHudLayout.STAMINA_Y + 10)),
					"the stamina box is the bar from its emblem to its end piece: " + stamina);
			require(energy.equals(stamina.at(stamina.x(), stamina.bottom() + 1)) && CoreHudLayout.ENERGY_Y == 30,
					"the energy bar stands a pixel under it, 14 rows lower: " + energy);
			require(CoreHudLayout.energyY(false, true) == CoreHudLayout.ENERGY_Y && CoreHudLayout.energyY(false, false) == CoreHudLayout.STAMINA_Y,
					"and in its row while no stamina bar shows");
			require(CoreHudLayout.SKILL_BAR_Y > energy.bottom() + 1, "the skill bar starts under the energy bar");
			HudBox reserved = CoreHudLayout.staminaReserved(CoreHudLayout.READOUT_ROOM, width);
			int column = CoreHudLayout.rightColumnX(false, width);
			require(reserved.right() == barX + length + 15 + CoreHudLayout.READOUT_ROOM && column == reserved.right() + 4
							&& CoreHudLayout.staminaReserved(0, width).equals(stamina),
					"the number stands 15 right of the shaft, and its room keeps the right column clear: " + reserved);
			HudBox under = CoreHudLayout.staminaReadoutUnder(CoreHudLayout.BAR_X, CoreHudLayout.STAMINA_Y, CoreHudLayout.READOUT_ROOM, width);
			require(CoreHudLayout.staminaCompact(CoreHudLayout.READOUT_ROOM, width)
							.equals(HudBox.ofEdges(stamina.x(), stamina.y(), stamina.right(), under.bottom()))
							&& under.y() == CoreHudLayout.STAMINA_Y + 8 && under.right() == barX + length - 3 && under.x() > barX + 3,
					"under the bar the number clears the shaft, the end piece and the emblem: " + under);
			require(CoreHudLayout.slimBar(CoreHudLayout.BAR_X, CoreHudLayout.ENERGY_Y, width)
							.equals(HudBox.ofEdges(barX - 2, CoreHudLayout.ENERGY_Y, barX + (width == 640 ? 182 : 68) + 8, CoreHudLayout.ENERGY_Y + 8)),
					"a slim bar in the energy row");
		}
		require(CoreHudLayout.standToggles(2, false).equals(CoreHudLayout.standToggles(2))
						&& CoreHudLayout.standToggles(2).equals(CoreHudLayout.standToggles(2, false, 640))
						&& CoreHudLayout.skillBarReserved(22, false).equals(CoreHudLayout.skillBarReserved(22)),
				"the boxes without a look are the R775 look's, those without a width a wide screen's");
	}

	/**
	 * The classic look's places are the official port's (PowerHud.AbilityHud, HamonEnergyBar, StandToggles at 47ca1ce1):
	 * the bars at (81, 16) 202 long, the range at 81 + 210 + 10, the skill bar at (4, 44), the toggles under it.
	 */
	private static void verifyClassicLayout() {
		require(CoreHudLayout.CLASSIC_BAR_HEIGHT == Bars.HORIZONTAL_WIDTH && Bars.HORIZONTAL_WIDTH == 8, "the classic bars are the official 8 px");
		require(CoreHudLayout.CLASSIC_BAR_LENGTH == Bars.HORIZONTAL_LENGTH && CoreHudLayout.barLength(true, 640) == 202
				&& CoreHudLayout.barLength(true, 480) == 202, "the classic bars are the official 202 px on every screen");
		require(CoreHudLayout.energyY(true) == CoreHudLayout.STAMINA_Y && CoreHudLayout.energyY(false) == CoreHudLayout.ENERGY_Y
						&& CoreHudLayout.classicEnergyY(false) == 16 && CoreHudLayout.classicEnergyY(true) == 28,
				"the classic energy bar on the stamina bar's row (the official HamonEnergyBar's 81, 16), the row under it while both show");
		require(CoreHudLayout.rightColumnX(true, 640) == 301 && CoreHudLayout.rightColumnX(true, 480) == CoreHudLayout.BAR_X + Bars.HORIZONTAL_LENGTH + 8 + 10,
				"the classic range 10 px right of the stamina element, at 301");
		require(CoreHudLayout.skillBarY(true) == 44 && CoreHudLayout.skillBar(101, 22, true).equals(new HudBox(4, 44, 101, 22))
						&& CoreHudLayout.skillBarReserved(22, true).equals(new HudBox(4, 44, 237, 22)),
				"the classic skill bar at (4, 44), packing in the R775 band: the 202 px one reaches the crosshair at 480 px");
		require(CoreHudLayout.stamina(false, true, 640).equals(HudBox.ofEdges(82, 13, 291, 27))
						&& CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, true, 640).equals(HudBox.ofEdges(82, 15, 291, 25))
						&& CoreHudLayout.energy(CoreHudLayout.Energy.VAMPIRE, true, 640).equals(HudBox.ofEdges(82, 13, 291, 27))
						&& CoreHudLayout.energy(CoreHudLayout.Energy.PILLAR_MAN, true, 640).equals(HudBox.ofEdges(81, 11, 291, 28)),
				"the classic bars pack by their icons' ink");
		require(CoreHudLayout.classicEnergy(CoreHudLayout.Energy.HAMON, false).equals(CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, true, 640))
						&& CoreHudLayout.classicEnergy(CoreHudLayout.Energy.PILLAR_MAN, true).equals(HudBox.ofEdges(81, 23, 291, 40)),
				"under the stamina bar, the classic energy bar's box starts 12 lower");
		require(CoreHudLayout.stamina(true, true, 640).equals(HudBox.ofEdges(85, 14, 241, 22))
						&& CoreHudLayout.stamina(true, false, 480).equals(new HudBox(89, 16, 152, 5)),
				"the classic mini bar with its half-size icon's ink at (83, 13); the R775 one alone");
		require(CoreHudLayout.standToggles(3, true).equals(new HudBox(4, 4, 52, 16))
						&& CoreHudLayout.classicStandToggles(3, 70).equals(new HudBox(4, 70, 52, 16))
						&& CoreHudLayout.standRange(100, true, true, 640).equals(new HudBox(301, 16, 100, 21)),
				"the classic toggles at (4, 4), or under the skill bar; the range at 301");
	}

	/** The classic mini bar, as the official: shown while stamina fills, then 30 ticks at full and 10 fading out. */
	private static void verifyClassicMiniFade() {
		ElementTransparency fade = new ElementTransparency();
		require(StaminaMiniBar.showsClassic(true, false, false, 0.5F, fade) && fade.ticks == 40, "filling: shown, the fade held");
		for (int i = 0; i < 39; i++) {
			fade.__tick();
		}
		require(StaminaMiniBar.showsClassic(true, false, false, 1F, fade) && fade.getAlpha(0) == 0.1F,
				"full: still shown 39 ticks on, nearly faded");
		fade.__tick();
		require(!StaminaMiniBar.showsClassic(true, false, false, 1F, fade), "40 ticks after it filled: gone");
		fade.__tick();
		fade.ticks = 25;
		require(fade.getAlpha(0) == 1F, "1.5 s at full alpha before the fade");
		fade.ticks = 0;
		require(!StaminaMiniBar.showsClassic(true, false, true, 0.5F, fade) && fade.ticks == 40,
				"the full bar on screen: no mini bar, and the fade starts over for when it goes");
		fade.ticks = 0;
		require(!StaminaMiniBar.showsClassic(true, false, true, 1F, fade) && fade.ticks == 40,
				"the full bar on screen at full stamina: no mini bar, the fade held for when it goes");
		require(StaminaMiniBar.showsClassic(true, false, false, 1F, fade), "the full bar gone at full stamina: the mini bar shows, then fades");
		require(!StaminaMiniBar.showsClassic(true, true, false, 0.5F, fade) && !StaminaMiniBar.showsClassic(false, false, false, 0.5F, fade),
				"creative or no stamina: none");
	}

	/** The official shrinking bar: its length follows the factor, clamped to the bar. */
	private static void verifyShrinkingBar() {
		require(Bars.shrunkLength(1) == 202 && Bars.shrunkLength(0.5F) == 101 && Bars.shrunkLength(2) == 202 && Bars.shrunkLength(-1) == 0,
				"the bar is 202 at full and shrinks with the factor");
		String bars = compact(source("client/ui/hud_power/Bars.java"));
		String shrinking = body(bars, "publicstaticvoidrenderShrinkingHorizontalBar(");
		require(shrinking.contains("floatlengthLeft=Math.min(fullLength/2,HORIZONTAL_SHRINK_END);")
						&& shrinking.contains("floatlengthRight=Math.min(fullLength-lengthLeft,HORIZONTAL_SHRINK_END);")
						&& shrinking.contains("floatfillULength=(fullLength-2)*safeFill+1;")
						&& shrinking.contains("0,0,fillULength,width,length,width,ARGB.color(alpha,fillTint));")
						&& shrinking.contains("0,0,fullLength,width,length,width,colorMain);")
						&& Bars.HORIZONTAL_SHRINK_END == 6,
				"its six-pixel ends kept, its middle cut, the fill and the scale cut at its end, as the official draws it");
	}

	private static void verifyResolveStrip() throws IOException {
		require(ResolveLevelStrip.WIDTH == 32 && ResolveLevelStrip.HEIGHT == 5 && ResolveLevelStrip.GAP == 2,
				"the Resolve strip is 32 x 5, a row clear of the kanji's ink frame");
		require(ResolveLevelStrip.notchX(1, 4) == 8 && ResolveLevelStrip.notchX(2, 4) == 16 && ResolveLevelStrip.notchX(1, 3) == 10,
				"the strip's notches split it into equal levels");
		require(ResolveLevelStrip.showsLevels(4) && !ResolveLevelStrip.showsLevels(1) && !ResolveLevelStrip.showsLevels(11),
				"the strip is split only while each level keeps three columns");
		require(ResolveLevelStrip.fillWidth(0.5F) == 16 && ResolveLevelStrip.fillWidth(1.5F) == 32 && ResolveLevelStrip.fillWidth(-1) == 0,
				"the fill covers the share of levels reached");
		require(ResolveLevelStrip.TEXTURE.startsWith("textures/hud/v1/"), "the strip is the R775 look's own art");
		BufferedImage strip = image("src/main/resources/assets/jojo_ripples/" + ResolveLevelStrip.TEXTURE);
		require(strip.getWidth() == ResolveLevelStrip.TEXTURE_WIDTH && strip.getHeight() == ResolveLevelStrip.TEXTURE_HEIGHT,
				"the strip texture is " + ResolveLevelStrip.TEXTURE_WIDTH + " x " + ResolveLevelStrip.TEXTURE_HEIGHT);
		for (int x = 0; x < ResolveLevelStrip.TEXTURE_WIDTH; x++) {
			for (int rail : new int[] {0, 4}) {
				require(strip.getRGB(x, rail) == strip.getRGB(x, ResolveLevelStrip.V_FILL + rail) && strip.getRGB(x, 0) == strip.getRGB(x, 4),
						"the rails are the same above and below, empty or filled, at " + x);
			}
		}
		for (int v : new int[] {ResolveLevelStrip.V_EMPTY, ResolveLevelStrip.V_FILL}) {
			require(alpha(strip, 0, v) == 0 && alpha(strip, 31, v) == 0 && luminance(strip.getRGB(0, v + 2)) <= 0.07
					&& luminance(strip.getRGB(31, v + 2)) <= 0.07, "the strip has cut corners and ink ends");
			for (int y = v + 1; y <= v + 3; y++) {
				int notch = strip.getRGB(ResolveLevelStrip.U_NOTCH, y);
				require(notch >>> 24 == 255 && luminance(notch) <= 0.07, "the notch is an ink seam across the trough");
			}
			require(alpha(strip, ResolveLevelStrip.U_NOTCH, v) == 0 && alpha(strip, ResolveLevelStrip.U_NOTCH, v + 4) == 0,
					"the notch leaves the rails alone");
		}
		require(bronze(strip.getRGB(1, 0)) && bronze(strip.getRGB(2, 0)) && bronze(strip.getRGB(29, 0)) && bronze(strip.getRGB(30, 0)),
				"bronze ends on the rails");
		for (int x = 3; x <= 28; x++) {
			require((x % 4 == 0) == (luminance(strip.getRGB(x, 0)) <= 0.07),
					"an ink mark every four columns of the basalt rail, where two, four and eight levels have their notches: " + x);
		}
		for (int x = 1; x <= 30; x++) {
			for (int y = 1; y <= 3; y++) {
				require(strip.getRGB(x, y) == strip.getRGB(1, y) && alpha(strip, x, y) >= 196 && alpha(strip, x, y) <= 218,
						"the trough is even and translucent, its notches drawn by the code: " + x + "," + y);
				int red = strip.getRGB(x, ResolveLevelStrip.V_FILL + y);
				require(red >>> 24 == 255 && (red >> 16 & 255) > (red >> 8 & 255) + 60, "the fill is red: " + x + "," + y);
			}
		}
		String hud = compact(source("client/ui/hud_power/PowerHud.java"));
		require(hud.contains("renderLevelStrip(guiGraphics.pose(),mc,x,y+height+ResolveLevelStrip.GAP,ResolveLevelStrip.fillWidth(StandUtil.resolveLevelFill(standPower)),maxLevel);")
						&& !hud.contains("LEVEL_FILL_COLOR") && !hud.contains("LEVEL_EMPTY_COLOR"),
				"the Resolve strip is drawn from its texture, for the levels reached");
		require(hud.contains("notchX<fillWidth?ResolveLevelStrip.V_FILL:ResolveLevelStrip.V_EMPTY"),
				"a notch over the fill takes the fill's own notch");
		require(hud.contains(":pips!=null?y+height+10:y+height+ResolveLevelStrip.GAP+ResolveLevelStrip.HEIGHT+1;"),
				"the multiplier stands a row under the strip");
	}

	// the R775 look's Resolve: the official kanji's own strokes in three reds in an ink frame, an even ring with no soft
	// pixel, the pips in four cells where the official sprites have them; the classic look keeps the official sprites
	private static void verifyResolveArt() throws IOException {
		String root = "src/main/resources/assets/jojo_ripples/";
		BufferedImage official = image(root + "textures/hud/stand_resolve_horizontal_full.png");
		BufferedImage full = image(root + PowerHud.Resolve.KANJI_FULL.file.getPath());
		BufferedImage empty = image(root + PowerHud.Resolve.KANJI_EMPTY.file.getPath());
		int frame = PowerHud.Resolve.KANJI_FRAME;
		require(frame == 1 && full.getWidth() == 34 && full.getHeight() == 18 && empty.getWidth() == 34 && empty.getHeight() == 18
				&& PowerHud.Resolve.KANJI_FULL.width == 34 && PowerHud.Resolve.KANJI_FULL.height == 18,
				"the kanji is the 32 x 16 bar in a 1 px frame");
		for (int y = 0; y < 18; y++) {
			for (int x = 0; x < 34; x++) {
				int f = full.getRGB(x, y);
				int e = empty.getRGB(x, y);
				if (kanjiShape(official, x - frame, y - frame)) {
					boolean stroke = (official.getRGB(x - frame, y - frame) & 0xFFFFFF) == 0xC6151F;
					require(f == (stroke ? 0xFFDC616B : y >= 14 ? 0xFF871523 : 0xFFBA2635),
							"the full kanji: the official strokes light, the rest deep red, its bottom rows darkest: " + x + "," + y);
					require(e == (stroke ? 0xFF7D484E : 0xFF5E3338), "the empty kanji: the strokes in the lighter rose: " + x + "," + y);
					continue;
				}
				boolean edge = false;
				for (int dy = -1; dy <= 1; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						edge |= kanjiShape(official, x - frame + dx, y - frame + dy);
					}
				}
				require(edge ? f == 0xFF1A080C && e == f : f >>> 24 == 0 && e >>> 24 == 0,
						"the kanji's ink frame on all eight sides, clear beyond it: " + x + "," + y);
			}
		}
		require(PowerHud.Resolve.kanjiFillWidth(0, 32) == 0 && PowerHud.Resolve.kanjiFillWidth(-1, 32) == 0
						&& PowerHud.Resolve.kanjiFillWidth(10, 32) == 11 && PowerHud.Resolve.kanjiFillWidth(27, 32) == 28
						&& PowerHud.Resolve.kanjiFillWidth(32, 32) == 34,
				"the kanji fills from its frame's left column, and its whole frame once full");

		BufferedImage ring = image(root + PowerHud.Resolve.MODE_RING.file.getPath());
		require(ring.getWidth() == 40 && ring.getHeight() == 40, "the mode ring is 40 x 40");
		int studs = 0;
		for (int y = 0; y < 40; y++) {
			for (int x = 0; x < 40; x++) {
				int p = ring.getRGB(x, y);
				require(p >>> 24 == 0 || p >>> 24 == 255, "the mode ring has no soft pixel: " + x + "," + y);
				require(p == ring.getRGB(39 - x, y) && p == ring.getRGB(x, 39 - y), "the mode ring is even on all sides: " + x + "," + y);
				if (p >>> 24 == 0) {
					continue;
				}
				int rgb = p & 0xFFFFFF;
				require(rgb == 0x120F0C || rgb == 0x8C1B26 || rgb == 0xC93943 || rgb == 0x917748, "the ring is ink, two reds and bronze");
				double r = Math.hypot(x - 19.5, y - 19.5);
				require(r >= 15.5 && r <= 19.7, "the ring is a thin band, r 16 to 19.3: " + x + "," + y);
				studs += rgb == 0x917748 ? 1 : 0;
			}
		}
		require(studs == 8 && ring.getRGB(19, 1) == 0xFF917748 && ring.getRGB(1, 20) == 0xFF917748,
				"four bronze studs, two pixels each, at the top, bottom and sides");

		BufferedImage cells = image(root + PowerHud.Resolve.PIP_CELLS.getPath());
		int cell = ResolvePips.CELL;
		require(cells.getWidth() == ResolvePips.CELLS * cell && cells.getHeight() == cell, "the pips are four 6 x 6 cells");
		for (int c = 0; c < ResolvePips.CELLS; c++) {
			int left = c * cell;
			require(alpha(cells, left, 0) == 0 && alpha(cells, left + 5, 0) == 0 && alpha(cells, left, 5) == 0 && alpha(cells, left + 5, 5) == 0,
					"each pip has cut corners");
			boolean bronzeRim = c == ResolvePips.CELL_REACHED || c == ResolvePips.CELL_MODE;
			require(bronze(cells.getRGB(left + 2, 0)) == bronzeRim && bronze(cells.getRGB(left, 2)) == bronzeRim,
					"a reached and a Resolve mode pip have bronze rims, the others ink");
		}
		int bed = cells.getRGB(ResolvePips.CELL_EMPTY * cell + 2, 2);
		int filled = cells.getRGB(ResolvePips.CELL_FILLED * cell + 2, 2);
		int mode = cells.getRGB(ResolvePips.CELL_MODE * cell + 2, 2);
		require(bed >>> 24 >= 196 && bed >>> 24 <= 218 && filled >>> 24 == 255 && (filled >> 16 & 255) > (filled >> 8 & 255) + 100
				&& luminance(mode) > luminance(filled), "an empty pip's bed is translucent, a filled one red, a Resolve mode one brighter");
		require(ResolvePips.x(0, 4) == 1 && ResolvePips.x(3, 4) == 25 && ResolvePips.x(0, 3) == 5 && ResolvePips.x(0, 1) == 13
						&& ResolvePips.Y == 2, "the pips stand where the official sprites have them, fewer than four centred");
		ResolvePips.Shown level = ResolvePips.of(2, 3, 4, -1);
		ResolvePips.Shown modeShown = ResolvePips.of(2, 3, 4, 2);
		require(ResolvePips.count(level) == 4 && ResolvePips.cell(level, 1) == ResolvePips.CELL_FILLED
						&& ResolvePips.cell(level, 2) == ResolvePips.CELL_REACHED && ResolvePips.cell(level, 3) == ResolvePips.CELL_EMPTY
						&& ResolvePips.count(modeShown) == 3 && ResolvePips.cell(modeShown, 0) == ResolvePips.CELL_MODE
						&& ResolvePips.count(ResolvePips.NONE) == 4 && ResolvePips.cell(ResolvePips.NONE, 0) == ResolvePips.CELL_EMPTY,
				"level 2 of a highest 3: two filled, one reached, one empty; Resolve mode at 3: three mode pips");

		String hud = compact(source("client/ui/hud_power/PowerHud.java"));
		String resolve = body(hud, "publicstaticclassResolveextendsHudElement{");
		require(resolve.contains("GuiIconring=classic?RESOLVE_MODE:MODE_RING;")
						&& resolve.contains("renderKanji(guiGraphics.pose(),mc,x,y,width,height,maxAchievedWidth,resolveBarFillWidth(resolveRatio,width));"),
				"in Resolve mode the R775 look draws its own ring, the classic look the official one");
		String kanji = body(resolve, "privatestaticvoidrenderKanji(");
		require(kanji.contains("if(UiLook.classic()){BlitFloat.blit(pose,mc,HORIZONTAL_EMPTY.file,x,y,width,height,0,BlitFloat.NO_TINT);")
						&& kanji.contains("intleft=x-KANJI_FRAME;inttop=y-KANJI_FRAME;")
						&& kanji.contains("BlitFloat.blit(pose,mc,KANJI_EMPTY.file,left,top,KANJI_EMPTY.width,KANJI_EMPTY.height,0,BlitFloat.NO_TINT);"),
				"the classic look draws the official kanji, the R775 look its own in the ink frame round the bar");
		String pips = body(resolve, "privatestaticvoidrenderPips(");
		require(pips.contains("if(!UiLook.classic()){") && pips.contains("PIP_CELLS,x+ResolvePips.x(i,count),y+ResolvePips.Y,")
						&& pips.contains("ResolvePips.cell(pips,i)*ResolvePips.CELL") && pips.contains("PIPS_MODE[pips.modeLevel()-1].render(pose,x,y);"),
				"the R775 pips are cells where the official sprites have them; the classic look keeps the official sprites");
	}

	/** The R775 look's gauges (12-20): the Stand exp, soul and puppet bars, the remote Stand's speed bar, the Hamon exercise bar. */
	private static void verifyGauges() throws IOException {
		String gauges = ASSETS + "v1/gauges/";
		require(LongGauge.WIDTH == SHORT && StandExpBar.WIDTH == SHORT && LongGauge.HEIGHT == 5 && LongGauge.V_FILL == 5
				&& LongGauge.TEXTURE_HEIGHT == 10, "the long gauges are 152 x 5, the fill under the empty gauge");
		require(LongGauge.STAND_EXP.getPath().equals("textures/hud/v1/gauges/stand_exp.png")
				&& LongGauge.SOUL.getPath().equals("textures/hud/v1/gauges/soul.png")
				&& LongGauge.PUPPET_GRIP.getPath().equals("textures/hud/v1/gauges/puppet_grip.png"), "the long gauges draw their own files");
		BufferedImage housing = image(V1 + "bar_horizontal_mini_empty.png");
		for (String name : new String[] {"stand_exp", "soul", "puppet_grip"}) {
			BufferedImage im = image(gauges + name + ".png");
			require(im.getWidth() == SHORT && im.getHeight() == 10, name + ".png is 152 x 10");
			for (int x = 0; x < SHORT; x++) {
				for (int y = 0; y < 5; y++) {
					int expected = tick(x) && y >= 1 && y <= 3 ? 0xE1100D0A : housing.getRGB(x, y);
					require(im.getRGB(x, y) == expected, name + ": the empty gauge is the mini bar's housing in ten cells, at " + x + "," + y);
				}
				require(alpha(im, x, 5) == 0 && alpha(im, x, 9) == 0, name + ": the fill keeps off the outline at " + x);
				for (int y = 6; y <= 8; y++) {
					int p = im.getRGB(x, y);
					require(p == im.getRGB(SHORT - 1 - x, y), name + ": the fill is the same from both ends at " + x + "," + y);
					if (x == 0 || x == SHORT - 1) {
						require(p >>> 24 == 0, name + ": the fill keeps off the ends at row " + y);
					}
					else if (tick(x)) {
						require(p == 0xB4101218, name + ": the fill's notch at " + x + "," + y);
					}
					else if (name.equals("stand_exp")) {
						require(p >>> 24 == 255 && grey(p), "the exp fill is grey, for the skin's tint, at " + x + "," + y);
					}
					else if (name.equals("puppet_grip")) {
						require(p >>> 24 == 255 && hue(p) >= 125 && hue(p) <= 131 && saturation(p) > 0.5F,
								"the puppet's fill is Hierophant's green at " + x + "," + y);
					}
					else {
						require(p >>> 24 == 255 && hue(p) >= 50 && hue(p) <= 60 && saturation(p) > 0.5F,
								"the soul fill is olive gold at " + x + "," + y);
					}
				}
			}
			int cells = 0;
			for (int x = 1; x < SHORT - 1; x++) {
				if (tick(x) || x > 1 && !tick(x - 1)) {
					continue;
				}
				cells++;
				int end = x;
				while (!tick(end + 1) && end + 1 < SHORT - 1) {
					end++;
				}
				require(end - x + 1 == 14, name + ": the cell at " + x + " is 14 wide, was " + (end - x + 1));
				int middle = x + 6;
				require(luminance(im.getRGB(middle, 6)) > luminance(im.getRGB(middle, 7))
								&& luminance(im.getRGB(middle, 7)) > luminance(im.getRGB(middle, 8)),
						name + ": the cell at " + x + " is lighter above than below");
				require(luminance(im.getRGB(x, 7)) < luminance(im.getRGB(middle, 7)) && luminance(im.getRGB(end, 7)) < luminance(im.getRGB(middle, 7)),
						name + ": the cell at " + x + " ends a tone down");
				double top = 0;
				for (int c = x; c <= end; c++) {
					top = Math.max(top, luminance(im.getRGB(c, 6)));
				}
				int run = 0;
				for (int c = x; c <= end; c++) {
					run = luminance(im.getRGB(c, 6)) == top ? run + 1 : 0;
					require(run <= 4, name + ": the light row of the cell at " + x + " is broken, not a line");
				}
			}
			require(cells == 10, name + " has ten cells, had " + cells);
		}

		BufferedImage speed = image(gauges + "stand_movement_speed.png");
		require(speed.getWidth() == 32 && speed.getHeight() == 16, "the speed gauge file holds the empty and the full gauge, 16 x 16 each");
		int[] segments = {speed.getRGB(23, 2), speed.getRGB(23, 7), speed.getRGB(23, 12)};
		require(luminance(segments[0]) > luminance(segments[1]) && luminance(segments[1]) > luminance(segments[2]),
				"the speed fill is in three steps, lighter higher up");
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				int empty = speed.getRGB(x, y);
				int full = speed.getRGB(16 + x, y);
				require(empty == speed.getRGB(15 - x, y) && full == speed.getRGB(31 - x, y), "the speed gauge is even at " + x + "," + y);
				require((empty >>> 24 == 0 || empty >>> 24 == 0xCE || empty >>> 24 == 255) && (full >>> 24 == 0 || full >>> 24 == 255),
						"no soft pixel in the speed gauge at " + x + "," + y);
				require(x >= 5 && x <= 10 || empty >>> 24 == 0 && full >>> 24 == 0, "the speed gauge is 6 wide, at 5..10");
				boolean inside = x >= 6 && x <= 9 && y >= 1 && y <= 14;
				if (!inside) {
					require(empty == full, "the full speed gauge's frame is the empty one's at " + x + "," + y);
					continue;
				}
				int segment = y <= 4 ? 0 : y <= 9 ? 1 : 2;
				require(empty >>> 24 == 0xCE, "the empty speed gauge's trough is translucent at " + x + "," + y);
				require(full >>> 24 == 255 && (full & 255) > (full >> 16 & 255), "the speed fill is cyan blue at " + x + "," + y);
				require(x == 7 || x == 8 ? full == segments[segment] : luminance(full) < luminance(segments[segment]),
						"the speed fill's steps are darker at their sides, at " + x + "," + y);
			}
		}
		require((speed.getRGB(5, 0) >>> 24) == 0 && speed.getRGB(5, 1) == 0xFF120F0C && speed.getRGB(6, 0) == 0xFF120F0C
				&& bronze(speed.getRGB(7, 0)) && bronze(speed.getRGB(8, 15)), "the speed gauge is outlined in ink, cut at the corners, a bronze point at each end");

		BufferedImage exercise = image(gauges + "hamon_exercise.png");
		require(exercise.getWidth() == 92 && exercise.getHeight() == 14, "the exercise bar file holds the empty bar and its fill, 92 x 7 each");
		for (int y = 0; y < 7; y++) {
			for (int x = 0; x < 92; x++) {
				int empty = exercise.getRGB(x, y);
				int fill = exercise.getRGB(x, 7 + y);
				require(empty == exercise.getRGB(91 - x, y), "the exercise bar is even at " + x + "," + y);
				if (x < 2 || x > 89 || y < 2 || y > 4) {
					require(empty == fill, "the exercise fill's frame is the empty bar's at " + x + "," + y);
					continue;
				}
				require(empty >>> 24 == 0xCE, "the exercise bar's trough is translucent at " + x + "," + y);
				require(fill >>> 24 == 255 && (fill & 255) > (fill >> 16 & 255) + 60, "the exercise fill is a deep Hamon blue at " + x + "," + y);
			}
		}
		require((exercise.getRGB(0, 0) >>> 24) == 0 && exercise.getRGB(1, 0) == 0xFF120F0C && exercise.getRGB(0, 3) == 0xFF120F0C
				&& bronze(exercise.getRGB(1, 1)) && bronze(exercise.getRGB(3, 1)) && bronze(exercise.getRGB(1, 3))
				&& !bronze(exercise.getRGB(4, 1)), "the exercise bar is outlined in ink with 3 px bronze ends");

		String exp = compact(source("client/ui/hud_misc/StandExpBar.java"));
		require(body(exp, "privatestaticvoidrenderBar(").contains(
						"if(!UiLook.classic()){LongGauge.render(guiGraphics,mc,LongGauge.STAND_EXP,x,y,filled,color);return;}"),
				"the R775 look draws its Stand exp gauge, the classic look the official bar");
		String soul = compact(source("subsystems/soul/client/ControllerSoul.java"));
		String soulBar = body(soul, "publicstaticvoidrenderSoulBar(");
		require(soulBar.contains("if(!UiLook.classic()){LongGauge.render(guiGraphics,Minecraft.getInstance(),LongGauge.SOUL,"
						+ "box.x(),box.y(),fill,BlitFloat.NO_TINT);return;}"), "the R775 look draws its soul gauge");
		String gauge = compact(source("client/ui/hud_misc/LongGauge.java"));
		require(gauge.contains("RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();")
						&& gauge.contains("0,V_FILL,shown,HEIGHT,WIDTH,TEXTURE_HEIGHT,fillTint);")
						&& gauge.contains("0,0,WIDTH,HEIGHT,WIDTH,TEXTURE_HEIGHT,BlitFloat.NO_TINT);"),
				"a long gauge blends its translucent trough and tints only its fill");
		String controller = compact(source("subsystems/entity_puppetcontrol/client/stand/ClientStandController.java"));
		String speedBar = body(controller, "publicstaticvoidrenderSpeedBar(");
		require(speedBar.contains("if(!UiLook.classic()){renderSpeedGauge(guiGraphics,mc,x,y,speed,color);return;}")
						&& speedBar.contains("ONE_MINUS_DST_COLOR") && speedBar.contains("SPEED_BAR_EMPTY") && speedBar.contains("SPEED_BAR_FULL"),
				"the R775 look draws its speed gauge, the classic look the official one with its inverted blend");
		String speedGauge = body(controller, "privatestaticvoidrenderSpeedGauge(");
		require(!speedGauge.contains("ONE_MINUS") && speedGauge.contains("RenderSystem.defaultBlendFunc();")
						&& speedGauge.contains("floatfillY=SPEED_GAUGE_FILL_TOP+SPEED_GAUGE_FILL_HEIGHT*(1-height);")
						&& speedGauge.contains("floatshown=SPEED_GAUGE_FILL_TOP+SPEED_GAUGE_FILL_HEIGHT-fillY;")
						&& controller.contains("SPEED_GAUGE_FILL_TOP=1;") && controller.contains("SPEED_GAUGE_FILL_HEIGHT=14;")
						&& controller.contains("SPEED_GAUGE=JojoMod.resLoc(\"textures/hud/v1/gauges/stand_movement_speed.png\");"),
				"the R775 speed gauge blends plainly and fills the 14 rows inside its frame");
		String hamon = compact(source("impl/powers/hamon/client/HamonTrainingHudFeedback.java"));
		String exerciseBar = body(hamon, "privatestaticvoidrenderExerciseBar(");
		require(exerciseBar.contains("intfillWidth=Math.min(EXERCISE_FILL_WIDTH,EXERCISE_FILL_WIDTH*ticks/maxTicks);")
						&& exerciseBar.contains("EXERCISE_GAUGE,x+2,y+2,fillWidth,3,1,2,EXERCISE_BAR_HEIGHT+2,fillWidth,3,")
						&& hamon.contains("EXERCISE_FILL_WIDTH=88;")
						&& hamon.contains("EXERCISE_GAUGE=JojoMod.resLoc(\"textures/hud/v1/gauges/hamon_exercise.png\");"),
				"the R775 exercise bar fills the 88 x 3 inside its frame");
	}

	private static boolean kanjiShape(BufferedImage official, int x, int y) {
		return x >= 0 && y >= 0 && x < official.getWidth() && y < official.getHeight() && alpha(official, x, y) != 0;
	}

	/** A cell seam of the bar: the ticks and the 50 % seam at 75..76. */
	private static boolean tick(int x) {
		return contains(MINI_NOTCHES, x);
	}

	private static boolean contains(int[] values, int x) {
		for (int v : values) {
			if (v == x) {
				return true;
			}
		}
		return false;
	}

	private static boolean bronze(int argb) {
		return argb >>> 24 == 255 && contains(BRONZE, argb & 0xFFFFFF);
	}

	/** The spec's relative luminance, 0..1. */
	private static double luminance(int argb) {
		return (0.2126 * (argb >> 16 & 255) + 0.7152 * (argb >> 8 & 255) + 0.0722 * (argb & 255)) / 255;
	}

	private static int alpha(BufferedImage im, int x, int y) {
		return im.getRGB(x, y) >>> 24;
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

	private static float saturation(int argb) {
		return java.awt.Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null)[1];
	}

	private static BufferedImage image(String relative) throws IOException {
		return ImageIO.read(Path.of(System.getProperty("user.dir")).resolve(relative).toFile());
	}

	private static String sha256(String relative) throws IOException {
		try {
			byte[] bytes = Files.readAllBytes(Path.of(System.getProperty("user.dir")).resolve(relative));
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static int count(String text, String part) {
		int n = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
			n++;
		}
		return n;
	}

	/** The compacted text from {@code start} to the brace that closes the block it opens. */
	private static String body(String compact, String start) {
		int at = compact.indexOf(start);
		require(at >= 0, "found " + start);
		int open = compact.indexOf('{', at);
		int depth = 0;
		for (int i = open; i < compact.length(); i++) {
			char c = compact.charAt(i);
			if (c == '{') {
				depth++;
			}
			else if (c == '}' && --depth == 0) {
				return compact.substring(at, i + 1);
			}
		}
		throw new IllegalStateException("HudBarsSmokeTest: no end to " + start);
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
