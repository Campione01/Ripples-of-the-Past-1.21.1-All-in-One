package rotp.core.client.ui.hud_power;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

import javax.imageio.ImageIO;

import rotp.core.client.ui.UiLook;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.HudBarNumbers;
import rotp.core.config.client.UiStyle;

/**
 * The HUD bars in their two looks (owner 12-15). The R775 look, the default (SteelBars, textures/hud/v1/bars): the even-rim
 * cold steel style, an ink outline, steel rails and end caps the same on every side (no light top-left, dark
 * bottom-right), a dark trench and bed, fills in four stepped tones, each power in its own colours, icons kept as 1.16
 * drew them in a symmetric socket, with the motion and the number beside the bar. The classic look (Bars,
 * textures/hud/bars): ROTP's bars, textures and places as they were before R775. Checks the textures, that every bar
 * draws in both looks, and that every housing still goes through the blit add-ons hook.
 */
public final class HudBarsSmokeTest {
	private static final String ASSETS = "src/main/resources/assets/jojo_ripples/textures/hud/";
	private static final String V1 = ASSETS + "v1/bars/";
	private static final String CLASSIC = ASSETS + "bars/";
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
	/** The R775 bar's ten cells of 14 around the 50 % clasp at 75..76. */
	private static final int[] TICKS = {15, 30, 45, 60, 91, 106, 121, 136};
	private static final int[] MINI_NOTCHES = {15, 30, 45, 60, 75, 76, 91, 106, 121, 136};
	private static final String[] POWERS = {"stamina", "hamon", "vampire", "pillarman", "zombie"};

	/** ROTP's bars as R773 left them (core 9bce928d's marks and hues): the classic look's, and the vertical bars'. */
	private static final Shape[] CLASSIC_SHAPES = {
		new Shape("bar_horizontal", SHORT, 8, false, MINI_MARKS, MINI_HUES),
		new Shape("bar_horizontal_mini", SHORT, 5, false, MINI_MARKS, MINI_HUES),
		new Shape("bar_vertical", SHORT_VERTICAL, 8, true, VERTICAL_MARKS, VERTICAL_HUES),
		new Shape("bar_vertical_mini", SHORT_VERTICAL, 5, true, VERTICAL_MARKS, VERTICAL_HUES),
	};

	/** The classic textures R775 had redrawn in place, as they were before it (core b97f8320): the classic look draws them. */
	private static final String[][] CLASSIC_SHA256 = {
		{"bar_horizontal_empty.png", "0847b21afd1f320edc9ac8e8a3302301b85c864e11e7f43a24a35c08e4088fb4"},
		{"bar_horizontal_fill.png", "07711059cf475fa3778e1b2bf7f756dfe852c213abe8bc72f1eed258e633b1f9"},
		{"bar_horizontal_scale.png", "7e3a1f875af4aa38b4afdd9011898f7aa1a046cbed4a35035fd7428ae5de4338"},
		{"bar_horizontal_stamina.png", "cf05ca1c0d9ba1d8e4d0fd102c2119943aff3fb278e35b72b04a058c31f4ee09"},
		{"bar_horizontal_mini_empty.png", "4d7cd109e99b968b787b68b481f33615bdaa82e233acb64fd18c4f347e5f557a"},
		{"bar_horizontal_mini_fill.png", "0f835d23487507eb3470d94df6ac9f474be91e205a87c90c18e8892a5ab17dcb"},
		{"bar_horizontal_mini_scale.png", "c15d2bbb3e535723c1c5689a7f35452ff09294a9da4b2208a56c1e175f85ab12"},
		{"bar_horizontal_mini_stamina.png", "8622c97626cbd9050d5cbe24c2a70eb4d774c730b92e9a541959675c5da249f9"},
	};

	private HudBarsSmokeTest() {}

