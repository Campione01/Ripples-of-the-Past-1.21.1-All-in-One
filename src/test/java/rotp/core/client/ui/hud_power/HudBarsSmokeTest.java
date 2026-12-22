package rotp.core.client.ui.hud_power;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_misc.LongGauge;
import rotp.core.client.ui.hud_misc.StandExpBar;
import rotp.core.client.ui.utils.ElementTransparency;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.HudBarNumbers;
import rotp.core.config.client.StandToggle;
import rotp.core.config.client.UiStyle;

/**
 * The HUD bars in their two looks (owner 12-15). The R775 look, the default (SteelBars, textures/hud/v1/bars), in antique
 * bronze (owner 12-20): a warm ink outline, basalt rails with bronze end brackets and a 50 % clasp, the same on every
 * side (no light top-left, dark bottom-right), a translucent trough of ten cells, fills in four tones light to deep with
 * no unbroken light line, each power in its own colours, icons kept as 1.16 drew them in a symmetric cut-corner socket,
 * with the motion and the number beside the bar. The classic look (Bars, textures/hud/bars): the official 1.21.1 port's
 * bars, textures and places (owner 12-16: the classic look is the official one, nothing lengthened or shortened). Checks
 * the textures, that every bar draws in both looks, and that every housing still goes through the blit add-ons hook.
 */
public final class HudBarsSmokeTest {
	private static final String ASSETS = "src/main/resources/assets/jojo_ripples/textures/hud/";
	private static final String V1 = ASSETS + "v1/bars/";
	private static final String CLASSIC = ASSETS + "bars/";
	private static int checks;

	/** The Stand exp and soul bars' length since the owner's "都縮短" (12-03): the mini bar's. */
	private static final int SHORT = 152;
	/** The R775 bar's ten cells of 14 around the 50 % seam at 75..76, under the clasp at 74..77. */
	private static final int[] TICKS = {15, 30, 45, 60, 91, 106, 121, 136};
	private static final int[] MINI_NOTCHES = {15, 30, 45, 60, 75, 76, 91, 106, 121, 136};
	private static final String[] POWERS = {"stamina", "hamon", "vampire", "pillarman", "zombie"};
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
		verifyHousing();
		verifyFills();
		verifyStates();
		verifySockets();
		verifyMini();
		verifyFillGeometry();
		verifyMotion();
		verifyReadout();
		verifyReadoutRoom();
		verifyTogglesRow();
		verifyClassicTextures();
		verifyLengths();
		verifyHooksAndTints();
		verifyBothLooksDrawn();
		verifyPageBars();
		verifyLayout();
		verifyClassicLayout();
		verifyClassicMiniFade();
		verifyShrinkingBar();
		verifyResolveStrip();
		verifyResolveArt();
		verifyGauges();
		LookBarsSmokeTest.run();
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

	private static void verifyHousing() throws IOException {
		for (String name : new String[] {"bar_horizontal_empty.png", "bar_horizontal_locked.png"}) {
			BufferedImage im = image(V1 + name);
			require(im.getWidth() == 152 && im.getHeight() == 8, name + " is 152 x 8");
			require(alpha(im, 0, 0) == 0 && alpha(im, 151, 0) == 0 && alpha(im, 0, 7) == 0 && alpha(im, 151, 7) == 0
					&& alpha(im, 1, 0) == 255 && alpha(im, 0, 1) == 255, name + ": corners cut by one pixel, edges square");
			boolean hatched = name.equals("bar_horizontal_locked.png");
			for (int x = 0; x < 152; x++) {
				for (int y = 0; y < 8; y++) {
					// the locked trough's hatch slants; its frame is even all round
					boolean hatch = hatched && y >= 2 && y <= 5 && x >= 2 && x <= 149;
					require(hatch || im.getRGB(x, y) == im.getRGB(x, 7 - y), name + ": the same above and below at " + x + "," + y);
					boolean ends = x <= 4 || x >= 147;
					if (!hatch && (ends || y == 0)) {
						require(im.getRGB(x, y) == im.getRGB(151 - x, y),
								name + ": the outline and end brackets are the same either side at " + x + "," + y);
					}
					else if (y == 1) {
						double rail = luminance(im.getRGB(x, y));
						require(x >= 74 && x <= 77 || rail >= 0.14 && rail <= 0.30,
								name + ": a quiet basalt rail (L 0.14..0.30) at " + x + ": " + rail);
					}
					else if (y <= 5) {
						require(light(im.getRGB(x, y)) < light(im.getRGB(x, 1)),
								name + ": the trough is darker than the rail at " + x + "," + y);
					}
				}
			}
			for (int x = 1; x <= 150; x++) {
				require(luminance(im.getRGB(x, 0)) <= 0.12, name + ": warm ink outside at " + x);
			}
		}
		BufferedImage empty = image(V1 + "bar_horizontal_empty.png");
		int bronze = 0;
		int opaque = 0;
		for (int x = 0; x < 152; x++) {
			for (int y = 0; y < 8; y++) {
				int argb = empty.getRGB(x, y);
				opaque += argb >>> 24 == 255 ? 1 : 0;
				if (bronze(argb)) {
					bronze++;
					require(luminance(argb) <= 0.48 && (x <= 4 || x >= 147 || x >= 74 && x <= 77),
							"bronze only at the end brackets and the 50 % clasp, never brighter than L 0.48, at " + x + "," + y);
				}
			}
			if (x >= 5 && x <= 146) {
				int trough = empty.getRGB(x, 3) >>> 24;
				require(trough == 0xCE || trough == 0xE1 && contains(MINI_NOTCHES, x),
						"the trough is translucent (81 %), its cell lines 88 %, at " + x);
			}
		}
		require(bronze <= 0.18 * opaque, "the bronze stays inside its budget: " + bronze + " of " + opaque);
		for (int tick : TICKS) {
			require(light(empty.getRGB(tick, 1)) < light(empty.getRGB(tick + 2, 1))
							&& light(empty.getRGB(tick, 3)) < light(empty.getRGB(tick + 2, 3)),
					"the rails and the trough have a notch at the cell edge " + tick);
		}
		require(empty.getRGB(75, 1) == empty.getRGB(2, 1) && bronze(empty.getRGB(SteelBars.CLASP_X, 1))
						&& light(empty.getRGB(75, 1)) > light(empty.getRGB(70, 1)),
				"the rails' 50 % clasp matches the end brackets' core");
		BufferedImage locked = image(V1 + "bar_horizontal_locked.png");
		require(light(locked.getRGB(40, 1)) < light(empty.getRGB(40, 1)) && !bronze(locked.getRGB(2, 1))
						&& !bronze(locked.getRGB(75, 1)) && locked.getRGB(40, 3) != locked.getRGB(42, 3),
				"the locked housing is duller basalt with no bronze and a hatched trough");
	}

