package rotp.core.client.ui;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import javax.imageio.ImageIO;

import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.client.input.controlscheme.WheelPlacementRules;
import rotp.core.client.input.controlscheme.WheelPressSmokeTest;
import rotp.core.client.ui.hud_power.PaperSlotsSmokeTest;
import rotp.core.client.ui.hud_power.SkillBarFramesSmokeTest;
import rotp.core.client.ui.hud_power.SlotFrameAtlas;

/**
 * The ability wheel and the slot frames in their two looks (owner 12-15, in antique bronze since 12-20). The R775 look, the
 * default: the even-rim ring painted pixel for pixel at the wheel's scale (WheelRingArt), the slot frames (SlotFrameAtlas), the cooldown
 * veil, the hovered name in the ring's hollow, the key labels clear of the band. The classic look: ROTP's ring, its
 * textures untouched, at R773's places. Checks the art, the places and that the wheel draws each look.
 */
public final class WheelFramesSmokeTest {
	private static final String FRAMES = "src/main/resources/assets/jojo_ripples/" + SlotFrameAtlas.TEXTURE;
	private static final String[][] CLASSIC_SHA256 = {
		{"ability_wheel.png", "d1d195209bc08a1d4b6b096698a634db10f6019af4b492fc381c6ba3e47cf841"},
		{"ability_wheel_ring.png", "75d708d1f05c64d6c4f9887c2dfcd117018dfb12300b988dc7582c28bdf00b0f"},
	};
	/** The brightest sky behind the wheel on a 1.21.1 day screenshot and the darkest on a night one. */
	private static final int DAY_SKY = 0xFFB3CFFF;
	private static final int NIGHT_SKY = 0xFF020304;
	private static int checks;

	private WheelFramesSmokeTest() {}

	public static void main(String[] args) throws IOException {
		run();
		System.out.println("Wheel frames smoke test passed (" + checks + " checks)");
	}

	public static void run() {
		try {
			verifyRingEdges();
			verifyRingStates();
			verifyOutlinesUnbroken();
			verifyRingScale();
			verifyFrameAtlas();
			verifyVeil();
			verifyHollowReadout();
			verifyReachCue();
			verifyArcTitle();
			verifyRadii();
			verifyPlacement();
			verifyWheelDrawsBothLooks();
			SkillBarFramesSmokeTest.run();
			PaperSlotsSmokeTest.run();
			WheelPressSmokeTest.run();
		}
		catch (IOException e) {
			throw new IllegalStateException("WheelFramesSmokeTest: " + e, e);
		}
	}

	/**
	 * Every band has an ink edge, then a one pixel basalt rim over the body's checker, the same all round: no light or dark
	 * side. The ring's eight bronze clasps sit on its edges at the four compass points and nowhere else.
	 */
	private static void verifyRingEdges() {
		for (WheelRingArt.Ring ring : new WheelRingArt.Ring[] {
				new WheelRingArt.Ring(4, -1, -1, 0, -1, -1), new WheelRingArt.Ring(8, -1, -1, 0, -1, -1)}) {
			int side = WheelRingArt.size(1);
			int[] art = WheelRingArt.paint(ring, 1)[0];
			int clasp = 0;
			int claspLight = 0;
			for (int y = 0; y < side; y++) {
				for (int x = 0; x < side; x++) {
					int here = art[y * side + x];
					require(here == art[y * side + side - 1 - x] && here == art[(side - 1 - y) * side + x]
									&& here == art[x * side + y],
							ring.sectors() + " sectors: the ring is the same on every side at " + x + "," + y);
					if (here == 0) {
						continue;
					}
					double dx = x + 0.5 - side / 2;
					double dy = y + 0.5 - side / 2;
					double r = Math.hypot(dx, dy);
					require(r >= WheelRingArt.INNER_RADIUS && r < WheelRingArt.OUTER_RADIUS, "the ring keeps to its band at r " + r);
					boolean edge = transparentNeighbour(art, side, x, y);
					require(edge ? here == WheelRingArt.INK || here == WheelRingArt.CLASP : here != WheelRingArt.INK,
							"the band's edge, and only its edge, is ink (or a clasp's bronze) at " + x + "," + y);
					if (here == WheelRingArt.CLASP || here == WheelRingArt.CLASP_LIGHT) {
						require(Math.min(Math.abs(dx), Math.abs(dy)) < 2, "a clasp sits only at a compass point, not at " + x + "," + y);
						clasp += here == WheelRingArt.CLASP ? 1 : 0;
						claspLight += here == WheelRingArt.CLASP_LIGHT ? 1 : 0;
					}
					if (here == WheelRingArt.RIM) {
						require(neighbour(art, side, x, y, WheelRingArt.INK) || neighbour(art, side, x, y, WheelRingArt.CLASP),
								"the rim runs right inside the ink at " + x + "," + y);
					}
					boolean body = here == WheelRingArt.BODY || here == WheelRingArt.BODY_ALT;
					if (body) {
						require(!neighbour(art, side, x, y, WheelRingArt.INK), "the body lies inside the rim at " + x + "," + y);
						int right = art[y * side + x + 1];
						int below = art[(y + 1) * side + x];
						require(x + 1 == side / 2 || right != here, "the body is a checker across, at " + x + "," + y);
						require(y + 1 == side / 2 || below != here, "the body is a checker down, at " + x + "," + y);
					}
				}
			}
			require(clasp == 8 * 6 && claspLight == 8 * 2, ring.sectors() + " sectors: eight clasps, each a light pair in six dark"
					+ " pixels: " + clasp + ", " + claspLight);
			Set<Integer> colours = colours(art);
			require(Set.of(0, WheelRingArt.INK, WheelRingArt.RIM, WheelRingArt.DIVIDER, WheelRingArt.BODY, WheelRingArt.BODY_ALT,
					WheelRingArt.CLASP, WheelRingArt.CLASP_LIGHT).containsAll(colours) && colours.contains(WheelRingArt.DIVIDER),
					"the plain ring is drawn in its tones only, with its dividers: " + colours.size());
		}
		require(WheelRingArt.INK == 0xFF120F0C && WheelRingArt.RIM == 0xFF524B43 && WheelRingArt.CLASP == 0xFF755E38
						&& WheelRingArt.CLASP_LIGHT == 0xFF917748 && WheelRingArt.RIM_HOVERED == 0xFFC99E3F
						&& WheelRingArt.DIVIDER == 0xE6443D36,
				"the ring in the 12-20 antique bronze: warm ink, basalt rim and dividers, bronze clasps, a sunk gold hover");
		require(WheelRingArt.BODY == 0xD4231F1B && WheelRingArt.BODY_ALT == 0xD42D2823,
				"the body is the lighter warm charcoal, 83 % opaque, that shows on a night sky");
		for (int body : new int[] {WheelRingArt.BODY, WheelRingArt.BODY_ALT}) {
			require(light(over(body, DAY_SKY)) < 72 && light(over(body, NIGHT_SKY)) > light(NIGHT_SKY) + 16,
					"the body is dark on a day sky and told from a night one");
		}
	}