	public static void main(String[] args) throws IOException {
		verifyLooks();
		verifyHousing();
		verifyFills();
		verifyStates();
		verifySockets();
		verifyMini();
		verifyFillGeometry();
		verifyMotion();
		verifyReadout();
		verifyClassicTextures();
		for (Shape shape : CLASSIC_SHAPES) {
			verifyShape(shape);
		}
		verifyExpBar();
		verifySoulBar();
		verifyLengths();
		verifyHooksAndTints();
		verifyBothLooksDrawn();
		verifyLayout();
		verifyClassicLayout();
		verifyResolveStrip();
		System.out.println("HUD bars smoke test passed (" + checks + " checks)");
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
			require(im.getWidth() == 152 && im.getHeight() == 10, name + " is 152 x 10");
			require(alpha(im, 0, 0) == 0 && alpha(im, 151, 0) == 0 && alpha(im, 0, 9) == 0 && alpha(im, 151, 9) == 0
					&& alpha(im, 1, 0) == 255 && alpha(im, 0, 1) == 255, name + ": corners cut by one pixel, edges square");
			for (int x = 0; x < 152; x++) {
				for (int y = 0; y < 10; y++) {
					boolean frame = y <= 2 || y >= 7 || x <= 1 || x >= 150;
					if (frame) {
						require(im.getRGB(x, y) == im.getRGB(151 - x, y) && im.getRGB(x, y) == im.getRGB(x, 9 - y),
								name + ": the frame is the same on every side (no light top-left, dark bottom-right) at "
										+ x + "," + y);
					}
					else {
						require(light(im.getRGB(x, y)) < 70, name + ": a dark bed at " + x + "," + y);
					}
				}
			}
			for (int x = 1; x <= 150; x++) {
				require(light(im.getRGB(x, 0)) < 20, name + ": ink outside at " + x);
			}
			for (int x = 2; x < 150; x++) {
				require(light(im.getRGB(x, 2)) < light(im.getRGB(x, 1)), name + ": a dark trench inside the rail at " + x);
			}
		}
		BufferedImage empty = image(V1 + "bar_horizontal_empty.png");
		for (int x = 2; x < 150; x++) {
			require(empty.getRGB(x, 4) == empty.getRGB(151 - x, 4), "the bed is symmetric at " + x);
		}
		for (int tick : TICKS) {
			require(light(empty.getRGB(tick, 1)) < light(empty.getRGB(tick + 2, 1))
							&& light(empty.getRGB(tick, 4)) < light(empty.getRGB(tick + 2, 4)),
					"the rails and the bed have a notch at the cell edge " + tick);
		}
		require(empty.getRGB(75, 1) == empty.getRGB(2, 1) && light(empty.getRGB(75, 1)) > light(empty.getRGB(70, 1)),
				"the rails' 50 % pins match the corner pins");
		BufferedImage locked = image(V1 + "bar_horizontal_locked.png");
		require(saturation(locked.getRGB(40, 1)) < saturation(empty.getRGB(40, 1))
						&& light(locked.getRGB(40, 1)) < light(empty.getRGB(40, 1)) && locked.getRGB(40, 4) != locked.getRGB(42, 4),
				"the locked housing is duller iron with a hatched bed");
	}

	private static void verifyFills() throws IOException {
		int[] mains = {0xE02B2B, 0xFFE033, 0xDC1C2D, 0xF5A61D, 0x9BC217};
		for (int p = 0; p < POWERS.length; p++) {
			String name = "bar_horizontal_" + POWERS[p] + ".png";
			BufferedImage atlas = image(V1 + name);
			require(atlas.getWidth() == 152 && atlas.getHeight() == SteelBars.ATLAS_HEIGHT, name + " is 152 x 15");
			require((atlas.getRGB(10, 1) & 0xFFFFFF) == mains[p], name + ": its main tone at the start");
			for (int x = 0; x < 152; x++) {
				boolean inside = x >= SteelBars.FILL_START && x < SteelBars.FILL_LIMIT;
				require((alpha(atlas, x, 0) == 255) == (inside || x == SteelBars.JEWEL_X), name + ": the fill spans 2..149, the jewel 150");
				if (inside && x > SteelBars.FILL_START && !tick(x) && !dither(x)) {
					require(light(atlas.getRGB(x, 0)) > light(atlas.getRGB(x, 1)) && light(atlas.getRGB(x, 1)) > light(atlas.getRGB(x, 2))
									&& light(atlas.getRGB(x, 2)) > light(atlas.getRGB(x, 3)),
							name + ": four stepped tones from light to deep at " + x);
				}
				boolean edge = inside && x < SteelBars.FILL_LIMIT - 1 && !tick(x);
				require((alpha(atlas, x, SteelBars.ATLAS_EDGE_V) == 255) == edge
								&& (!edge || (atlas.getRGB(x, SteelBars.ATLAS_EDGE_V) & 0xFFFFFF) == 0xFFFFFF),
						name + ": a white-topped leading edge wherever the fill can end, none on a notch, at " + x);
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
			require((atlas.getRGB(SteelBars.JEWEL_X, 1) & 0xFFFFFF) == 0xFFFFFF && (atlas.getRGB(SteelBars.JEWEL_X, 2) & 0xFFFFFF) == 0xFFFFFF,
					name + ": the full bar's jewel shines white");
		}
		BufferedImage stamina = image(V1 + "bar_horizontal_stamina.png");
		int[] columns = {10, 45, 68, 90, 130};
		float last = -1;
		for (int x : columns) {
			float hue = hue(stamina.getRGB(x, 1));
			require(hue > last, "the stamina fill turns from red to green along the bar: " + hue + " at " + x);
			last = hue;
		}
		require(hue(stamina.getRGB(77, 1)) - hue(stamina.getRGB(74, 1)) > 30, "a hard step at the 50 % clasp");
		BufferedImage vampire = image(V1 + "bar_horizontal_vampire.png");
		require((vampire.getRGB(125, 1) & 0xFFFFFF) == 0xF52740 && (vampire.getRGB(118, 1) & 0xFFFFFF) == 0xDC1C2D,
				"the vampire's blood glows brighter from 80 %");
	}

	private static void verifyStates() throws IOException {
		BufferedImage states = image(V1 + "bar_horizontal_states.png");
		require(states.getWidth() == 152 && states.getHeight() == SteelBars.STATES_HEIGHT, "the states are 152 x 45");
		for (int v : new int[] {SteelBars.STATES_ALERT_V, SteelBars.STATES_RESOLVE_V}) {
			for (int x = 0; x < 152; x++) {
				for (int y = 0; y < 10; y++) {
					boolean metal = (y == 1 || y == 8) && x >= 1 && x <= 150 || (y == 2 || y == 7) && x >= 2 && x <= 149
							|| (x == 1 || x == 150) && y >= 2 && y <= 7;
					require((alpha(states, x, v + y) == 255) == metal,
							"the alert and gold rims recolour the rails, end caps and trench only, at " + x + "," + y);
					if (metal) {
						require(states.getRGB(x, v + y) == states.getRGB(151 - x, v + y) && states.getRGB(x, v + y) == states.getRGB(x, v + 9 - y),
								"the state rims are the same on every side at " + x + "," + y);
					}
				}
			}
		}
		int alert = states.getRGB(40, SteelBars.STATES_ALERT_V + 1);
		int gold = states.getRGB(40, SteelBars.STATES_RESOLVE_V + 1);
		require(hue(alert) < 10 || hue(alert) > 340, "the alert rim is crimson");
		require(hue(gold) > 35 && hue(gold) < 55, "the resolve rim is gold");
		for (int frame = 0; frame < BarMotion.SHEEN_FRAMES; frame++) {
			int lit = 0;
			for (int x = 0; x < 152; x++) {
				if (alpha(states, x, SteelBars.STATES_SHEEN_V + frame) > 0) {
					lit++;
					require(!tick(x) && x >= SteelBars.FILL_START && x < SteelBars.FILL_LIMIT, "the sheen stays in the cells");
				}
			}
			require(lit == 30, "each sheen frame lights three columns in each of the ten cells, frame " + frame + ": " + lit);
		}
		require(alpha(states, 20, SteelBars.STATES_GHOST_V) == 255
						&& states.getRGB(20, SteelBars.STATES_GHOST_V) != states.getRGB(21, SteelBars.STATES_GHOST_V),
				"the drain ghost is a checkerboard");
		require(light(states.getRGB(20, SteelBars.STATES_RESERVE_V)) > light(states.getRGB(20, SteelBars.STATES_RESERVE_V + 2)),
				"Hamon's reserve has a lit top rail over its hatch");
		int v = SteelBars.STATES_SPRITES_V;
		require(alpha(states, SteelBars.SPRITE_CLASP_U, v) == 0 && alpha(states, SteelBars.SPRITE_CLASP_U, v + 1) == 255
				&& alpha(states, SteelBars.SPRITE_CLASP_U, v + 4) == 0, "the clasp recolours rails and trench only");
		int low = states.getRGB(SteelBars.SPRITE_CLASP_LOW_U, v + 1);
		require(hue(low) < 15 || hue(low) > 340, "below half the clasp turns red");
		require(light(states.getRGB(SteelBars.SPRITE_PIN_LIT_U, v + 1)) > light(states.getRGB(SteelBars.SPRITE_PIN_DIM_U, v + 1)),
				"the vampire's pin lights up");
	}

	private static void verifySockets() throws IOException {
		BufferedImage sockets = image(V1 + "bar_socket.png");
		require(sockets.getWidth() == 80 && sockets.getHeight() == 40, "the sockets are 80 x 40");
		for (int s = 0; s < 4; s++) {
			int u = s * SteelBars.SOCKET_SIZE;
			require(alpha(sockets, u, 0) == 0 && alpha(sockets, u + 1, 1) == 0 && alpha(sockets, u + 2, 1) == 0
					&& alpha(sockets, u + 2, 2) == 255 && alpha(sockets, u + 10, 1) == 255 && alpha(sockets, u + 10, 0) == 0,
					"socket " + s + ": an octagon with cut corners inside its 20 px");
			for (int x = 0; x < 20; x++) {
				for (int y = 0; y < 20; y++) {
					int here = sockets.getRGB(u + x, y);
					require(here == sockets.getRGB(u + 19 - x, y) && here == sockets.getRGB(u + x, 19 - y),
							"socket " + s + " is even on all four sides at " + x + "," + y);
				}
			}
		}
		int steelDiagonal = 0;
		int redDiagonals = 0;
		for (int i = 5; i <= 14; i++) {
			steelDiagonal += alpha(sockets, i, 20 + i) == 255 && light(sockets.getRGB(i, 20 + i)) > 150 ? 1 : 0;
			redDiagonals += alpha(sockets, 20 + i, 20 + 19 - i) == 255 && hue(sockets.getRGB(20 + i, 20 + 19 - i)) > 340 ? 1 : 0;
		}
		require(steelDiagonal == 10 && alpha(sockets, 14, 20 + 5) == 0, "the steel lock is one slash");
		require(redDiagonals == 10, "the out-of-breath lock is a red cross");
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
			require(empty.getRGB(x, 0) == empty.getRGB(x, 4), "the mini frame is the same above and below at " + x);
			require(empty.getRGB(x, 2) == empty.getRGB(75, 2), "no divider baked into the mini bed at " + x);
		}
		require(empty.getRGB(1, 0) == empty.getRGB(150, 0) && light(empty.getRGB(1, 0)) > light(empty.getRGB(40, 0)),
				"the mini frame's ends are lit alike");
		require(hue(stamina.getRGB(10, 2)) < hue(stamina.getRGB(130, 2)), "the mini stamina fill runs red to green");
		int[] marked = new int[152];
		int n = 0;
		for (int x = 0; x < 152; x++) {
			if (alpha(scale, x, 1) > 0) {
				marked[n++] = x;
				require(alpha(scale, x, 3) > 0 && alpha(scale, x, 7) > 0 && alpha(scale, x, 2) == 0,
						"a notch over the fill marks above and below it, over the bed its middle, at " + x);
			}
		}
		require(Arrays.equals(Arrays.copyOf(marked, n), MINI_NOTCHES), "the mini notches: " + Arrays.toString(Arrays.copyOf(marked, n)));
	}

	private static void verifyFillGeometry() {
		require(SteelBars.fillEnd(0) == 2 && SteelBars.fillEnd(1) == 150 && SteelBars.fillEnd(0.5F) == 76 && SteelBars.fillEnd(-1) == 2
				&& SteelBars.fillEnd(3) == 150, "the fill ends between columns 2 and 150");
		require(SteelBars.fillEnd(SteelBars.LENGTH_MINI, 1, 0.5F) == 76 && SteelBars.fillEnd(SteelBars.LENGTH_MINI, 1, 1) == 151,
				"the mini bar's fill ends between columns 1 and 151");
		require(SteelBars.LENGTH == 152 && SteelBars.WIDTH == 10 && SteelBars.LENGTH_MINI == 152 && SteelBars.WIDTH_MINI == 5,
				"the R775 bar is 152 x 10, its mini bar 152 x 5");
		require(Bars.HORIZONTAL_LENGTH == 152 && Bars.HORIZONTAL_WIDTH == 8 && Bars.HORIZONTAL_WIDTH_MINI == 5
				&& Bars.HORIZONTAL_MINI_END == 6, "the classic bar keeps ROTP's 152 x 8, its mini bar 152 x 5 with six fixed end columns");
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
				&& BarReadout.valueColor(BarReadout.Tone.NORMAL, 0) == 0xFFFFFF
				&& BarReadout.denominatorColor(BarReadout.Tone.NORMAL) == 0xA6B4C8, "two tones: the value, the muted max");
		require(BarReadout.value(999.7F).equals("999") && BarReadout.denominator(1000).equals("/1000"), "whole units");
	}

	/** The classic look draws ROTP's textures, which R775 leaves byte for byte as they were; its own sit in v1/bars. */
	private static void verifyClassicTextures() throws IOException {
		for (String[] pinned : CLASSIC_SHA256) {
			require(sha256(CLASSIC + pinned[0]).equals(pinned[1]), "the classic " + pinned[0] + " is ROTP's own, unchanged");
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

	private static void verifyShape(Shape s) throws IOException {
		BufferedImage empty = image(CLASSIC + s.prefix + "_empty.png");
		BufferedImage fill = image(CLASSIC + s.prefix + "_fill.png");
		BufferedImage stamina = image(CLASSIC + s.prefix + "_stamina.png");
		BufferedImage scale = image(CLASSIC + s.prefix + "_scale.png");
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
		BufferedImage background = image(CLASSIC + "stand_exp_bar_background.png");
		BufferedImage progress = image(CLASSIC + "stand_exp_bar_progress.png");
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
		BufferedImage background = image(ASSETS + "soul_bar_background.png");
		BufferedImage progress = image(ASSETS + "soul_bar_progress.png");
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
		require(hud.contains("if(UiLook.classic()||BarReadout.visibility()==BarReadout.Visibility.OFF){returnoccupiedBox();}"),
				"the classic look has no number: its column starts 10 px after the bar, so no room is kept for one");
		String steelStamina = body(hud, "publicvoidrenderElement(GuiGraphicsguiGraphics,DeltaTrackerdeltaTracker){if(UiLook.classic()){renderClassic(guiGraphics,deltaTracker);");
		require(!steelStamina.contains("?0.5f:1") && steelStamina.contains("look.resolve(hud.sheenFrame());"),
				"in the R775 look resolve mode turns the stamina bar gold instead of dimming it");
		String classicStamina = body(hud, "privatevoidrenderClassic(GuiGraphicsguiGraphics,DeltaTrackerdeltaTracker){");
		require(classicStamina.contains("floatalpha=ResolveModeEffect.getResolveEffectLvl(Minecraft.getInstance().player)>=0?0.5f:1;")
						&& classicStamina.contains("Bars.renderHorizontalBar(guiGraphics.pose(),x,y,staminaRatio,BAR_HORIZONTAL_FILL,BlitFloat.NO_TINT,alpha);")
						&& classicStamina.contains("ARGB.color(highlightAlpha*alpha,0xFF0000)")
						&& classicStamina.contains("ICON.render(guiGraphics.pose(),x-12,y-6,ARGB.white(alpha));"),
				"the classic stamina bar is ROTP's: dimmed in resolve mode, the flash a red box, the icon over the bar");
		require(hud.contains("Bars.renderHorizontalBarWithTranslucent(guiGraphics.pose(),x,y,energyRatio,stabilityRatio,Bars.BAR_HORIZONTAL_FILL,HAMON_COLOR,1.0F);")
						&& hud.contains("privatestaticfinalintHAMON_COLOR=0xFFFF00;"),
				"the classic Hamon bar shows its breath stability translucent over the energy, in Hamon yellow");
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
						&& hud.contains("CoreHudLayout.standToggles(1,classic)") && hud.contains("CoreHudLayout.skillBarY(classic)")
						&& hud.contains("intbarHeight=classic?Bars.HORIZONTAL_WIDTH:SteelBars.WIDTH;"),
				"each frame the bars, the column right of them and the skill bar go to the chosen look's places");
		require(count(hud, "CoreHudLayout.barWithIcon(getX(),getY(),UiLook.classic(),CoreHudLayout.INK_") == 5,
				"the bars pack by the chosen look's boxes");
		String mini = compact(source("client/ui/hud_power/StaminaMiniBar.java"));
		require(mini.contains("SteelBars.renderStyledMini(guiGraphics.pose(),getX(),getY(),staminaRatio,SteelBars.MINI_STAMINA);")
						&& mini.contains("if(UiLook.classic()){Bars.renderHorizontalBarMini(guiGraphics.pose(),getX(),getY(),staminaRatio,PowerHud.Stamina.BAR_HORIZONTAL_MINI_FILL,BlitFloat.NO_TINT,1);return;}"),
				"the stamina mini bar is styled, and ROTP's in the classic look");
		String controls = compact(source("client/ui/hud_power/PowerHudControlsElement.java"));
		require(controls.contains("CoreHudLayout.skillBarReserved(occupiedBox().h(),UiLook.classic())")
						&& controls.contains("PowerHudControlsElement.SLOT_HEIGHT+2,UiLook.classic());"),
				"the skill bar packs from the chosen look's place");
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
		require(stamina.equals(HudBox.ofEdges(barX - 15, CoreHudLayout.STAMINA_Y - 3, barX + 152, CoreHudLayout.STAMINA_Y + 13)),
				"the stamina box is the bar and its socket but for the socket's outer ink rows: " + stamina);
		require(energy.y() == stamina.bottom() + 1 && CoreHudLayout.ENERGY_Y - CoreHudLayout.STAMINA_Y == SteelBars.SOCKET_SIZE - 3,
				"the two sockets share one ink row, which the packer's gap keeps: " + energy);
		require(CoreHudLayout.SKILL_BAR_Y > energy.bottom() + 1, "the skill bar starts under the energy socket");
		HudBox reserved = CoreHudLayout.staminaReserved(CoreHudLayout.READOUT_ROOM);
		require(reserved.right() == barX + 152 + BarReadout.GAP + CoreHudLayout.READOUT_ROOM
						&& CoreHudLayout.RIGHT_COLUMN_X > reserved.right() && CoreHudLayout.staminaReserved(0).equals(stamina),
				"the stamina number's room keeps the right column clear: " + reserved);
		require(CoreHudLayout.stamina(false, false).equals(stamina) && CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, false).equals(energy)
						&& CoreHudLayout.standToggles(2, false).equals(CoreHudLayout.standToggles(2))
						&& CoreHudLayout.skillBarReserved(22, false).equals(CoreHudLayout.skillBarReserved(22)),
				"the boxes without a look are the R775 look's");
	}

	/** The classic look's places are ROTP's, as the core had them before R775 (core b97f8320). */
	private static void verifyClassicLayout() {
		require(CoreHudLayout.CLASSIC_BAR_HEIGHT == Bars.HORIZONTAL_WIDTH && CoreHudLayout.barHeight(true) == 8
				&& CoreHudLayout.barHeight(false) == SteelBars.WIDTH, "the classic bars are ROTP's 8 px");
		require(CoreHudLayout.energyY(true) == 28 && CoreHudLayout.energyY(false) == CoreHudLayout.ENERGY_Y,
				"the classic energy bar at 28, 12 under the stamina bar");
		require(CoreHudLayout.rightColumnX(true) == 251 && CoreHudLayout.rightColumnX(true) == CoreHudLayout.BAR_X + 8 + Bars.HORIZONTAL_LENGTH + 10,
				"the classic column 10 px right of the bars, at 251");
		require(CoreHudLayout.skillBarY(true) == 44 && CoreHudLayout.skillBar(101, 22, true).equals(new HudBox(4, 44, 101, 22))
						&& CoreHudLayout.skillBarReserved(22, true).equals(new HudBox(4, 44, CoreHudLayout.SKILL_BAR_BAND, 22)),
				"the classic skill bar at (4, 44)");
		require(CoreHudLayout.stamina(false, true).equals(HudBox.ofEdges(82, 13, 241, 27))
						&& CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, true).equals(HudBox.ofEdges(82, 27, 241, 37))
						&& CoreHudLayout.energy(CoreHudLayout.Energy.VAMPIRE, true).equals(HudBox.ofEdges(82, 25, 241, 39))
						&& CoreHudLayout.energy(CoreHudLayout.Energy.PILLAR_MAN, true).equals(HudBox.ofEdges(81, 23, 241, 40)),
				"the classic bars pack by their icons' ink, as before");
		require(CoreHudLayout.standToggles(3, true).equals(new HudBox(251, 12, 52, 16))
						&& CoreHudLayout.standRange(100, true, true).equals(new HudBox(251, 16, 100, 21)),
				"the classic toggles and range at 251");
		require(CoreHudLayout.stamina(true, true).equals(CoreHudLayout.stamina(true, false)), "the mini bar's box is the same in both looks");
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

	/** The stamina fill's two-pixel dither between zones, where its rows mix two zones' tones. */
	private static boolean dither(int x) {
		return x >= 29 && x <= 31 || x >= 59 && x <= 61 || x >= 105 && x <= 107;
	}

	private static boolean tick(int x) {
		for (int t : TICKS) {
			if (t == x) {
				return true;
			}
		}
		return x == SteelBars.CLASP_X || x == SteelBars.CLASP_X + 1;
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