	private static void verifyFills() throws IOException {
		int[] mains = {0xB83135, 0xCFA026, 0xAE2232, 0xC27A25, 0x85A028};
		for (int p = 0; p < POWERS.length; p++) {
			String name = "bar_horizontal_" + POWERS[p] + ".png";
			BufferedImage atlas = image(V1 + name);
			require(atlas.getWidth() == 152 && atlas.getHeight() == SteelBars.ATLAS_HEIGHT, name + " is 152 x 15");
			require((atlas.getRGB(10, 1) & 0xFFFFFF) == mains[p], name + ": its main tone at the start");
			for (int x = 0; x < 152; x++) {
				boolean inside = x >= SteelBars.FILL_START && x < SteelBars.FILL_LIMIT;
				require((alpha(atlas, x, 0) > 0) == inside && (alpha(atlas, x, 0) == 255) == (inside && !tick(x)),
						name + ": the fill spans 2..149, its cell seams translucent, nothing in the end brackets, at " + x);
				for (int row = 0; row < SteelBars.ATLAS_HEIGHT; row++) {
					require(!inside || alpha(atlas, x, row) == 0 || luminance(atlas.getRGB(x, row)) <= 0.84,
							name + ": no near-white anywhere (gold at most L 0.84) at " + x + "," + row);
				}
				if (inside && !tick(x)) {
					double top = Math.max(light(atlas.getRGB(x, 0)), light(atlas.getRGB(x, 1)));
					require(top > light(atlas.getRGB(x, 2)) && light(atlas.getRGB(x, 1)) > light(atlas.getRGB(x, 2))
									&& light(atlas.getRGB(x, 2)) > light(atlas.getRGB(x, 3)),
							name + ": four tones, light on top to deep below, at " + x);
				}
				boolean edge = inside && x < SteelBars.FILL_LIMIT - 1 && !tick(x);
				require((alpha(atlas, x, SteelBars.ATLAS_EDGE_V) == 255) == edge
								&& (!edge || light(atlas.getRGB(x, SteelBars.ATLAS_EDGE_V)) >= light(atlas.getRGB(x, 1))),
						name + ": a lit leading edge wherever the fill can end, none on a seam, at " + x);
				for (int row = 0; row < 4; row++) {
					if (alpha(atlas, x, SteelBars.ATLAS_SHIMMER_V + row) > 0) {
						int frame = Math.floorDiv(x + 3 - SteelBars.SHIMMER_FIRST_X, SteelBars.SHIMMER_STEP);
						int glint = SteelBars.SHIMMER_FIRST_X + SteelBars.SHIMMER_STEP * frame;
						require(frame >= 0 && frame < BarMotion.SHIMMER_FRAMES && x >= glint - 3 && x < glint + 3 && !tick(x),
								name + ": shimmer only inside a frame's six columns, never on a notch, at " + x);
					}
				}
			}
			for (int t : TICKS) {
				require(light(atlas.getRGB(t, 1)) < light(atlas.getRGB(t + 2, 1)), name + ": the fill has a groove at the cell edge " + t);
			}
			int start = SteelBars.FILL_START;
			for (int seam : new int[] {15, 30, 45, 60, 75, 91, 106, 121, 136, SteelBars.FILL_LIMIT}) {
				int tones = 0;
				int first = atlas.getRGB(start, 0);
				for (int x = start; x < seam; x++) {
					tones += atlas.getRGB(x, 0) != first ? 1 : 0;
				}
				require(tones > 0, name + ": the cell at " + start + " breaks its top row, no unbroken light line");
				start = seam == 75 ? 77 : seam + 1;
			}
		}
		BufferedImage stamina = image(V1 + "bar_horizontal_stamina.png");
		int[] columns = {10, 38, 68, 90, 130};
		float last = -90;
		for (int x : columns) {
			float hue = hue(stamina.getRGB(x, 1));
			hue = hue > 300 ? hue - 360 : hue;
			require(hue > last, "the stamina fill turns from red to green along the bar: " + hue + " at " + x);
			last = hue;
		}
		require(hue(stamina.getRGB(77, 1)) - hue(stamina.getRGB(74, 1)) > 30, "a hard step at the 50 % clasp");
		BufferedImage vampire = image(V1 + "bar_horizontal_vampire.png");
		double below = 0;
		double above = 0;
		for (int i = 0; i < 12; i++) {
			below += light(vampire.getRGB(108 + i, 1));
			above += light(vampire.getRGB(123 + i, 1));
		}
		require(above > below + 12 * 8, "the vampire's blood glows brighter from 80 %");
	}