	/**
	 * The hovered sector is rimmed in gold with its body glowing, the current one in bronze, each in its own sector; a clasp
	 * in either gives way to its rim.
	 */
	private static void verifyRingStates() {
		int sectors = 6;
		WheelRingArt.Ring ring = new WheelRingArt.Ring(sectors, 0, 1, 3, 1, 0);
		int side = WheelRingArt.size(1);
		int[][] layers = WheelRingArt.paint(ring, 1);
		int hoveredRim = 0;
		int currentRim = 0;
		int glow = 0;
		int clasps = 0;
		for (int y = 0; y < side; y++) {
			for (int x = 0; x < side; x++) {
				int i = y * side + x;
				double dx = x + 0.5 - side / 2;
				double dy = y + 0.5 - side / 2;
				double r = Math.hypot(dx, dy);
				boolean arc = r >= WheelExtraRowRules.INNER_RADIUS;
				int part = arc ? WheelRingArt.arcSlotAt(dx, dy, ring.arcSlots()) : WheelRingArt.sectorAt(dx, dy, sectors);
				int hovered = arc ? ring.arcHovered() : ring.hovered();
				int current = arc ? ring.arcCurrent() : ring.current();
				if (layers[0][i] == WheelRingArt.RIM_HOVERED) {
					hoveredRim++;
					require(part == hovered || nearDivider(dx, dy, arc ? ring.arcSlots() : sectors, arc), "gold rim outside the hovered slot at " + x + "," + y);
				}
				if (layers[0][i] == WheelRingArt.RIM_CURRENT) {
					currentRim++;
					require(part == current || nearDivider(dx, dy, arc ? ring.arcSlots() : sectors, arc), "bronze rim outside the current slot at " + x + "," + y);
				}
				if (layers[1][i] != 0) {
					glow++;
					require(part == hovered && (layers[0][i] == WheelRingArt.BODY || layers[0][i] == WheelRingArt.BODY_ALT)
									&& layers[1][i] == (layers[0][i] == WheelRingArt.BODY ? WheelRingArt.GLOW : WheelRingArt.GLOW_ALT),
							"the glow lies on the hovered body alone, in its checker, at " + x + "," + y);
				}
				if (layers[0][i] == WheelRingArt.CLASP || layers[0][i] == WheelRingArt.CLASP_LIGHT) {
					clasps++;
					require(!arc && part != hovered && part != current, "a clasp stays in the hovered or current slot's rim at " + x + "," + y);
				}
				if (layers[0][i] != 0 && arc) {
					require(part >= 0 && r < WheelExtraRowRules.OUTER_RADIUS, "the arc keeps to its slots and band at " + x + "," + y);
				}
			}
		}
		require(hoveredRim > 100 && currentRim > 100 && glow > 300, "the hovered and current slots show: " + hoveredRim + ", "
				+ currentRim + ", " + glow);
		// sector 0 runs from the top to the upper left, sector 1 on to the lower left: the top and left clasps give way
		require(clasps == 4 * 8, "the four clasps clear of the hovered and current slots stay: " + clasps + " pixels");
		require(WheelRingArt.GLOW >>> 24 > WheelRingArt.GLOW_ALT >>> 24 && (WheelRingArt.GLOW & 0xFFFFFF) == 0xFFFFFF,
				"the glow is white for its tint, in the checker's two steps");
		for (int n = 1; n <= 12; n++) {
			for (int k = 0; k < 64; k++) {
				double angle = (k + 0.37) * 2 * Math.PI / 64;
				double dx = Math.sin(angle) * 70;
				double dy = -Math.cos(angle) * 70;
				require(WheelRingArt.sectorAt(dx, dy, n) == wheelSector((int) Math.round(dx * 1000), (int) Math.round(dy * 1000), n),
						"the painted sector is the one the pointer picks, " + n + " sectors at angle " + angle);
			}
		}
	}