	private static void verifyStates() throws IOException {
		BufferedImage states = image(V1 + "bar_horizontal_states.png");
		require(states.getWidth() == 152 && states.getHeight() == SteelBars.STATES_HEIGHT, "the states are 152 x 36");
		for (int v : new int[] {SteelBars.STATES_ALERT_V, SteelBars.STATES_RESOLVE_V}) {
			for (int x = 0; x < 152; x++) {
				for (int y = 0; y < SteelBars.WIDTH; y++) {
					boolean rim = (y == 1 || y == 6) && x >= 1 && x <= 150 || (x == 1 || x == 150) && y >= 2 && y <= 5;
					require((alpha(states, x, v + y) == 255) == rim,
							"the alert and gold rims recolour the rails and end brackets only, at " + x + "," + y);
					if (rim) {
						require(states.getRGB(x, v + y) == states.getRGB(151 - x, v + y) && states.getRGB(x, v + y) == states.getRGB(x, v + 7 - y),
								"the state rims are the same on every side at " + x + "," + y);
					}
				}
			}
		}
		int alert = states.getRGB(40, SteelBars.STATES_ALERT_V + 1);
		int gold = states.getRGB(40, SteelBars.STATES_RESOLVE_V + 1);
		require((hue(alert) < 10 || hue(alert) > 340) && luminance(alert) <= 0.42, "the alert rim is a dark crimson");
		require(hue(gold) > 35 && hue(gold) < 55 && luminance(gold) <= 0.72, "the resolve rim is a sunk gold");
		for (int frame = 0; frame < BarMotion.SHEEN_FRAMES; frame++) {
			int lit = 0;
			for (int x = 0; x < 152; x++) {
				int glint = states.getRGB(x, SteelBars.STATES_SHEEN_V + frame);
				if (glint >>> 24 > 0) {
					lit++;
					require(!tick(x) && x >= SteelBars.FILL_START && x < SteelBars.FILL_LIMIT
									&& Math.floorMod(x - 5 - 4 * frame, 16) < 2 && luminance(glint) <= 0.84,
							"the sheen is two-column gold glints every 16, four columns on each frame, in the cells only, at " + x);
				}
			}
			require(lit >= 16, "each sheen frame lights its glints, frame " + frame + ": " + lit);
		}
		require(alpha(states, 20, SteelBars.STATES_GHOST_V) > 0
						&& states.getRGB(20, SteelBars.STATES_GHOST_V) != states.getRGB(21, SteelBars.STATES_GHOST_V),
				"the drain ghost is a checkerboard");
		require(states.getRGB(20, SteelBars.STATES_RESERVE_V) != states.getRGB(21, SteelBars.STATES_RESERVE_V)
						&& light(states.getRGB(15, SteelBars.STATES_RESERVE_V)) < light(states.getRGB(20, SteelBars.STATES_RESERVE_V))
						&& alpha(states, 149, SteelBars.STATES_RESERVE_V) > 0,
				"Hamon's reserve is a hatch with the cells' seams, to the bar's end");
		int v = SteelBars.STATES_SPRITES_V;
		BufferedImage housing = image(V1 + "bar_horizontal_empty.png");
		for (int i = 0; i < SteelBars.CLASP_WIDTH; i++) {
			int u = SteelBars.SPRITE_CLASP_U + i;
			require(alpha(states, u, v) == 0 && states.getRGB(u, v + 1) == housing.getRGB(SteelBars.CLASP_X + i, 1)
							&& alpha(states, u, v + 2) == 0 && alpha(states, u, v + 5) == 0 && states.getRGB(u, v + 6) == states.getRGB(u, v + 1),
					"the clasp recolours the rails only, in the housing's bronze, at " + i);
		}
		int low = states.getRGB(SteelBars.SPRITE_CLASP_LOW_U + 1, v + 1);
		require((hue(low) < 15 || hue(low) > 340) && luminance(low) <= 0.42, "below half the clasp turns a dark red");
		int resolveClasp = states.getRGB(SteelBars.SPRITE_CLASP_RESOLVE_U + 1, v + 1);
		require(hue(resolveClasp) > 35 && hue(resolveClasp) < 55, "in resolve mode the clasp is gold");
		require(light(states.getRGB(SteelBars.SPRITE_PIN_LIT_U, v + 1)) > light(states.getRGB(SteelBars.SPRITE_PIN_DIM_U, v + 1))
						&& alpha(states, SteelBars.SPRITE_PIN_LIT_U, v + 2) == 0,
				"the vampire's pin in the rails lights up");
		require(alpha(states, SteelBars.SPRITE_CEILING_PIN_U, v + 1) == 0 && alpha(states, SteelBars.SPRITE_CEILING_PIN_U, v + 2) == 255
						&& alpha(states, SteelBars.SPRITE_CEILING_PIN_U, v + 5) == 255 && alpha(states, SteelBars.SPRITE_SHADOW_U, v + 3) > 0,
				"the reserve's ceiling pin and the fill's cut span the trough");
	}

	private static void verifySockets() throws IOException {
		BufferedImage sockets = image(V1 + "bar_socket.png");
		require(sockets.getWidth() == 80 && sockets.getHeight() == 40, "the sockets are 80 x 40");
		for (int s = 0; s < 4; s++) {
			int u = s * SteelBars.SOCKET_SIZE;
			require(alpha(sockets, u, 0) == 0 && alpha(sockets, u + 3, 1) == 0 && alpha(sockets, u + 4, 1) == 255
					&& alpha(sockets, u + 1, 3) == 0 && alpha(sockets, u + 1, 4) == 255 && alpha(sockets, u + 10, 0) == 0
					&& luminance(sockets.getRGB(u + 10, 1)) <= 0.12,
					"socket " + s + ": an 18 px octagon with cut corners and a warm ink outline inside its 20 px");
			for (int x = 0; x < 20; x++) {
				for (int y = 0; y < 20; y++) {
					int here = sockets.getRGB(u + x, y);
					require(here == sockets.getRGB(u + 19 - x, y) && here == sockets.getRGB(u + x, 19 - y),
							"socket " + s + " is even on all four sides at " + x + "," + y);
					int a = here >>> 24;
					require(a == 0 || a == 255 || a >= 196 && a <= 218, "socket " + s + ": a solid frame over an 80 % bed at " + x + "," + y);
				}
			}
		}
		int studs = 0;
		for (int x = 0; x < 20; x++) {
			for (int y = 0; y < 20; y++) {
				studs += bronze(sockets.getRGB(x, y)) ? 1 : 0;
			}
		}
		require(studs == 8 && bronze(sockets.getRGB(9, 2)) && bronze(sockets.getRGB(2, 10)),
				"the normal socket's bronze: two pixels at the middle of each side");
		int slash = 0;
		int redDown = 0;
		int redUp = 0;
		for (int i = 5; i <= 14; i++) {
			int stone = sockets.getRGB(i, 20 + i);
			slash += stone >>> 24 == 255 && saturation(stone) < 0.2F && light(stone) > 90 ? 1 : 0;
			redDown += red(sockets.getRGB(20 + i, 20 + i)) ? 1 : 0;
			redUp += red(sockets.getRGB(20 + i, 20 + 19 - i)) ? 1 : 0;
		}
		require(slash == 10 && alpha(sockets, 14, 20 + 5) == 0, "the Stone Form lock is one grey slash");
		require(redDown >= 9 && redUp >= 9, "the out-of-breath lock is a red cross");
	}

	private static boolean red(int argb) {
		return argb >>> 24 == 255 && (hue(argb) < 10 || hue(argb) > 340) && saturation(argb) > 0.4F;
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
		require(SteelBars.fillEnd(0) == 2 && SteelBars.fillEnd(1) == 150 && SteelBars.fillEnd(0.5F) == 76 && SteelBars.fillEnd(-1) == 2
				&& SteelBars.fillEnd(3) == 150, "the fill ends between columns 2 and 150");
		require(SteelBars.fillEnd(SteelBars.LENGTH_MINI, 1, 0.5F) == 76 && SteelBars.fillEnd(SteelBars.LENGTH_MINI, 1, 1) == 151,
				"the mini bar's fill ends between columns 1 and 151");
		require(SteelBars.LENGTH == 152 && SteelBars.WIDTH == 8 && SteelBars.LENGTH_MINI == 152 && SteelBars.WIDTH_MINI == 5
						&& SteelBars.FILL_Y == 2 && SteelBars.FILL_ROWS == 4 && SteelBars.CLASP_X == 74 && SteelBars.CLASP_WIDTH == 4,
				"the R775 bar is 152 x 8 with its fill in rows 2..5 and the clasp at 74..77, its mini bar 152 x 5");
		require(Bars.HORIZONTAL_LENGTH == 202 && Bars.HORIZONTAL_WIDTH == 8 && Bars.HORIZONTAL_LENGTH_MINI == 152
						&& Bars.HORIZONTAL_WIDTH_MINI == 5 && Bars.VERTICAL_HEIGHT == 102 && Bars.VERTICAL_WIDTH == 8
						&& Bars.VERTICAL_HEIGHT_MINI == 77 && Bars.VERTICAL_WIDTH_MINI == 5 && Bars.HORIZONTAL_MINI_END == 6,
				"the classic bars are the official port's: 202 x 8, mini 152 x 5 (six fixed end columns at any length), 8 x 102, 5 x 77");
	}