	/**
	 * The hovered slot is outlined in one unbroken gold line and the current one in one light line, whatever the angle of
	 * their dividers: the owner judges the ring at 4K, where a dotted edge shows.
	 */
	private static void verifyOutlinesUnbroken() {
		int side = WheelRingArt.size(1);
		for (int n = 2; n <= 12; n++) {
			for (int hovered = 0; hovered < n; hovered++) {
				int[] art = WheelRingArt.paint(new WheelRingArt.Ring(n, hovered, (hovered + 1) % n, 0, -1, -1), 1)[0];
				requireOnePiece(art, side, n + " sectors, hovered " + hovered);
			}
		}
		for (int slots = 2; slots <= 5; slots++) {
			for (int hovered = 0; hovered < slots; hovered++) {
				int[] art = WheelRingArt.paint(new WheelRingArt.Ring(0, -1, -1, slots, hovered, (hovered + 1) % slots), 1)[0];
				requireOnePiece(art, side, "an arc of " + slots + ", hovered " + hovered);
			}
		}
	}

	private static void requireOnePiece(int[] art, int side, String what) {
		int gold = pieces(art, side, WheelRingArt.RIM_HOVERED);
		int light = pieces(art, side, WheelRingArt.RIM_CURRENT);
		require(gold == 1 && light == 1, what + ": the outlines are unbroken, in pieces gold " + gold + ", light " + light);
	}

	/** The 8-connected pieces of one colour. */
	private static int pieces(int[] art, int side, int colour) {
		boolean[] seen = new boolean[art.length];
		int[] stack = new int[art.length];
		int pieces = 0;
		for (int start = 0; start < art.length; start++) {
			if (seen[start] || art[start] != colour) {
				continue;
			}
			pieces++;
			int top = 0;
			stack[top++] = start;
			seen[start] = true;
			while (top > 0) {
				int i = stack[--top];
				int x = i % side;
				int y = i / side;
				for (int ny = Math.max(0, y - 1); ny <= Math.min(side - 1, y + 1); ny++) {
					for (int nx = Math.max(0, x - 1); nx <= Math.min(side - 1, x + 1); nx++) {
						int j = ny * side + nx;
						if (!seen[j] && art[j] == colour) {
							seen[j] = true;
							stack[top++] = j;
						}
					}
				}
			}
		}
		return pieces;
	}

	/** Painted at the wheel's scale, the edges stay one pixel wide. */
	private static void verifyRingScale() {
		float scale = 0.7F;
		int side = WheelRingArt.size(scale);
		require(side == 2 * ((int) Math.ceil(WheelExtraRowRules.OUTER_RADIUS * scale) + 2), "the image fits the scaled arc");
		int[] art = WheelRingArt.paint(new WheelRingArt.Ring(8, 2, 5, 2, -1, 0), scale)[0];
		int ink = 0;
		for (int y = 0; y < side; y++) {
			for (int x = 0; x < side; x++) {
				int here = art[y * side + x];
				if (here != 0) {
					require(transparentNeighbour(art, side, x, y) ? here == WheelRingArt.INK || here == WheelRingArt.CLASP
									: here != WheelRingArt.INK, "at 0.7 the edge is still one ink pixel at " + x + "," + y);
					ink += here == WheelRingArt.INK ? 1 : 0;
				}
			}
		}
		require(ink > 400, "the scaled ring has its outline: " + ink);
	}

	private static void verifyFrameAtlas() throws IOException {
		BufferedImage atlas = image(FRAMES);
		require(atlas.getWidth() == SlotFrameAtlas.TEXTURE_WIDTH && atlas.getHeight() == SlotFrameAtlas.TEXTURE_HEIGHT, "the atlas is 256 x 96");
		for (SlotFrameAtlas.Frame frame : SlotFrameAtlas.Frame.values()) {
			int s = frame.size;
			// the ink, the rim and a 22 px frame's dark band are even all round; the well inside them is a one pixel checker
			int well = s == SlotFrameAtlas.CELL ? 3 : 2;
			require(even(atlas, frame.u, frame.v, s, well), frame + " is the same on all four sides, its well a checker");
			require(alpha(atlas, frame.u, frame.v) == 0 && alpha(atlas, frame.u + 1, frame.v) == 0
					&& alpha(atlas, frame.u, frame.v + 1) == 0, frame + ": its corners are cut");
			int outer = atlas.getRGB(frame.u + s / 2, frame.v);
			if (frame == SlotFrameAtlas.Frame.PULSE) {
				require(outer == 0xD2DFC06A && alpha(atlas, frame.u + s / 2, frame.v + 1) == 0,
						"the pick pulse is the frame's outer row alone, in translucent pale gold");
				continue;
			}
			require(outer == 0xFF120F0C, frame + ": a warm ink outline");
			int rim = atlas.getRGB(frame.u + s / 2, frame.v + 1);
			int pin = atlas.getRGB(frame.u + 1, frame.v + 2);
			boolean resting = frame == SlotFrameAtlas.Frame.COOLDOWN || frame == SlotFrameAtlas.Frame.UNUSABLE
					|| frame == SlotFrameAtlas.Frame.LOCKED;
			require(rim >>> 24 == 255 && pin >>> 24 == 255 && (resting ? pin == rim : pin != rim),
					frame + (resting ? ": a plain one pixel rim, no pins on a slot that cannot act"
							: ": a one pixel rim with bronze pins on the cut corners"));
			boolean open = frame == SlotFrameAtlas.Frame.PICKED || frame == SlotFrameAtlas.Frame.PICKED_HELD
					|| frame == SlotFrameAtlas.Frame.PICKED_TINT || frame == SlotFrameAtlas.Frame.PICKED_HELD_LIT;
			int middle = atlas.getRGB(frame.u + s / 2, frame.v + s / 2);
			int wellAlpha = frame == SlotFrameAtlas.Frame.LOCKED ? 0xD2 : 0xCA;
			require(open ? middle >>> 24 == 0 : middle >>> 24 == wellAlpha, frame + (open ? ": open in the middle" : ": a translucent well"));
			require(colours(atlas, frame.u, frame.v, s, s).size() <= 7, frame + ": a few stepped tones, no gradient");
		}
		int normalRim = atlas.getRGB(SlotFrameAtlas.Frame.NORMAL.u + 10, SlotFrameAtlas.Frame.NORMAL.v + 1);
		int hoveredRim = atlas.getRGB(SlotFrameAtlas.Frame.HOVERED.u + 11, SlotFrameAtlas.Frame.HOVERED.v + 1);
		require(normalRim == 0xFF443E38 && saturation(normalRim) < 0.35F && hue(hoveredRim) > 35 && hue(hoveredRim) < 55,
				"a basalt rim at rest, a gold one hovered");
		for (SlotFrameAtlas.Paper paper : SlotFrameAtlas.Paper.values()) {
			require(symmetric(atlas, paper.u(), paper.v(), 18, 18, true) && alpha(atlas, paper.u(), paper.v()) == 0
					&& alpha(atlas, paper.u() + 9, paper.v() + 9) == 255, "the paper slot " + paper + " is even, cut and filled");
		}
		for (SlotFrameAtlas.PaperOverlay overlay : SlotFrameAtlas.PaperOverlay.values()) {
			if (overlay == SlotFrameAtlas.PaperOverlay.STRIKE) {
				for (int i = 3; i < 15; i++) {
					require((atlas.getRGB(overlay.u() + i, overlay.v() + i) & 0xFFFFFF) == 0xB53842, "the strike runs corner to corner");
				}
				continue;
			}
			require(symmetric(atlas, overlay.u(), overlay.v(), 18, 18, true) && alpha(atlas, overlay.u() + 9, overlay.v() + 9) == 0,
					"the paper ring " + overlay + " leaves the icon clear");
		}
		SlotFrameAtlas.Sprite padlock = SlotFrameAtlas.Sprite.PADLOCK;
		require(symmetric(atlas, padlock.u, padlock.v, padlock.width, padlock.height, false), "the padlock is even left and right");
		SlotFrameAtlas.Sprite pip = SlotFrameAtlas.Sprite.PIP;
		require(symmetric(atlas, pip.u, pip.v, pip.width, pip.height, true), "the pip is even on all sides");
		SlotFrameAtlas.Sprite left = SlotFrameAtlas.Sprite.ARROW_LEFT;
		SlotFrameAtlas.Sprite right = SlotFrameAtlas.Sprite.ARROW_RIGHT;
		for (int y = 0; y < 7; y++) {
			for (int x = 0; x < 5; x++) {
				require(atlas.getRGB(left.u + x, left.v + y) == atlas.getRGB(right.u + 4 - x, right.v + y)
						&& atlas.getRGB(left.u + x, left.v + y) == atlas.getRGB(left.u + x, left.v + 6 - y), "the arrows mirror each other");
			}
		}
		SlotFrameAtlas.Sprite dot = SlotFrameAtlas.Sprite.REACH_DOT;
		require(symmetric(atlas, dot.u, dot.v, 3, 3, true) && alpha(atlas, dot.u, dot.v) == 0
						&& light(atlas.getRGB(dot.u + 1, dot.v + 1)) > 200 && light(atlas.getRGB(dot.u + 1, dot.v)) < 20,
				"the reach dot is lit and ringed in ink on all four sides, no shadow to one side");
	}