	private static void verifyMotion() {
		BarMotion m = new BarMotion();
		m.tick(0.5F, false);
		require(m.ghost() < 0 && m.shimmerFrame() < 0 && !m.rising(), "a first sample shows no motion");
		m.tick(0.4F, false);
		require(m.ghost() == 0.5F && m.draining(), "a drop leaves a ghost where the value was");
		int ticks = 0;
		while (m.ghost() >= 0 && ticks < 20) {
			m.tick(0.4F, false);
			ticks++;
		}
		require(ticks >= BarMotion.GHOST_HOLD_TICKS + BarMotion.GHOST_CLOSE_TICKS - 1
				&& ticks <= BarMotion.GHOST_HOLD_TICKS + BarMotion.GHOST_CLOSE_TICKS + 1,
				"the ghost holds, then closes on the value in about 8 ticks: " + ticks);
		m.tick(0.3F, false);
		m.tick(0.2F, false);
		require(m.ghost() == 0.4F, "a run of drops keeps the ghost at its start");
		m.tick(0.45F, false);
		require(m.ghost() < 0, "a rise past the ghost ends it");
		require(m.rising() && m.shimmerFrame() == 0 && m.beadFrame() == 0, "a rise starts the shimmer and the bead");
		for (int i = 1; i < BarMotion.SHIMMER_CYCLE; i++) {
			m.tick(0.45F + 0.001F * i, false);
			require(m.shimmerFrame() == i / BarMotion.SHIMMER_FRAME_TICKS && m.beadFrame() == (i / BarMotion.BEAD_FRAME_TICKS) % 2,
					"the shimmer steps a frame every 2 ticks, the bead every 4, at tick " + i);
		}
		m.tick(0.5F, false);
		require(m.shimmerFrame() == 0, "a rise still going sweeps again");
		m.tick(0.5F, false);
		require(!m.rising() && m.beadFrame() < 0 && m.shimmerFrame() == 0, "a stop takes the bead away, the sweep goes on");
		for (int i = 1; i < BarMotion.SHIMMER_CYCLE; i++) {
			m.tick(0.5F, false);
		}
		require(m.shimmerFrame() < 0, "and ends with its sweep");
		m.tick(0.5F, true);
		require(m.rising() && m.shimmerFrame() == 0, "Hamon breath held shows as regenerating");
		BarMotion full = new BarMotion();
		for (int i = 0; i <= 70; i++) {
			full.tick(1, false);
		}
		require(full.stillTicks() == 70 && full.beadFrame() < 0, "a full bar counts its still ticks and has no bead");
		full.reset();
		require(full.stillTicks() == 0 && full.ghost() < 0, "a reset forgets");
		require(BarMotion.alertStep(0.1F) == 0 && BarMotion.alertStep(0.2F) == 0 && BarMotion.alertStep(0.3F) == 0.5F
				&& BarMotion.alertStep(0.55F) == 0.5F && BarMotion.alertStep(0.7F) == 1, "the alert pulse has three steps");
		require(BarMotion.sheenFrame(0) == 0 && BarMotion.sheenFrame(5) == 1 && BarMotion.sheenFrame(19) == 3
				&& BarMotion.sheenFrame(20) == 0, "the sheen steps every 5 ticks through 4 frames");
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
		require(StandTogglesHud.fittedX(CoreHudLayout.RIGHT_COLUMN_X, 480) == CoreHudLayout.RIGHT_COLUMN_X
						&& StandTogglesHud.fittedX(CoreHudLayout.RIGHT_COLUMN_X, 355) == CoreHudLayout.RIGHT_COLUMN_X,
				"with room the row stays in the right column");
		require(StandTogglesHud.fittedX(CoreHudLayout.RIGHT_COLUMN_X, 320) + StandTogglesHud.rowWidth(0) == 320
						&& StandTogglesHud.fittedX(CoreHudLayout.RIGHT_COLUMN_X, 341) + StandTogglesHud.rowWidth(0) == 341,
				"at 320 (1280x1024) or 341 (1024x768) wide every toggle still shows: the row ends at the screen's edge");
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
				"the number holds 3 s after the bar fills, then steps out in three");
		require(BarReadout.alpha(BarReadout.Visibility.ALWAYS, true, 500) == 255
				&& BarReadout.alpha(BarReadout.Visibility.OFF, false, 0) == 0, "always and off");
		require(BarReadout.tone(true, true, 0, true, true, true) == BarReadout.Tone.INFINITE
				&& BarReadout.tone(false, true, 5, true, false, false) == BarReadout.Tone.LOCKED
				&& BarReadout.tone(false, false, 0, true, false, false) == BarReadout.Tone.EMPTY
				&& BarReadout.tone(false, false, 30, true, false, true) == BarReadout.Tone.LOW
				&& BarReadout.tone(false, false, 80, false, true, false) == BarReadout.Tone.LOW
				&& BarReadout.tone(false, false, 80, false, false, true) == BarReadout.Tone.REGEN
				&& BarReadout.tone(false, false, 80, false, false, false) == BarReadout.Tone.NORMAL,
				"the number's state: resolve, locked, empty, low or draining, rising, normal");
		require(BarReadout.valueColor(BarReadout.Tone.REGEN, BarReadout.REGEN_STAMINA) == 0x8FF596
				&& BarReadout.valueColor(BarReadout.Tone.NORMAL, 0) == 0xE8ECF0
				&& BarReadout.denominatorColor(BarReadout.Tone.NORMAL) == 0x8E96A4
				&& BarReadout.valueColor(BarReadout.Tone.INFINITE, 0) == 0xDFC068,
				"two tones: a soft off-white value, the muted max; resolve's INF in sunk gold");
		require(BarReadout.ROW == 0 && CoreHudLayout.staminaReadout(CoreHudLayout.BAR_X, CoreHudLayout.STAMINA_Y, 10).y()
						== CoreHudLayout.STAMINA_Y + BarReadout.ROW, "the number stands level with the 8 px bar's top");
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
		for (String name : new String[] {"bar_horizontal_hamon.png", "bar_horizontal_locked.png", "bar_horizontal_states.png",
				"bar_socket.png"}) {
			require(!Files.exists(Path.of(System.getProperty("user.dir")).resolve(CLASSIC + name)),
					"the R775 " + name + " sits beside the classic textures, not among them");
		}
		String steel = compact(source("client/ui/hud_power/SteelBars.java"));
		require(steel.contains("JojoMod.resLoc(\"textures/hud/v1/bars/\"+name)") && !steel.contains("textures/hud/bars/"),
				"the R775 bars draw only their own textures");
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
		String soul = compact(source("subsystems/soul/client/ControllerSoul.java"));
		require(soul.contains("privatestaticfinalintSOUL_BAR_WIDTH=" + SHORT + ";")
						&& soul.contains("intxPos=guiGraphics.guiWidth()/2-SOUL_BAR_WIDTH/2;"),
				"the soul bar is " + SHORT + " wide, centred over the hotbar");
	}

	/**
	 * The housing's blit stays the first one in _renderHorizontalBar (the Ultimate Lifeform's BarsBorderTintMixin
	 * redirects it) and the R775 bars draw their housing through it; ROTP's one-tint bars keep their tint.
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
		for (String styled : new String[] {"publicstaticvoidrenderStyled(", "publicstaticvoidrenderStyledMini("}) {
			int at = steel.indexOf(styled);
			require(at >= 0 && steel.indexOf("Bars._renderHorizontalBar(", at) >= 0
							&& steel.indexOf("Bars._renderHorizontalBar(", at) < steel.indexOf("BlitFloat.blit(", at),
					styled + " draws its housing through _renderHorizontalBar first");
		}
		require(SteelBars.iconTint(0.5F, false) == 0xFFFFFFFF && SteelBars.iconTint(0, false) == SteelBars.EMPTY_ICON_TINT
				&& SteelBars.iconTint(1, true) == SteelBars.LOCKED_ICON_TINT, "an icon dims over an empty bar and goes slate when locked");
	}

	/** Every bar draws in the look chosen: the R775 bar in its socket, or ROTP's bar with its icon over the left end. */
	private static void verifyBothLooksDrawn() {
		String hud = compact(source("client/ui/hud_power/PowerHud.java"));
		require(count(hud, "SteelBars.renderStyled(") == 10 && count(hud, "SteelBars.renderSocket(") == 10,
				"the stamina bar and the four energy bars are styled, each icon in its socket, drawn and in the preview");
		require(count(hud, "if(UiLook.classic()){") >= 10, "and each of them, drawn and in the preview, has its classic look");
		require(hud.contains("BarReadout.render(") && hud.contains("BarReadout.alpha(BarReadout.visibility(),"),
				"the stamina bar has its number, shown as the player chose");
		require(hud.contains("privatestaticbooleanhasNumber(){return!UiLook.classic()&&BarReadout.visibility()!=BarReadout.Visibility.OFF;}"),
				"the classic look has no number: its column starts 10 px after the bar, so no room is kept for one");
		require(body(hud, "publicHudBoxoccupiedBox(){HudBoxbar=CoreHudLayout.barWithIcon(getX(),getY(),UiLook.classic(),CoreHudLayout.INK_STAMINA);")
						.contains("returnhasNumber()?bar.union(numberBox(false)):bar;"),
				"the stamina bar's box has its number: a bar moved to the screen's right edge keeps the number on the screen");
		require(hud.contains(".compact(frame->isElementShown(staminaMiniBar)&&!isElementShown(staminaBar)?null:staminaBar.compactBox())")
						&& hud.contains("returnhasNumber()?CoreHudLayout.barWithIcon(getX(),getY()).union(numberBox(true)):null;")
						&& hud.contains("returnnumberBox(HudLayout.compacted(CoreHudLayout.STAMINA));")
						&& count(hud, "HudBoxnumber=drawnNumberBox();BarReadout.render(guiGraphics,Minecraft.getInstance().font,number.x(),"
								+ "number.y()+BarReadout.ROW,") == 2,
				"the number is drawn, live and in the preview, where the layout keeps its room: beside the bar or under it");
		String steelStamina = body(hud, "publicvoidrenderElement(GuiGraphicsguiGraphics,DeltaTrackerdeltaTracker){if(UiLook.classic()){renderClassic(guiGraphics,deltaTracker);");
		require(!steelStamina.contains("?0.5f:1") && steelStamina.contains("look.resolve(hud.sheenFrame());"),
				"in the R775 look resolve mode turns the stamina bar gold instead of dimming it");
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
					&& hud.contains("renderClassicBar(guiGraphics,x,y,0.6F," + power + ".COLOR,ICON);"),
					"the classic " + power + " bar is ROTP's, in the power's colour, drawn and in the preview");
		}
		require(hud.contains("Bars.renderHorizontalBar(guiGraphics.pose(),x,y,ratio,Bars.BAR_HORIZONTAL_FILL,color,1.0F);icon.render(guiGraphics.pose(),x-12,y-6,BlitFloat.NO_TINT);"),
				"a classic bar is ROTP's one-tint bar with the icon at (bar x - 12, y - 6)");
		require(hud.contains("booleanlocked=hud.isPlayerOutOfBreath();") && hud.contains("locked?SteelBars.Crossbar.RED:")
						&& hud.contains("booleanlocked=pillarman.isStoneFormEnabled();") && hud.contains("locked?SteelBars.Crossbar.STEEL:"),
				"out of breath locks the Hamon bar under a red cross, Stone Form the Pillar Man's under a steel slash");
		require(hud.contains(".mark(BarLook.Mark.VAMPIRE_PIN).jewel(vampirism.isHighOnBlood(player))"),
				"the vampire's pin and jewel light up high on blood");
		require(hud.contains(".reserve(stabilityRatio)"), "Hamon's breath stability is the reserve over its energy");
		require(hud.contains("voidprepareMainPass(){applyLook(UiLook.current());") && hud.contains("booleanclassic=look==UiLook.CLASSIC;")
						&& hud.contains("CoreHudLayout.energyY(classic)") && hud.contains("CoreHudLayout.rightColumnX(classic)")
						&& hud.contains("HudBoxtoggles=CoreHudLayout.standToggles(1,classic);") && hud.contains("CoreHudLayout.skillBarY(classic)")
						&& hud.contains("intbarWidth=CoreHudLayout.barLength(classic)+8;")
						&& hud.contains("intbarHeight=classic?Bars.HORIZONTAL_WIDTH:SteelBars.WIDTH;"),
				"each frame the bars, the column right of them and the skill bar go to the chosen look's places");
		require(hud.contains("if(placedLook==UiLook.CLASSIC){placeClassicRows();}")
						&& hud.contains("intenergyY=CoreHudLayout.classicEnergyY(gate(staminaBar)||gate(staminaMiniBar));")
						&& hud.contains("intskillBarBottom=gate(controls)?controls.occupiedBox().bottom():-1;HudBoxtoggles=CoreHudLayout.classicStandToggles(1,skillBarBottom);"),
				"in the classic look the energy bar takes the stamina bar's row unless that shows, the toggles go under the skill bar");
		require(count(hud, "CoreHudLayout.barWithIcon(getX(),getY(),UiLook.classic(),CoreHudLayout.INK_") == 5,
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
	 * A page that shows a power's bar (Hamon's introduction, the vampire's stats) shows the HUD's own: antique bronze with
	 * the icon in its socket, or the official port's bar at its old place in the classic look. Nothing else draws the
	 * official bars.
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
		require(intro.contains("SteelBars.renderStyled(gui.pose(),barX,barY,newBarLook(SteelBars.HAMON,barFill).reserve(translucentFill));"
						+ "SteelBars.renderSocket(gui.pose(),barX,barY,SteelBars.Socket.NORMAL,0,PowerHud.HamonEnergy.ICON,"
						+ "SteelBars.iconTint(barFill,false),SteelBars.Crossbar.NONE);"),
				"Hamon's introduction does not show the bar the new HUD has: bronze, its reserve, its icon in the socket");
		require(intro.contains("intsocketRoom=UiLook.classic()?0:SOCKET_ROOM;") && count(intro, "y+=14+socketRoom;") == 2
						&& count(intro, "y+=16+socketRoom;") == 1,
				"the introduction's text keeps the official places in the classic look and clears the socket in the new one");
		String stats = compact(source("impl/powers/vampirism/client/VampirismStatsScreen.java"));
		require(stats.contains("PaperKit.text(gui,font,bloodText,windowX+(classic?BAR_X:STEEL_LABEL_X),barY-11,PaperKit.INK);"
						+ "RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();if(classic){"
						+ "Bars.renderHorizontalBar(gui.pose(),windowX+BAR_X,barY,bloodRatio,Bars.BAR_HORIZONTAL_FILL,"
						+ "VampirismPowerType.COLOR,1.0F);}else{"),
				"the vampire's stats draw the official bar in both looks, or no longer in the classic one");
		require(stats.contains("SteelBars.renderStyled(gui.pose(),barX,barY,newBarLook(SteelBars.VAMPIRE,bloodRatio)"
						+ ".mark(BarLook.Mark.VAMPIRE_PIN).jewel(data.isHighOnBlood(localPlayer)));"
						+ "SteelBars.renderSocket(gui.pose(),barX,barY,SteelBars.Socket.NORMAL,0,PowerHud.VampireEnergy.ICON,"
						+ "SteelBars.iconTint(bloodRatio,false),SteelBars.Crossbar.NONE);"),
				"the vampire's stats do not show the bar the new HUD has: bronze, the 80 % pin, its icon in the socket");
	}

	/** The layout's model of the bars (CoreHudLayout) is the R775 bars as drawn. */
	private static void verifyLayout() {
		require(CoreHudLayout.BAR_HEIGHT == SteelBars.WIDTH && CoreHudLayout.BAR_LENGTH == SteelBars.LENGTH
				&& CoreHudLayout.SOCKET_INSET == SteelBars.SOCKET_INSET && CoreHudLayout.SOCKET_RISE == SteelBars.SOCKET_RISE
				&& CoreHudLayout.SOCKET_SIZE == SteelBars.SOCKET_SIZE && CoreHudLayout.READOUT_GAP == BarReadout.GAP,
				"the layout's bar, socket and number sizes are the drawn ones");
		HudBox stamina = CoreHudLayout.stamina(false);
		HudBox energy = CoreHudLayout.energy(CoreHudLayout.Energy.HAMON);
		int barX = CoreHudLayout.BAR_X + 8;
		require(stamina.equals(HudBox.ofEdges(barX - 17, CoreHudLayout.STAMINA_Y - 4, barX + 152, CoreHudLayout.STAMINA_Y + 12)),
				"the stamina box is the bar and its socket but for the socket's outer ink rows: " + stamina);
		require(energy.y() == stamina.bottom() + 1 && CoreHudLayout.ENERGY_Y - CoreHudLayout.STAMINA_Y == SteelBars.SOCKET_SIZE - 3,
				"the two sockets share one ink row, which the packer's gap keeps: " + energy);
		require(CoreHudLayout.SKILL_BAR_Y > energy.bottom() + 1, "the skill bar starts under the energy socket");
		HudBox reserved = CoreHudLayout.staminaReserved(CoreHudLayout.READOUT_ROOM);
		require(reserved.right() == barX + 152 + BarReadout.GAP + CoreHudLayout.READOUT_ROOM
						&& CoreHudLayout.RIGHT_COLUMN_X > reserved.right() && CoreHudLayout.staminaReserved(0).equals(stamina),
				"the stamina number's room keeps the right column clear: " + reserved);
		HudBox compact = CoreHudLayout.staminaCompact(CoreHudLayout.READOUT_ROOM);
		HudBox under = CoreHudLayout.staminaReadoutUnder(CoreHudLayout.BAR_X, CoreHudLayout.STAMINA_Y, CoreHudLayout.READOUT_ROOM);
		require(compact.equals(HudBox.ofEdges(stamina.x(), stamina.y(), stamina.right(), under.bottom()))
						&& under.y() == CoreHudLayout.STAMINA_Y + SteelBars.WIDTH && under.right() == barX + 152 && under.bottom() == CoreHudLayout.ENERGY_Y,
				"under the bar the number fills the rows between it and the energy bar, at its right end: " + under);
		require(CoreHudLayout.stamina(false, false).equals(stamina) && CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, false).equals(energy)
						&& CoreHudLayout.standToggles(2, false).equals(CoreHudLayout.standToggles(2))
						&& CoreHudLayout.skillBarReserved(22, false).equals(CoreHudLayout.skillBarReserved(22)),
				"the boxes without a look are the R775 look's");
	}

	/**
	 * The classic look's places are the official port's (PowerHud.AbilityHud, HamonEnergyBar, StandToggles at 47ca1ce1):
	 * the bars at (81, 16) 202 long, the range at 81 + 210 + 10, the skill bar at (4, 44), the toggles under it.
	 */
	private static void verifyClassicLayout() {
		require(CoreHudLayout.CLASSIC_BAR_HEIGHT == Bars.HORIZONTAL_WIDTH && CoreHudLayout.barHeight(true) == 8
				&& CoreHudLayout.barHeight(false) == SteelBars.WIDTH, "the classic bars are the official 8 px");
		require(CoreHudLayout.CLASSIC_BAR_LENGTH == Bars.HORIZONTAL_LENGTH && CoreHudLayout.barLength(true) == 202
				&& CoreHudLayout.barLength(false) == SteelBars.LENGTH, "the classic bars are the official 202 px");
		require(CoreHudLayout.energyY(true) == CoreHudLayout.STAMINA_Y && CoreHudLayout.energyY(false) == CoreHudLayout.ENERGY_Y
						&& CoreHudLayout.classicEnergyY(false) == 16 && CoreHudLayout.classicEnergyY(true) == 28,
				"the classic energy bar on the stamina bar's row (the official HamonEnergyBar's 81, 16), the row under it while both show");
		require(CoreHudLayout.rightColumnX(true) == 301 && CoreHudLayout.rightColumnX(true) == CoreHudLayout.BAR_X + Bars.HORIZONTAL_LENGTH + 8 + 10,
				"the classic range 10 px right of the stamina element, at 301");
		require(CoreHudLayout.skillBarY(true) == 44 && CoreHudLayout.skillBar(101, 22, true).equals(new HudBox(4, 44, 101, 22))
						&& CoreHudLayout.skillBarReserved(22, true).equals(new HudBox(4, 44, 237, 22)),
				"the classic skill bar at (4, 44), packing in the R775 band: the 202 px one reaches the crosshair at 480 px");
		require(CoreHudLayout.stamina(false, true).equals(HudBox.ofEdges(82, 13, 291, 27))
						&& CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, true).equals(HudBox.ofEdges(82, 15, 291, 25))
						&& CoreHudLayout.energy(CoreHudLayout.Energy.VAMPIRE, true).equals(HudBox.ofEdges(82, 13, 291, 27))
						&& CoreHudLayout.energy(CoreHudLayout.Energy.PILLAR_MAN, true).equals(HudBox.ofEdges(81, 11, 291, 28)),
				"the classic bars pack by their icons' ink");
		require(CoreHudLayout.classicEnergy(CoreHudLayout.Energy.HAMON, false).equals(CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, true))
						&& CoreHudLayout.classicEnergy(CoreHudLayout.Energy.PILLAR_MAN, true).equals(HudBox.ofEdges(81, 23, 291, 40)),
				"under the stamina bar, the classic energy bar's box starts 12 lower");
		require(CoreHudLayout.stamina(true, true).equals(HudBox.ofEdges(85, 14, 241, 22))
						&& CoreHudLayout.stamina(true, false).equals(new HudBox(89, 16, 152, 5)),
				"the classic mini bar with its half-size icon's ink at (83, 13); the R775 one alone");
		require(CoreHudLayout.standToggles(3, true).equals(new HudBox(4, 4, 52, 16))
						&& CoreHudLayout.classicStandToggles(3, 70).equals(new HudBox(4, 70, 52, 16))
						&& CoreHudLayout.standRange(100, true, true).equals(new HudBox(301, 16, 100, 21)),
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

	/** The R775 look's gauges (12-20): the Stand exp and soul bars, the remote Stand's speed bar, the Hamon exercise bar. */
	private static void verifyGauges() throws IOException {
		String gauges = ASSETS + "v1/gauges/";
		require(LongGauge.WIDTH == SHORT && StandExpBar.WIDTH == SHORT && LongGauge.HEIGHT == 5 && LongGauge.V_FILL == 5
				&& LongGauge.TEXTURE_HEIGHT == 10, "the long gauges are 152 x 5, the fill under the empty gauge");
		require(LongGauge.STAND_EXP.getPath().equals("textures/hud/v1/gauges/stand_exp.png")
				&& LongGauge.SOUL.getPath().equals("textures/hud/v1/gauges/soul.png"), "the long gauges draw their own files");
		BufferedImage housing = image(V1 + "bar_horizontal_mini_empty.png");
		for (String name : new String[] {"stand_exp", "soul"}) {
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
		require(soulBar.contains("LongGauge.render(guiGraphics,Minecraft.getInstance(),LongGauge.SOUL,xPos,yPos,fill,BlitFloat.NO_TINT);")
						&& !soulBar.contains("blit("), "both looks draw the R775 soul gauge (there is no official one)");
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
				"the exercise bar fills the 88 x 3 inside its frame");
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