	private static void verifyVeil() {
		require(SlotFrameAtlas.veilRows(0) == 0 && SlotFrameAtlas.veilRows(-1) == 0 && SlotFrameAtlas.veilRows(1) == 16
				&& SlotFrameAtlas.veilRows(3) == 16 && SlotFrameAtlas.veilRows(0.5F) == 8 && SlotFrameAtlas.veilRows(0.01F) == 1,
				"the veil covers the cooldown still to run, in whole rows from the bottom");
		String frames = compact(source("client/ui/hud_power/SlotFrames.java"));
		require(frames.contains("publicstaticfinalintVEIL=0xA80B0D12;") && frames.contains("publicstaticfinalintVEIL_EDGE=0xE6A89F92;")
						&& frames.contains("renderVeil(guiGraphics,iconX,iconY,ratio,VEIL,VEIL_EDGE);")
						&& frames.contains("guiGraphics.fill(x,top,x+SlotFrameAtlas.ICON,top+1,edge);"),
				"a dark veil that keeps the icon readable, its top row lit in warm ash (not the old white wash)");
		require(frames.contains("publicstaticfinalintPAPER_VEIL=0xA0141720;") && frames.contains("publicstaticfinalintPAPER_VEIL_EDGE=0xFF8FA0B5;")
						&& frames.contains("renderVeil(guiGraphics,iconX,iconY,ratio,PAPER_VEIL,PAPER_VEIL_EDGE);"),
				"a paper slot's veil, lighter on the white page");
	}

	private static void verifyHollowReadout() {
		WheelHollowReadout.Layout one = WheelHollowReadout.layout(new int[] {60}, 9, true, 0, 0);
		require(one != null && one.lineTops()[0] == -18 && one.iconTop() == -36, "one line just over the crosshair, the icon over it");
		WheelHollowReadout.Layout three = WheelHollowReadout.layout(new int[] {80, 90, 100}, 9, true, 0, 0);
		require(three != null && three.lineTops()[0] == -36 && three.lineTops()[2] == -18, "three lines stack upwards");
		require(WheelHollowReadout.layout(new int[] {40, 40, 40, 40}, 9, false, 0, 0) == null, "no more than three lines");
		require(WheelHollowReadout.layout(new int[] {112}, 9, false, 0, 0) == null, "a line past the band's inner edge does not fit");
		require(WheelHollowReadout.layout(new int[] {30}, 9, false, 0, -14) == null,
				"a wheel moved off the screen's middle names nothing on the crosshair");
		require(WheelHollowReadout.layout(new int[] {30}, 9, false, 40, 0) != null, "a crosshair out to the side leaves the name");
		for (int width = 1; width <= WheelHollowReadout.WRAP_WIDTH; width++) {
			WheelHollowReadout.Layout layout = WheelHollowReadout.layout(new int[] {width}, 9, true, 0, 0);
			require(layout != null && layout.lineTops()[0] + 9 <= -WheelHollowReadout.CROSSHAIR_HALF
					&& Math.hypot((width + 1) / 2.0, layout.lineTops()[0]) <= WheelRingArt.INNER_RADIUS - 3,
					"a wrapped line of " + width + " fits above the crosshair inside the hollow");
		}
		// the crosshair is the screen's: on a wheel drawn smaller it takes more of the wheel's units (12 of them at 0.75)
		for (float scale : new float[] {1.0F, 0.85F, 0.75F, 0.5F}) {
			WheelHollowReadout.Layout scaled = WheelHollowReadout.layout(new int[] {60}, 9, false, 0, 0, scale);
			require(scaled != null && (scaled.lineTops()[0] + 9) * scale <= -(WheelHollowReadout.CROSSHAIR_HALF + WheelHollowReadout.AIR),
					"at " + scale + " the name's foot stays a pixel above the crosshair on the screen");
		}
		require(WheelHollowReadout.layout(new int[] {60}, 9, true, 0, 0, 1.5F).lineTops()[0] == -18,
				"a wheel drawn larger keeps the name where it was");
	}

	/** The R775 reach line's pluses stay apart at every wheel scale; the classic dots are R773's. */
	private static void verifyReachCue() {
		for (float scale : new float[] {1.0F, 0.85F, 0.7F, 0.5F}) {
			for (int slots = 1; slots <= 10; slots++) {
				List<int[]> centres = WheelReachCue.plusCentres(200, 150, scale, slots);
				require(centres.size() >= 3, "a reach line of " + slots + " slots at " + scale + " has its pluses");
				for (int i = 1; i < centres.size(); i++) {
					int[] a = centres.get(i - 1);
					int[] b = centres.get(i);
					require(Math.hypot(b[0] - a[0], b[1] - a[1]) >= 4,
							"two pluses of the reach line run together at " + scale + ", " + slots + " slots");
				}
			}
		}
		require(WheelReachCue.dots(200, 150, 1.0F, 3).size() == 30, "the classic line keeps its 1 px dots 4 apart");
	}

	/**
	 * The add-on row's title lies clear of the arc and of its key labels in both looks, where the wheel draws it; the
	 * classic look's stays where ROTP put it.
	 */
	private static void verifyArcTitle() {
		int line = 9;
		for (double grown : new double[] {1.0, 1.05}) {
			for (int slots = 1; slots <= 10; slots++) {
				int[] widths = new int[slots];
				Arrays.fill(widths, 6);
				List<WheelPlacementRules.Box> boxes = WheelPlacementRules.extraRow(slots, widths, 40, line, grown);
				WheelPlacementRules.Box title = boxes.get(boxes.size() - 1);
				require(title.y() == WheelPlacementRules.extraTitleY(0, 1.0F, true, line, grown),
						"the title is reserved where it is drawn, " + slots + " slots at " + grown);
				for (WheelPlacementRules.Box box : boxes.subList(0, boxes.size() - 1)) {
					require(title.y() >= box.bottom() || title.x() >= box.right() || box.x() >= title.right(),
							"the title lies under the arc and its key labels, " + slots + " slots at " + grown + ": "
									+ title + " meets " + box);
				}
			}
		}
		require(WheelPlacementRules.extraTitleY(0, 1.0F, true, line, 1.05) == 148
				&& WheelPlacementRules.extraTitleY(0, 1.0F, false, line, 1.05) == 138, "the classic title stays where ROTP put it");
	}

	/** The R775 key labels clear the band's ink and stay inside the arc's reach; the classic places are R773's. */
	private static void verifyRadii() {
		int lineHeight = 9;
		require(WheelPlacementRules.DIGIT_RADIUS_R775 - lineHeight / 2.0 > WheelRingArt.OUTER_RADIUS + 2
						&& WheelPlacementRules.DIGIT_RADIUS_R775 + lineHeight / 2.0 + 1 < WheelExtraRowRules.REACH_RADIUS,
				"the R775 labels sit between the band's outer ink and the arc's reach");
		require(WheelRingArt.INNER_RADIUS < WheelPlacementRules.ICON_RADIUS - WheelPlacementRules.FRAME_SIZE_R775 / 2.0 + 2
						&& WheelPlacementRules.ICON_RADIUS + WheelPlacementRules.FRAME_SIZE_R775 / 2.0 < WheelRingArt.OUTER_RADIUS + 1,
				"the frames sit across the band");
		require(WheelPlacementRules.DISC_RADIUS_R775 >= WheelRingArt.OUTER_RADIUS + 2,
				"the R775 disc holds the band and the pip on its rim");
		require(WheelPlacementRules.DIGIT_RADIUS == 90 && WheelPlacementRules.DISC_RADIUS == 71 && WheelPlacementRules.ICON_RADIUS == 75,
				"the classic ring keeps R773's radii");
		int[] widths = {5, 5, 5, 5, 5, 5, 5, 5};
		List<WheelPlacementRules.Box> classic = WheelPlacementRules.ring(8, widths, lineHeight, true);
		List<WheelPlacementRules.Box> steel = WheelPlacementRules.ring(8, widths, lineHeight, true,
				WheelPlacementRules.FRAME_SIZE_R775, WheelPlacementRules.DIGIT_RADIUS_R775);
		require(classic.equals(WheelPlacementRules.ring(8, widths, lineHeight, true, WheelPlacementRules.ICON_SIZE,
				WheelPlacementRules.DIGIT_RADIUS)), "the ring without a look is the classic one");
		require(steel.get(0).width() == 22 && WheelPlacementRules.radius(steel) > WheelPlacementRules.radius(classic),
				"the R775 ring keeps room for its frames and labels: " + WheelPlacementRules.radius(steel));
	}

	/** On every size the R775 wheel stays on screen and off the skill bar. */
	private static void verifyPlacement() {
		int lineHeight = 9;
		int[] widths = {5, 5, 5, 5, 5, 5, 5, 5, 5, 5};
		List<WheelPlacementRules.Box> ring = WheelPlacementRules.ring(10, widths, lineHeight, true,
				WheelPlacementRules.FRAME_SIZE_R775, WheelPlacementRules.DIGIT_RADIUS_R775);
		List<WheelPlacementRules.Box> bars = List.of(new WheelPlacementRules.Box(4, 50, 101, 33));
		int[][] screens = {{640, 400}, {768, 480}, {480, 270}, {427, 240}, {320, 240}, {640, 360}};
		for (int[] screen : screens) {
			WheelPlacementRules.Placement placement = WheelPlacementRules.place(screen[0], screen[1], bars, ring, List.of(),
					WheelPlacementRules.DISC_RADIUS_R775);
			WheelPlacementRules.Box bounds = placement.bounds();
			require(bounds.x() >= 0 && bounds.y() >= 0 && bounds.right() <= screen[0] && bounds.bottom() <= screen[1],
					"the wheel stays on a " + screen[0] + " x " + screen[1] + " screen: " + bounds);
			double keep = (WheelPlacementRules.DISC_RADIUS_R775 + 0.0) * placement.scale();
			WheelPlacementRules.Box bar = bars.get(0);
			double dx = Math.max(Math.max(bar.x() - placement.centreX(), 0), placement.centreX() - bar.right());
			double dy = Math.max(Math.max(bar.y() - placement.centreY(), 0), placement.centreY() - bar.bottom());
			require(Math.hypot(dx, dy) >= keep, "the band keeps off the skill bar on " + screen[0] + " x " + screen[1]);
		}
		WheelPlacementRules.Placement middle = WheelPlacementRules.place(640, 400, List.of(), ring, List.of(),
				WheelPlacementRules.DISC_RADIUS_R775);
		require(middle.centreX() == 320 && middle.centreY() == 200 && middle.scale() == 1.0F, "with room it stays in the middle");

		// with no key labels the disc decides the wheel's extent: ROTP's at 71, the R775 band and pip at 89
		int[] bare = {-1, -1, -1, -1, -1, -1};
		List<WheelPlacementRules.Box> bareClassic = WheelPlacementRules.ring(6, bare, lineHeight, true);
		List<WheelPlacementRules.Box> bareSteel = WheelPlacementRules.ring(6, bare, lineHeight, true,
				WheelPlacementRules.FRAME_SIZE_R775, WheelPlacementRules.DIGIT_RADIUS_R775);
		for (int[] screen : screens) {
			require(WheelPlacementRules.place(screen[0], screen[1], bars, bareClassic, List.of()).equals(
							WheelPlacementRules.place(screen[0], screen[1], bars, bareClassic, List.of(), WheelPlacementRules.DISC_RADIUS)),
					"the wheel placed without a look is ROTP's, on " + screen[0] + " x " + screen[1]);
		}
		require(WheelPlacementRules.place(640, 400, List.of(), bareSteel, List.of(), WheelPlacementRules.DISC_RADIUS_R775).bounds()
						.equals(new WheelPlacementRules.Box(320 - 89, 200 - 89, 178, 178)),
				"the R775 wheel keeps its disc of 89 on the screen");
	}

	/** The R775 look unless the classic one is chosen or a skin draws its own wheel; ROTP's ring kept for the classic look. */
	private static void verifyWheelDrawsBothLooks() throws IOException {
		String wheel = compact(source("client/ui/AbilitySelectionWheel.java"));
		require(wheel.contains("protectedbooleansteelLook(){return!UiLook.classic()&&DEFAULT_TEXTURE.equals(texture);}"),
				"the wheel takes the chosen look, and a skin's own wheel texture keeps ROTP's ring");
		require(wheel.contains("if(steel){renderSteelRing(guiGraphics,sectors,selectable,extraRow,textColor,partialTick,tooltipObstacles);}"
						+ "else{renderClassicRing(guiGraphics,sectors,selectable,x,y,width,height,textColor,partialTick,tooltipObstacles);}"),
				"the ring draws by the look");
		String classic = body(wheel, "privatevoidrenderClassicRing(");
		require(classic.contains("BlitFloat.blitRadial(pose,Minecraft.getInstance(),texture,x,y,width,height,0,angle0,fill,sectorTint);")
						&& classic.contains("pose.scale(1.1f,1.1f,1);") && classic.contains("WheelPlacementRules.DIGIT_RADIUS);")
						&& classic.contains("digitPos[1]-minecraft.font.lineHeight/2,textColor);"),
				"the classic ring is ROTP's: the translucent disc, the hovered sector grown, the labels at 90 in the skin's colour");
		require(classic.contains("PowerHudControlsElement.renderClassicCooldownFill(guiGraphics,slotX,slotY,"
						+ "PowerHudControlsElement.cooldownRatio(ability.ability,abilityCtx,partialTick));")
				&& classic.contains("booleancurrent=slot.index==abilities.slotIndex&&!highlight;if(current){"
						+ "ClassicHotbar.drawSelection(pose,false,slotX,slotY,BlitFloat.NO_TINT);}")
				&& classic.indexOf("popScale(pose);") > classic.indexOf("ClassicHotbar.drawSelection(")
				&& wheel.contains("ARGB32.multiply(BlitFloat.NO_TINT,PowerHudControlsElement.unusableIconTint()));"
						+ "PowerHudControlsElement.renderClassicCooldownFill(guiGraphics,iconX-3,iconY-3,slot.cooldown());"),
				"the classic ring shows the R775 ring's cooldowns and current slot in the official skill bar's pieces, at the"
						+ " wheel's scale");
		String steel = body(wheel, "privatevoidrenderSteelRing(");
		require(steel.contains("WheelRingTexture.render(pose,minecraft,centreX,centreY,newWheelRingArt.Ring(n,hovered,current,arcSlots,hoveredExtraSlot,arcCurrent),wheelScale,glow);")
						&& steel.contains("SlotFrames.renderFrameAround(") && steel.contains("SlotFrames.renderCooldownVeil(")
						&& steel.contains("posAtSector(i,n,WheelPlacementRules.DIGIT_RADIUS_R775);")
						&& steel.contains("SlotFrameAtlas.Sprite.PIP") && !steel.contains("blitRadial"),
				"the R775 ring is painted, framed, veiled, its labels out past the band, the current slot pinned");
		require(steel.contains("booleanlocked=!selectable[slot.index];") && steel.contains(":locked?SlotFrameAtlas.Frame.LOCKED")
						&& steel.contains("if(locked){SlotFrames.renderPadlock(pose,iconX,iconY,frame,SlotFrameAtlas.Sprite.PADLOCK);}")
						&& steel.contains("digitColor(highlight,usable)"),
				"a locked slot shows its iron frame and padlock, its icon tinted as before; the label's tone follows the slot");
		require(wheel.contains("WheelPlacementRules.place(this.width,this.height,bars,ring,extra,WheelPlacementRules.DISC_RADIUS_R775)")
						&& wheel.contains("WheelPlacementRules.FRAME_SIZE_R775,WheelPlacementRules.DIGIT_RADIUS_R775)"),
				"the R775 wheel is placed by its own ring");
		require(wheel.contains("if(steel&&renderHollowReadout(guiGraphics,hoveredExtraSlot<0)){return;}"),
				"the R775 wheel names the hovered slot in its hollow, the paper tooltip only where it does not fit");
		require(wheel.contains("if(steelLook()){renderSteelExtraRow(guiGraphics,row,textColor,obstacles);return;}")
						&& body(wheel, "privatevoidrenderExtraRow(").contains("BlitFloat.blitRadial(pose,minecraft,EXTRA_ROW_TEXTURE,")
						&& body(wheel, "privatevoidrenderSteelExtraRow(").contains("SlotFrameAtlas.Sprite.REACH_DOT")
						&& body(wheel, "privatevoidrenderSteelExtraRow(").contains("WheelReachCue.plusCentres(centreX,centreY,wheelScale,slots)"),
				"the add-on's row by the look");
		require(count(wheel, "Component.translatable(") == 1, "the wheel shows no instruction line");
		for (String[] pinned : CLASSIC_SHA256) {
			require(sha256("src/main/resources/assets/jojo_ripples/textures/" + pinned[0]).equals(pinned[1]),
					"the classic " + pinned[0] + " is ROTP's own, unchanged (add-on wheels draw it too)");
		}
	}

	/** The wheel's sector at a pointer offset, as AbilitySelectionWheel#getSlotIndexAt reads it (counter-clockwise). */
	private static int wheelSector(int xOffs, int yOffs, int sectors) {
		double angle = Math.atan2(xOffs, -yOffs);
		angle = 2 * Math.PI - angle;
		if (angle < 0) {
			angle += 2 * Math.PI;
		}
		if (angle >= 2 * Math.PI) {
			angle -= 2 * Math.PI;
		}
		return (int) Math.floor(sectors * angle / (2 * Math.PI));
	}

	/** Whether the point lies within a pixel and a half of a line between two sectors, or two of the arc's slots. */
	private static boolean nearDivider(double dx, double dy, int parts, boolean arc) {
		double angle = Math.atan2(dx, -dy);
		double step = arc ? WheelExtraRowRules.SLOT_SPAN : 2 * Math.PI / parts;
		double offset = arc ? angle - WheelExtraRowRules.slotStartAngle(0, parts) : angle;
		double toLine = Math.abs(Math.IEEEremainder(offset, step));
		return toLine * Math.hypot(dx, dy) <= 1.5;
	}

	private static boolean transparentNeighbour(int[] art, int side, int x, int y) {
		return x == 0 || y == 0 || x == side - 1 || y == side - 1 || art[y * side + x - 1] == 0 || art[y * side + x + 1] == 0
				|| art[(y - 1) * side + x] == 0 || art[(y + 1) * side + x] == 0;
	}

	private static boolean neighbour(int[] art, int side, int x, int y, int colour) {
		return art[y * side + x - 1] == colour || art[y * side + x + 1] == colour || art[(y - 1) * side + x] == colour
				|| art[(y + 1) * side + x] == colour;
	}

	private static Set<Integer> colours(int[] art) {
		Set<Integer> set = new HashSet<>();
		for (int c : art) {
			set.add(c);
		}
		return set;
	}

	private static Set<Integer> colours(BufferedImage im, int u, int v, int w, int h) {
		Set<Integer> set = new HashSet<>();
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (alpha(im, u + x, v + y) > 0) {
					set.add(im.getRGB(u + x, v + y));
				}
			}
		}
		return set;
	}

	/**
	 * Whether a frame of side {@code s} is the same on all four sides: turned half round and mirrored on its diagonal
	 * everywhere, and mirrored across and down from its edge to {@code well} pixels in. Inside that, each well pixel differs
	 * from the one to its right and the one below it.
	 */
	private static boolean even(BufferedImage im, int u, int v, int s, int well) {
		for (int y = 0; y < s; y++) {
			for (int x = 0; x < s; x++) {
				int here = im.getRGB(u + x, v + y);
				if (here != im.getRGB(u + s - 1 - x, v + s - 1 - y) || here != im.getRGB(u + y, v + x)) {
					return false;
				}
				int depth = Math.min(Math.min(x, s - 1 - x), Math.min(y, s - 1 - y));
				if (depth < well) {
					if (here != im.getRGB(u + s - 1 - x, v + y)) {
						return false;
					}
				}
				else if (here >>> 24 != 0 && (here == im.getRGB(u + x + 1, v + y) || here == im.getRGB(u + x, v + y + 1))) {
					return false;
				}
			}
		}
		return true;
	}

	private static boolean symmetric(BufferedImage im, int u, int v, int w, int h, boolean vertically) {
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int here = im.getRGB(u + x, v + y);
				if (here != im.getRGB(u + w - 1 - x, v + y) || vertically && here != im.getRGB(u + x, v + h - 1 - y)) {
					return false;
				}
			}
		}
		return true;
	}

	/** The translucent colour over an opaque one, as the game's default blend lays it. */
	private static int over(int argb, int under) {
		int a = argb >>> 24;
		int out = 0xFF000000;
		for (int shift = 16; shift >= 0; shift -= 8) {
			out |= ((argb >> shift & 255) * a + (under >> shift & 255) * (255 - a)) / 255 << shift;
		}
		return out;
	}

	private static int alpha(BufferedImage im, int x, int y) {
		return im.getRGB(x, y) >>> 24;
	}

	private static double light(int argb) {
		return 0.299 * (argb >> 16 & 255) + 0.587 * (argb >> 8 & 255) + 0.114 * (argb & 255);
	}

	private static float hue(int argb) {
		return java.awt.Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null)[0] * 360;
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
		throw new IllegalStateException("WheelFramesSmokeTest: no end to " + start);
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("WheelFramesSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("WheelFramesSmokeTest: " + message);
		}
		checks++;
	}
}
