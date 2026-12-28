package rotp.core.client.ui;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;

import rotp.core.api.skillbar.SelectionWheelRing;
import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.client.input.controlscheme.WheelPlacementRules;
import rotp.core.client.input.controlscheme.WheelPressSmokeTest;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.client.ui.hud_power.PaperSlotsSmokeTest;
import rotp.core.client.ui.hud_power.SkillBarFramesSmokeTest;
import rotp.core.client.ui.hud_power.SlotFrameAtlas;

/**
 * The ability wheel in its two looks (owner 12-15) and the paper menus' slot frames. The R775 look, the default (12-22):
 * sectors painted at the wheel's scale (WheelRingArt) with metal along their edges, the one pointed at warmer with gold lines,
 * or cold where it cannot be picked, one band round the abilities' ring, the name over the hotbar; on a small screen three quarters of the
 * size over the crosshair, less with the outer band. The classic look: ROTP's ring, its textures untouched, at R773's places.
 * Checks the art, the places and that the wheel draws each look.
 */
public final class WheelFramesSmokeTest {
	private static final String FRAMES = "src/main/resources/assets/jojo_ripples/" + SlotFrameAtlas.TEXTURE;
	private static final String[][] CLASSIC_SHA256 = {
		{"ability_wheel.png", "d1d195209bc08a1d4b6b096698a634db10f6019af4b492fc381c6ba3e47cf841"},
		{"ability_wheel_ring.png", "75d708d1f05c64d6c4f9887c2dfcd117018dfb12300b988dc7582c28bdf00b0f"},
	};
	/** For each sector of the largest wheel here. */
	private static final int[] NO_TIMES = new int[23];

	static {
		Arrays.fill(NO_TIMES, WheelRingArt.NO_TIME_LIMIT);
	}

	private static int checks;

	private WheelFramesSmokeTest() {}

	public static void main(String[] args) throws IOException {
		run();
		System.out.println("Wheel frames smoke test passed (" + checks + " checks)");
	}

	public static void run() {
		try {
			verifySectorsAtRest();
			verifySectorStates();
			verifyTimeLeft();
			verifyPartsPaintedAnew();
			verifyFrameAtlas();
			verifyVeil();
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

	/** The wheels the painter is checked on: abilities, slots of the extra row's arc, places of an add-on's ring. */
	private static final int[][] WHEELS = { {1, 0, 0}, {5, 0, 0}, {8, 0, 0}, {11, 0, 0}, {10, 2, 0}, {7, 0, 11}, {10, 2, 11}, {3, 1, 16} };

	private static WheelRingArt.Ring ring(int[] wheel, int hovered, int current, int emptyPlaces) {
		return new WheelRingArt.Ring(wheel[0], wheel[1], wheel[2], hovered, false, current, emptyPlaces, 0,
				hovered >= 0 ? WheelRingStyle.HOVERED_GROWTH : 0, WheelRingArt.NO_TINT);
	}

	/** With a padlock on one sector, which the pointer is on or not. */
	private static WheelRingArt.Ring lockedRing(int[] wheel, int locked, boolean pointedAt) {
		return new WheelRingArt.Ring(wheel[0], wheel[1], wheel[2], pointedAt ? locked : -1, pointedAt, -1, 0, 1L << locked, 0, WheelRingArt.NO_TINT);
	}

	/** A ground's colours: itself and with each step of the grain, half of it where the ground is faint. */
	private static Set<Integer> ground(int body) {
		boolean faint = body == WheelRingStyle.EMPTY_BODY || body == WheelRingStyle.TIME_GONE_BODY;
		Set<Integer> shades = new HashSet<>();
		for (int grain : faint ? new int[] {3, 1, 0, -2, -3} : new int[] {6, 3, 0, -3, -5}) {
			shades.add(body + grain * 0x010101);
		}
		return shades;
	}

	/** The sector the pointer picks at an offset from the centre, as the wheel counts them through; -1 for none. */
	private static int pointedAt(double dx, double dy, int[] wheel, float scale) {
		double x = dx / scale;
		double y = dy / scale;
		int slot = WheelExtraRowRules.slotAt(x, y, wheel[1], WheelRingStyle.REACH);
		if (slot >= 0) {
			return wheel[0] + slot;
		}
		int place = wheel[2] == 0 ? -1 : WheelRingRules.placeAt(x, y, wheel[2], wheel[1], WheelRingRules.R775);
		if (place >= 0) {
			return wheel[0] + wheel[1] + place;
		}
		return WheelRingRules.overHub(x, y, WheelRingRules.R775) ? -1
				: wheelSector((int) Math.round(x * 1000), (int) Math.round(y * 1000), wheel[0]);
	}

	/**
	 * At rest every sector lies in its band where the pointer picks it, with air to the next one; an ink and a metal line go
	 * unbroken along both of its arcs at any scale, the metal light where the light from the upper left falls on that edge; its
	 * ground has a grain of 2 x 2 pixels that is the same every time.
	 */
	private static void verifySectorsAtRest() {
		for (int[] wheel : WHEELS) {
			for (float scale : new float[] {1.0F, 0.87F, WheelRingStyle.SMALL_SCALE, WheelRingStyle.SMALL_SCALE_TWO_RINGS}) {
				WheelRingArt.Ring ring = ring(wheel, -1, -1, 0);
				int side = WheelRingArt.side(ring, scale);
				int[] art = WheelRingArt.paint(ring, NO_TIMES, scale);
				int[] sectors = new int[art.length];
				Map<Integer, Integer> blocks = new HashMap<>();
				Set<Integer> drawn = new HashSet<>();
				String what = Arrays.toString(wheel) + " at " + scale;
				for (int i = 0; i < art.length; i++) {
					sectors[i] = -1;
					if (art[i] == 0) {
						continue;
					}
					double dx = i % side + 0.5 - side / 2;
					double dy = i / side + 0.5 - side / 2;
					double r = Math.hypot(dx, dy);
					sectors[i] = pointedAt(dx, dy, wheel, scale);
					drawn.add(sectors[i]);
					boolean outer = sectors[i] >= wheel[0];
					double in = r - (outer ? WheelRingStyle.OUTER_FROM : WheelRingStyle.INNER_FROM) * scale;
					double out = (outer ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) * scale - r;
					require(in >= 0 && out > 0, what + ": in the band of the sector the pointer has there, at r " + r);
					WheelRingStyle.Metal metal = outer ? WheelRingStyle.PLATINUM : WheelRingStyle.IRON;
					String at = what + " at " + dx + "," + dy + " " + Integer.toHexString(art[i]);
					if (Math.min(in, out) < 1) {
						require(art[i] == metal.ink(), at + ": ink at the rim");
					}
					else if (Math.min(in, out) < 2) {
						require(art[i] == (dx + dy < 0 == out < 2 ? metal.light() : metal.shade()), at + ": metal beside it, lit from the upper left");
					}
					else {
						Set<Integer> ground = ground(outer ? WheelRingStyle.OUTER_BODY : WheelRingStyle.INNER_BODY);
						require(art[i] == metal.side() || ground.contains(art[i]), at + ": a lip at the sides, else the ground");
						int block = (i / side - side / 2 >> 1) * 1000 + (i % side - side / 2 >> 1) * 2 + (outer ? 1 : 0);
						if (art[i] != metal.side()) {
							Integer before = blocks.put(block, art[i]);
							require(before == null || before == art[i], at + ": the grain is in blocks of two");
						}
					}
					for (int beside : new int[] {i - 1, i - side}) {
						require(beside < 0 || sectors[beside] < 0 || sectors[beside] == sectors[i], what + ": air between two sectors, at " + dx + "," + dy);
					}
				}
				require(drawn.size() == wheel[0] + wheel[1] + wheel[2] && !drawn.contains(-1), what + ": every sector is drawn: " + drawn.size());
				for (boolean outer : new boolean[] {false, true}) {
					WheelRingStyle.Metal metal = outer ? WheelRingStyle.PLATINUM : WheelRingStyle.IRON;
					int arcs = 2 * (outer ? wheel[1] + wheel[2] : wheel[0]);
					require(pieces(art, side, Set.of(metal.ink())) == arcs && pieces(art, side, Set.of(metal.light(), metal.shade())) == arcs,
							what + ": two unbroken lines of ink and of metal for each sector, outer band " + outer);
				}
				require(colours(art).containsAll(ground(WheelRingStyle.INNER_BODY)), what + ": every step of the grain is there");
				require(Arrays.equals(art, WheelRingArt.paint(ring, NO_TIMES, scale)), what + ": the same picture every time");
			}
		}
		int half = WheelRingArt.side(ring(WHEELS[6], -1, -1, 0), 1) / 2;
		require(half - 1 == 116, "the wheel ends 116 from its centre, a sector pointed at included: " + half);
	}

	/**
	 * The sector pointed at is warmer and has gold round it: ink, a bright line and a darker one inside of it along its outer
	 * arc, unbroken, and a line along each other edge; one that cannot be picked is cold and stays as large as it is; what is
	 * chosen is a shade warmer, an empty place fainter, a locked one has colder iron.
	 */
	private static void verifySectorStates() {
		for (int[] wheel : WHEELS) {
			int count = wheel[0] + wheel[1] + wheel[2];
			for (int hovered = 0; hovered < count; hovered++) {
				int current = count > 1 ? (hovered + 1) % count : -1;
				WheelRingArt.Ring ring = ring(wheel, hovered, current, 0);
				int side = WheelRingArt.side(ring, 1);
				int[] art = WheelRingArt.paint(ring, NO_TIMES, 1);
				boolean outer = hovered >= wheel[0];
				WheelRingStyle.Gold gold = outer ? WheelRingStyle.OUTER_GOLD : WheelRingStyle.INNER_GOLD;
				Set<Integer> body = ground(outer ? WheelRingStyle.OUTER_HOVERED_BODY : WheelRingStyle.INNER_HOVERED_BODY);
				double from = outer ? WheelRingStyle.OUTER_FROM : WheelRingStyle.INNER_FROM;
				double end = (outer ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) + WheelRingStyle.HOVERED_GROWTH;
				String what = Arrays.toString(wheel) + ", pointed at " + hovered;
				require(pieces(art, side, Set.of(gold.light(), gold.shade())) == 1 && pieces(art, side, Set.of(gold.step())) == 1
								&& pieces(art, side, Set.of(gold.inner())) == 1 && pieces(art, side, Set.of(gold.ink())) == 2,
						what + ": the gold lines and the ink along both arcs are unbroken");
				require(count == 1 || colours(art).containsAll(Set.of(gold.side(), gold.sideInk())), what + ": and lines along the sides");
				Set<Integer> chosen = ground(WheelRingStyle.CURRENT_BODY);
				boolean warmer = current < 0;
				for (int y = 0; y < side; y++) {
					for (int x = 0; x < side; x++) {
						int here = art[y * side + x];
						double dx = x + 0.5 - side / 2;
						double dy = y + 0.5 - side / 2;
						double out = end - Math.hypot(dx, dy);
						double in = Math.hypot(dx, dy) - from;
						boolean bright = here == gold.light() || here == gold.shade();
						if (body.contains(here) || bright || here == gold.step() || here == gold.inner() || here == gold.side()) {
							require(pointedAt(dx, dy, wheel, 1) == hovered, what + ": it is lit where the pointer has it");
						}
						require(!body.contains(here) || out >= 3 && in >= 2, what + ": the ground ends at the lines");
						require(!bright || out >= 1 && out < 2 && here == (dx + dy < 0 ? gold.light() : gold.shade()),
								what + ": the bright line lies inside the ink, lit from the upper left");
						require(here != gold.step() || out >= 2 && out < 3, what + ": the darker step inside of that");
						require(here != gold.ink() || out > 0 && out < 1 || in >= 0 && in < 1, what + ": the ink at the rims");
						warmer |= chosen.contains(here);
					}
				}
				require(warmer, what + ": what is chosen shows");

				art = WheelRingArt.paint(lockedRing(wheel, hovered, true), NO_TIMES, 1);
				WheelRingStyle.Metal cold = WheelRingStyle.CLOSED_POINTED_IRON;
				Set<Integer> colds = colours(art);
				require(colds.containsAll(ground(WheelRingStyle.CLOSED_HOVERED_BODY)) && Collections.disjoint(colds, body)
								&& Collections.disjoint(colds, Set.of(gold.light(), gold.shade(), gold.step(), gold.inner(), gold.side()))
								&& pieces(art, side, Set.of(cold.light(), cold.shade())) == 2,
						what + " that cannot be picked: a cold ground and lines, no gold");
				require(farthest(art, side, Set.of(cold.ink())) < end - WheelRingStyle.HOVERED_GROWTH,
						what + " that cannot be picked: it does not grow");
				art = WheelRingArt.paint(lockedRing(wheel, hovered, false), NO_TIMES, 1);
				require(pieces(art, side, Set.of(WheelRingStyle.CLOSED_IRON.light(), WheelRingStyle.CLOSED_IRON.shade())) == 2,
						what + " with a padlock has its colder iron at rest");
			}
		}
		int[] art = WheelRingArt.paint(ring(new int[] {7, 0, 11}, -1, -1, 0b100), NO_TIMES, 1);
		Set<Integer> faint = colours(art);
		require(faint.containsAll(ground(WheelRingStyle.EMPTY_BODY)) && faint.contains(WheelRingStyle.EMPTY_PLATINUM.ink())
						&& faint.contains(WheelRingStyle.EMPTY_PLATINUM.light()), "an empty place is fainter, its lines too");
		art = WheelRingArt.paint(new WheelRingArt.Ring(6, 0, 0, 2, false, -1, 0, 0, 2, 0xFF00FF00), NO_TIMES, 1);
		require(colours(art).containsAll(Set.of(WheelRingStyle.INNER_GOLD.light() & 0xFF00FF00, WheelRingStyle.INNER_GOLD.step() & 0xFF00FF00))
				&& !colours(art).contains(WheelRingStyle.INNER_GOLD.light()), "an add-on's colour is multiplied into the gold");
		smallSectorEnds(new int[] {8, 0, 0}, 2, WheelRingStyle.SMALL_SCALE, 68, true);
		smallSectorEnds(new int[] {8, 0, 11}, 2, WheelRingStyle.SMALL_SCALE_TWO_RINGS, 56.56, true);
		smallSectorEnds(new int[] {8, 0, 11}, 8 + 4, WheelRingStyle.SMALL_SCALE_TWO_RINGS, 72.68, false);
	}

	/** On a small wheel too the sector pointed at grows by whole pixels and its lines are a pixel each; a narrow band has no darker step. */
	private static void smallSectorEnds(int[] wheel, int hovered, float scale, double end, boolean step) {
		WheelRingArt.Ring ring = ring(wheel, hovered, -1, 0);
		int side = WheelRingArt.side(ring, scale);
		int[] art = WheelRingArt.paint(ring, NO_TIMES, scale);
		WheelRingStyle.Gold gold = hovered < wheel[0] ? WheelRingStyle.INNER_GOLD : WheelRingStyle.OUTER_GOLD;
		double farthest = farthest(art, side, Set.of(gold.ink()));
		require(farthest > end - 1 && farthest < end, "at " + scale + " sector " + hovered + " grows to " + end + ": " + farthest);
		require(pieces(art, side, Set.of(gold.ink())) == 2 && pieces(art, side, Set.of(gold.light(), gold.shade())) == 1
						&& pieces(art, side, Set.of(gold.step())) == (step ? 1 : 0),
				"at " + scale + " the lines of sector " + hovered + " are unbroken, the darker step " + step);
	}

	/** How far from the centre the colours go. */
	private static double farthest(int[] art, int side, Set<Integer> of) {
		double farthest = 0;
		for (int i = 0; i < art.length; i++) {
			if (of.contains(art[i])) {
				farthest = Math.max(farthest, Math.hypot(i % side + 0.5 - side / 2, i / side + 0.5 - side / 2));
			}
		}
		return farthest;
	}

	/** An entry's sector is bright over the share of its time still to run, from its left; the last three tenths in red. */
	private static void verifyTimeLeft() {
		double from = WheelRingStyle.OUTER_FROM + 2 * WheelRingStyle.LINE_PIXELS;
		double to = WheelRingStyle.OUTER_TO - 2 * WheelRingStyle.LINE_PIXELS;
		// one of eleven places inside its lines, less the air and the line at each of its two sides
		double ground = Math.PI * (to * to - from * from) / 11
				- 2 * (WheelRingStyle.SEAM_PIXELS + WheelRingStyle.LINE_PIXELS) * (to - from);
		for (float left : new float[] {1.0F, 0.75F, 0.5F, 0.3F, 0.1F, 0.0F}) {
			int[] times = NO_TIMES.clone();
			times[7 + 5] = WheelRingArt.timeSteps(left);
			WheelRingArt.Ring ring = ring(new int[] {7, 0, 11}, -1, -1, 0);
			int side = WheelRingArt.side(ring, 1);
			int[] art = WheelRingArt.paint(ring, times, 1);
			int bright = 0;
			int gone = 0;
			Set<Integer> running = ground(left <= 0.3F ? WheelRingStyle.TIME_LEFT_LOW_BODY : WheelRingStyle.TIME_LEFT_BODY);
			Set<Integer> over = ground(WheelRingStyle.TIME_GONE_BODY);
			for (int c : art) {
				bright += running.contains(c) ? 1 : 0;
				gone += over.contains(c) ? 1 : 0;
			}
			require(Math.abs(bright + gone - ground) < 0.02 * ground && Math.abs(bright / (double) (bright + gone) - left) < 0.03,
					"of " + left + " of the time " + bright + " of " + (bright + gone) + " pixels are bright, side " + side);
		}
		int[] half = NO_TIMES.clone();
		half[7 + 5] = WheelRingArt.timeSteps(0.5F);
		require(colours(WheelRingArt.paint(ring(new int[] {7, 0, 11}, 7 + 5, -1, 0), half, 1))
						.containsAll(Set.of(WheelRingStyle.TIME_LEFT_HOVERED_BODY, WheelRingStyle.TIME_GONE_BODY)),
				"pointed at, a sector still shows how much of its time is gone");
		half[7 + 5] = WheelRingArt.timeSteps(0.25F);
		require(colours(WheelRingArt.paint(ring(new int[] {7, 0, 11}, 7 + 5, -1, 0), half, 1))
						.containsAll(Set.of(WheelRingStyle.TIME_LEFT_LOW_HOVERED_BODY, WheelRingStyle.TIME_GONE_BODY, WheelRingStyle.OUTER_GOLD.shade())),
				"and that little is left, inside of its gold, which is out of the light down there");
		// six abilities and four slots of a row that joined them, the first of which goes on
		int[] joined = NO_TIMES.clone();
		joined[6] = WheelRingArt.timeSteps(0.5F);
		int[] ofTen = {10, 0, 0};
		int side = WheelRingArt.side(ring(ofTen, 8, -1, 0), 1);
		int[] art = WheelRingArt.paint(ring(ofTen, 8, -1, 0), joined, 1);
		Set<Integer> shown = ground(WheelRingStyle.TIME_LEFT_BODY);
		shown.addAll(ground(WheelRingStyle.TIME_GONE_BODY));
		int lit = 0;
		for (int i = 0; i < art.length; i++) {
			if (shown.contains(art[i])) {
				lit++;
				require(pointedAt(i % side + 0.5 - side / 2, i / side + 0.5 - side / 2, ofTen, 1) == 6, "a joined slot's time is on its own sector alone");
			}
		}
		require(lit > 0 && colours(art).containsAll(ground(WheelRingStyle.TIME_LEFT_BODY)), "a joined slot that goes on shows its time in the abilities' ring");
		require(WheelRingArt.timeSteps(SelectionWheelRing.Entry.NO_TIME_LIMIT) == WheelRingArt.NO_TIME_LIMIT
				&& WheelRingArt.timeSteps(0.001F) == 1 && WheelRingArt.timeSteps(2) == WheelRingArt.TIME_STEPS, "whole steps, the last one kept");
	}

	/** From any state of a wheel to any other: painting the sectors that look different anew gives the picture of the whole. */
	private static void verifyPartsPaintedAnew() {
		int none = WheelRingArt.NO_TINT;
		int[] hit = NO_TIMES.clone();
		hit[10 + 2 + 5] = WheelRingArt.timeSteps(0.5F);
		int[] later = NO_TIMES.clone();
		later[10 + 2 + 5] = WheelRingArt.timeSteps(0.2F);
		WheelRingArt.Ring[] rings = {
				new WheelRingArt.Ring(10, 2, 11, -1, false, -1, 0, 0, 0, none),
				new WheelRingArt.Ring(10, 2, 11, 3, false, 2, 0b100, 1L << 14, 0, none),
				new WheelRingArt.Ring(10, 2, 11, 3, false, 2, 0b100, 1L << 14, 2, none),
				new WheelRingArt.Ring(10, 2, 11, 3, false, 3, 0b100, 1L << 14, 2, 0xFF00FF00),
				new WheelRingArt.Ring(10, 2, 11, 14, true, 2, 0b100, 1L << 14, 0, none),
				new WheelRingArt.Ring(10, 2, 11, 14, false, 2, 0b1000, 1L << 4, 0, none),
				new WheelRingArt.Ring(10, 2, 11, 17, false, 2, 0b100, 1L << 14, 1, none)};
		for (float scale : new float[] {1.0F, WheelRingStyle.SMALL_SCALE_TWO_RINGS}) {
			for (WheelRingArt.Ring was : rings) {
				for (WheelRingArt.Ring now : rings) {
					for (int[] time : new int[][] {NO_TIMES, hit, later}) {
						int[] art = WheelRingArt.paint(was, hit, scale);
						for (int i = 0; i < 23; i++) {
							if (!WheelRingArt.looksAlike(was, hit, now, time, i)) {
								WheelRingArt.paintSector(art, now, time, scale, i);
							}
						}
						require(Arrays.equals(art, WheelRingArt.paint(now, time, scale)), "at " + scale + " from " + was + " to " + now);
					}
				}
			}
		}
		int different = 0;
		for (int i = 0; i < 23; i++) {
			different += WheelRingArt.looksAlike(rings[2], hit, rings[6], hit, i) ? 0 : 1;
		}
		require(different == 2, "the pointer on another sector: that one and the one before are painted, no other: " + different);
	}

	/** The 8-connected pieces of what has these colours. */
	private static int pieces(int[] art, int side, Set<Integer> of) {
		boolean[] seen = new boolean[art.length];
		int[] stack = new int[art.length];
		int pieces = 0;
		for (int start = 0; start < art.length; start++) {
			if (seen[start] || !of.contains(art[start])) {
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
						if (!seen[j] && of.contains(art[j])) {
							seen[j] = true;
							stack[top++] = j;
						}
					}
				}
			}
		}
		return pieces;
	}

	private static void verifyFrameAtlas() throws IOException {
		BufferedImage atlas = image(FRAMES);
		require(atlas.getWidth() == SlotFrameAtlas.TEXTURE_WIDTH && atlas.getHeight() == SlotFrameAtlas.TEXTURE_HEIGHT, "the atlas is 256 x 96");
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
		SlotFrameAtlas.Sprite padlock = SlotFrameAtlas.Sprite.PADLOCK_PAPER;
		require(symmetric(atlas, padlock.u, padlock.v, padlock.width, padlock.height, false), "the padlock is even left and right");
	}

	private static void verifyVeil() {
		require(SlotFrameAtlas.veilRows(0) == 0 && SlotFrameAtlas.veilRows(-1) == 0 && SlotFrameAtlas.veilRows(1) == 16
				&& SlotFrameAtlas.veilRows(3) == 16 && SlotFrameAtlas.veilRows(0.5F) == 8 && SlotFrameAtlas.veilRows(0.01F) == 1,
				"the veil covers the cooldown still to run, in whole rows from the bottom");
		String frames = compact(source("client/ui/hud_power/SlotFrames.java"));
		require(frames.contains("publicstaticfinalintPAPER_VEIL=0xA0141720;") && frames.contains("publicstaticfinalintPAPER_VEIL_EDGE=0xFF8FA0B5;")
						&& frames.contains("guiGraphics.fill(x,top,x+SlotFrameAtlas.ICON,bottom,PAPER_VEIL);")
						&& frames.contains("guiGraphics.fill(x,top,x+SlotFrameAtlas.ICON,top+1,PAPER_VEIL_EDGE);"),
				"a paper slot's veil, lighter on the white page");
	}

	/**
	 * The add-on row's title, in the classic look alone, lies clear of the arc and of its key labels, where ROTP put it.
	 */
	private static void verifyArcTitle() {
		int line = 9;
		double grown = 1.05;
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
		require(WheelPlacementRules.extraTitleY(0, 1.0F, true, line, 1.05) == 148
				&& WheelPlacementRules.extraTitleY(0, 1.0F, false, line, 1.05) == 138, "the classic title stays where ROTP put it");
	}

	/** The R775 look's bands lie one round the other with air between, their numbers off both; the classic places are R773's. */
	private static void verifyRadii() {
		int half = 9 / 2 + 1;
		require(WheelRingStyle.INNER_TO + WheelRingStyle.HOVERED_GROWTH < WheelRingStyle.OUTER_FROM
						&& WheelRingStyle.DEAD_CENTRE < WheelRingStyle.INNER_FROM
						&& WheelRingStyle.INNER_ICONS * 2 == WheelRingStyle.INNER_FROM + WheelRingStyle.INNER_TO
						&& WheelRingStyle.OUTER_ICONS * 2 == WheelRingStyle.OUTER_FROM + WheelRingStyle.OUTER_TO,
				"a sector that grows keeps off the outer band, the icons lie in the middle of theirs");
		require(WheelRingStyle.INNER_NUMBERS_IN_HOLLOW + half < WheelRingStyle.INNER_FROM
						&& WheelRingStyle.INNER_NUMBERS - half >= WheelRingStyle.INNER_TO + WheelRingStyle.HOVERED_GROWTH
						&& WheelRingStyle.OUTER_NUMBERS - half >= WheelRingStyle.OUTER_TO + WheelRingStyle.HOVERED_GROWTH,
				"the numbers lie off the bands");
		double scale = WheelRingStyle.SMALL_SCALE;
		require(WheelRingStyle.INNER_FROM * scale == 45 && WheelRingStyle.INNER_TO * scale == 66
						&& WheelRingStyle.SMALL_INNER_NUMBERS - half >= WheelRingStyle.INNER_TO * scale + WheelRingStyle.HOVERED_GROWTH
						&& WheelRingStyle.INNER_NUMBERS_IN_HOLLOW * scale + half < WheelRingStyle.INNER_FROM * scale
						&& (WheelRingStyle.INNER_TO - WheelRingStyle.INNER_FROM) * scale >= WheelPlacementRules.ICON_SIZE
						&& WheelPlacementRules.iconScale(WheelRingStyle.SMALL_SCALE) == 1.0F
						&& WheelPlacementRules.numberScale(WheelRingStyle.SMALL_SCALE) == 1.0F,
				"the small wheel's band holds icons and numbers of full size");
		double two = WheelRingStyle.SMALL_SCALE_TWO_RINGS;
		float icon = WheelPlacementRules.ICON_SIZE * WheelPlacementRules.iconScale(WheelRingStyle.SMALL_SCALE_TWO_RINGS);
		require(Math.round(WheelRingStyle.INNER_FROM * two) == 37 && Math.round(WheelRingStyle.INNER_TO * two) == 55
						&& Math.round(WheelRingStyle.OUTER_FROM * two) == 57 && Math.round(WheelRingStyle.OUTER_TO * two) == 71
						&& WheelRingStyle.INNER_NUMBERS_IN_HOLLOW * two + half < WheelRingStyle.INNER_FROM * two
						&& icon == 12 && (WheelRingStyle.OUTER_TO - WheelRingStyle.OUTER_FROM) * two >= icon
						&& (WheelRingStyle.INNER_TO - WheelRingStyle.INNER_FROM) * two >= icon
						&& WheelPlacementRules.numberScale(WheelRingStyle.SMALL_SCALE_TWO_RINGS) == 1.0F,
				"with two rings the icons are 12 on each side and as high as their bands hold, the numbers of full size");
		require(WheelPlacementRules.DIGIT_RADIUS == 90 && WheelPlacementRules.DISC_RADIUS == 71 && WheelPlacementRules.ICON_RADIUS == 75,
				"the classic ring keeps R773's radii");
		int[] widths = {5, 5, 5, 5, 5, 5, 5, 5};
		require(WheelPlacementRules.ring(8, widths, 9, true).equals(WheelPlacementRules.ring(8, widths, 9, true,
				WheelPlacementRules.ICON_RADIUS, WheelPlacementRules.DIGIT_RADIUS)), "the ring without a look is the classic one");
	}

	/**
	 * On every size the R775 wheel, with one ring or two, stays on the screen and over the crosshair, and goes up from there only
	 * where something of it that is read would lie on the line over the hotbar. On a small screen it is smaller.
	 */
	private static void verifyPlacement() {
		int[] none = {};
		verifyPlacement(none, new int[] {5, 5});
		verifyNamedPlaces(none);
	}

	private static void verifyPlacement(int[] none, int[] arc) {
		int lineHeight = 9;
		for (int[] screen : new int[][] { {640, 400}, {768, 480}, {480, 270}, {427, 240}, {320, 240}, {640, 360}, {568, 320} }) {
			int lineTop = screen[1] - 62;
			for (int abilities : new int[] {1, 4, 7, 8, 9, 10}) {
				for (int[] arcNumbers : new int[][] {none, arc}) {
					for (boolean second : new boolean[] {false, true}) {
						int[] widths = new int[abilities];
						Arrays.fill(widths, 5);
						WheelPlacementRules.R775Placement placed = WheelPlacementRules.placeR775(screen[0], screen[1], lineTop, widths,
								arcNumbers, second, lineHeight);
						WheelPlacementRules.Placement at = placed.placement();
						double scale = at.scale();
						boolean outerBand = second || arcNumbers.length > 0;
						boolean small = screen[1] < WheelRingStyle.SMALL_SCREEN_HEIGHT;
						double reach = (second || small && outerBand ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) * scale
								+ WheelRingStyle.HOVERED_GROWTH;
						String what = abilities + " abilities, " + arcNumbers.length + " in the arc, second ring " + second + " on "
								+ screen[0] + " x " + screen[1] + ": " + placed;
						require(at.centreX() - reach >= 0 && at.centreX() + reach <= screen[0] && at.centreY() - reach >= 0
								&& at.centreY() + reach <= screen[1], what + " stays on the screen");

						int icon = Math.round(8 * WheelPlacementRules.iconScale(at.scale()));
						int letters = Math.round(4 * WheelPlacementRules.numberScale(at.scale()));
						int lowest = 0;
						for (int i = 0; i < abilities; i++) {
							double angle = WheelRingRules.abilitySector(i, abilities).middle();
							lowest = Math.max(lowest, WheelPlacementRules.pointAt(at.centreX(), at.centreY(), at.scale(), angle, WheelRingStyle.INNER_ICONS)[1] + icon);
							lowest = Math.max(lowest, WheelPlacementRules.pointAt(at.centreX(), at.centreY(), at.scale(), angle, placed.innerNumbers())[1] + letters);
						}
						for (int i = 0; i < arcNumbers.length; i++) {
							double angle = WheelExtraRowRules.slotAngle(i, arcNumbers.length);
							lowest = Math.max(lowest, WheelPlacementRules.pointAt(at.centreX(), at.centreY(), at.scale(), angle, WheelRingStyle.OUTER_ICONS)[1] + icon);
							if (placed.outerNumbers()) {
								lowest = Math.max(lowest, WheelPlacementRules.pointAt(at.centreX(), at.centreY(), at.scale(), angle, WheelRingStyle.OUTER_NUMBERS)[1] + letters);
							}
						}
						for (int i = 0; second && i < 11; i++) {
							double angle = WheelRingRules.sector(i, 11, arcNumbers.length, WheelRingRules.R775).middle();
							lowest = Math.max(lowest, WheelPlacementRules.pointAt(at.centreX(), at.centreY(), at.scale(), angle, WheelRingStyle.OUTER_ICONS)[1] + icon);
							if (placed.outerNumbers()) {
								lowest = Math.max(lowest, WheelPlacementRules.pointAt(at.centreX(), at.centreY(), at.scale(), angle, WheelRingStyle.OUTER_NUMBERS)[1] + letters);
							}
						}
						require(lowest <= lineTop, what + " has its icons and numbers above the line at " + lineTop + ": " + lowest);
						int rise = screen[1] / 2 - at.centreY();
						require(at.centreX() == screen[0] / 2 && rise >= 0 && (rise == 0 || lowest + rise > lineTop - 12),
								what + " stands over the crosshair, or up from it where the line needs the room: " + rise);
						if (small) {
							int mostRise = outerBand ? screen[1] >= 270 ? 0 : 12 : WheelRingStyle.SMALL_MOST_RISE;
							require(at.scale() == (outerBand ? WheelRingStyle.SMALL_SCALE_TWO_RINGS : WheelRingStyle.SMALL_SCALE) && rise <= mostRise,
									what + " goes " + mostRise + " up at most");
						}
						else {
							require(at.scale() == 1.0F, what + " has its full size");
						}
					}
				}
			}
		}
	}

	/** The sizes and places the design gives by number. */
	private static void verifyNamedPlaces(int[] none) {
		int lineHeight = 9;
		int[] eight = {5, 5, 5, 5, 5, 5, 5, 5};
		WheelPlacementRules.R775Placement small = WheelPlacementRules.placeR775(480, 270, 208, eight, none, false, lineHeight);
		require(small.placement().centreY() == 135 && Math.abs(small.innerNumbers() * WheelRingStyle.SMALL_SCALE - WheelRingStyle.SMALL_INNER_NUMBERS) < 1.0E-9,
				"at 480 x 270 eight abilities stand right over the crosshair, their numbers at 74: " + small);
		WheelPlacementRules.R775Placement smallTwo = WheelPlacementRules.placeR775(480, 270, 208, eight, none, true, lineHeight);
		require(smallTwo.placement().centreX() == 240 && smallTwo.placement().centreY() == 135 && smallTwo.placement().scale() == 0.62F
						&& !smallTwo.outerNumbers() && smallTwo.innerNumbers() == WheelRingStyle.INNER_NUMBERS_IN_HOLLOW,
				"with a second ring too, at 0.62, without the outer numbers: " + smallTwo);
		WheelPlacementRules.R775Placement middle = WheelPlacementRules.placeR775(640, 400, 338, eight, none, true, lineHeight);
		require(middle.placement().centreX() == 320 && middle.placement().centreY() == 200 && middle.placement().scale() == 1.0F && middle.outerNumbers()
						&& middle.innerNumbers() == WheelRingStyle.INNER_NUMBERS_IN_HOLLOW,
				"at 640 x 400 both rings stand in the middle, with their numbers");
		List<WheelPlacementRules.Box> classic = WheelPlacementRules.ring(8, eight, lineHeight, true);
		WheelPlacementRules.Placement two = WheelPlacementRules.placeClassicWithRing(640, 400, 338, 138, classic, List.of());
		require(two.centreX() == 320 && two.centreY() == 196 && two.scale() == 1.0F, "two classic rings keep 4 units above the line: " + two);
		two = WheelPlacementRules.placeClassicWithRing(640, 400, 338, 130, classic, List.of());
		require(two.centreX() == 320 && two.centreY() == 200 && two.scale() == 1.0F, "over the crosshair where that is so: " + two);
		two = WheelPlacementRules.placeClassicWithRing(640, 400, 338, 145, classic, List.of());
		require(two.centreX() == 320 && two.centreY() == 189 && two.scale() == 1.0F, "up as far as their lowest number needs: " + two);
		two = WheelPlacementRules.placeClassicWithRing(640, 340, 286, 138, classic, List.of());
		require(two.centreY() == WheelRingRules.CLASSIC.discRadius() && two.scale() == 1.0F, "with less air rather than smaller: " + two);
		require(WheelPlacementRules.outerPadlockInset(1.0F) == 0 && WheelPlacementRules.outerPadlockInset(WheelRingStyle.SMALL_SCALE_TWO_RINGS) == 1
						&& WheelPlacementRules.outerPadlockInset(0.5F) == 0,
				"the padlock on an outer place goes in by a unit in the small window");
		two = WheelPlacementRules.placeClassicWithRing(480, 270, 208, 138, classic, List.of());
		require(two.centreX() == 240 && two.centreY() + two.scale() * WheelRingRules.CLASSIC.discRadius() <= 208 && two.scale() > 0.6F,
				"as large as they can be over the line where the screen is small: " + two);
	}

	/** The R775 look unless the classic one is chosen or a skin draws its own wheel; ROTP's ring kept for the classic look. */
	private static void verifyWheelDrawsBothLooks() throws IOException {
		String wheel = compact(source("client/ui/AbilitySelectionWheel.java"));
		require(wheel.contains("protectedbooleansteelLook(){return!UiLook.classic()&&DEFAULT_TEXTURE.equals(texture);}"),
				"the wheel takes the chosen look, and a skin's own wheel texture keeps ROTP's ring");
		require(wheel.contains("if(steel){renderSteelWheel(guiGraphics,sectors,selectable,extraRow!=null?extraRow.row():null,partialTick);}"
						+ "else{List<SkillBarExtraRow.Slot>joined=joinedSlots();"
						+ "renderClassicRing(guiGraphics,sectors,selectable,joined,x,y,width,height,textColor,partialTick,tooltipObstacles);"
						+ "if(extraRow!=null&&joined.isEmpty()){renderExtraRow(guiGraphics,extraRow.row(),textColor,tooltipObstacles);}"
						+ "if(secondRing!=null){renderSecondRing(guiGraphics,secondRing.ring(),tooltipObstacles);}}"),
				"the ring draws by the look");
		String classic = body(wheel, "privatevoidrenderClassicRing(");
		String classicSector = body(wheel, "privatevoidrenderClassicSector(");
		String classicNumber = body(wheel, "privatevoidrenderClassicNumber(");
		require(classicSector.contains("BlitFloat.blitRadial(pose,Minecraft.getInstance(),texture,x,y,width,height,0,angle0,fill,sectorTint);")
						&& classicSector.contains("pose.scale(1.1f,1.1f,1);") && classicNumber.contains("WheelPlacementRules.DIGIT_RADIUS);")
						&& classicNumber.contains("digitPos[1]-minecraft.font.lineHeight/2,textColor);")
						&& count(classic, "renderClassicSector(pose,x,y,width,height,angle0,fill,") == 2 && count(classic, "renderClassicNumber(guiGraphics,") == 2,
				"the classic ring is ROTP's: the translucent disc, the hovered sector grown, the labels at 90 in the skin's colour,"
						+ " for the slots of a row that joined it too");
		require(classic.contains("intn=sectors.size()+joined.size();")
						&& body(wheel, "privatevoidrenderSteelExtraRow(").contains("joined?WheelRingRules.abilitySector(abilityCount+i,abilityCount+slots).middle()")
						&& body(wheel, "protectedintextraSlotAt(").contains("if(!joinedSlots().isEmpty()){returnMath.max(-1,sectorAt(mouseX,mouseY)-shownSlots().size());}")
						&& body(wheel, "privateintsectorAt(").contains("intsectors=ringSectors();"),
				"a row that joined the bar is drawn and pointed at in the abilities' ring, behind them, in either look");
		require(classic.contains("PowerHudControlsElement.renderClassicCooldownFill(guiGraphics,slotX,slotY,"
						+ "PowerHudControlsElement.cooldownRatio(ability.ability,abilityCtx,partialTick));")
				&& classic.contains("booleancurrent=slot.index==abilities.slotIndex&&!joinedChosen&&!highlight;if(current){"
						+ "ClassicHotbar.drawSelection(pose,false,slotX,slotY,BlitFloat.NO_TINT);}")
				&& classic.indexOf("popScale(pose);") > classic.indexOf("ClassicHotbar.drawSelection(")
				&& wheel.contains("ARGB32.multiply(BlitFloat.NO_TINT,PowerHudControlsElement.unusableIconTint()));"
						+ "PowerHudControlsElement.renderClassicCooldownFill(guiGraphics,iconX-3,iconY-3,slot.cooldown());"),
				"the classic ring shows the R775 ring's cooldowns and current slot in the official skill bar's pieces, at the"
						+ " wheel's scale");
		String steel = wheel.substring(wheel.indexOf("privatevoidrenderSteelWheel("), wheel.indexOf("protectedbooleansteelLook()"));
		require(steel.contains("WheelRingTexture.render(guiGraphics.pose(),minecraft,centreX,centreY,") && !steel.contains("blitRadial")
						&& steel.contains("CoolingIcon.draw(guiGraphics,x,y,cooldown,()->icon.drawAt(x,y));"),
				"the R775 wheel is painted, its icons show their cooldown");
		require(steel.contains("booleanlocked=!selectable[slot.index];")
						&& steel.contains("inttint=locked?PowerHudControlsElement.LOCKED_ICON_TINT:PowerHudControlsElement.abilityColor(BlitFloat.NO_TINT,ability);")
						&& steel.contains("if(locked){floatinset=distance>=WheelRingStyle.OUTER_FROM?WheelPlacementRules.outerPadlockInset(wheelScale)/scale:0;"
								+ "renderPadlock(pose,x-inset,y-inset);}"),
				"a locked ability has its padlock and tint");
		require(steel.contains("if(joined||outerNumbers){") &&steel.contains("if(outerNumbers&&entry.number()!=")
						&& wheel.contains("innerNumbers=placed.innerNumbers();outerNumbers=placed.outerNumbers();"),
				"the outer numbers are drawn where they have room");
		require(wheel.contains("Componentlocked=lockedName();if(locked!=null){abilityNames.add(locked);}")
						&& body(wheel, "privateComponentlockedName(").contains("withColor(WheelRingStyle.LOCKED_NAME)")
						&& steel.contains("if(sectors.get(i).index==lockedSlotIndex){closed=i;}")
						&& steel.contains("elseif(isOnRing()&&!places.get(ringSelection.place()).isEmpty()){closed=abilityCount+rowSlots+ringSelection.place();}")
						&& steel.contains("closed>=0?closed:hovered,closed>=0,current,emptyPlaces,locked,growth,tint)"),
				"a locked ability pointed at is named in grey, its sector and a closed place of an add-on's ring are the grey ones");
		require(body(wheel, "privatestaticintnumberColor(").contains(
						"returnhighlight?WheelRingStyle.NUMBER_HOVERED:usable?WheelRingStyle.NUMBER:WheelRingStyle.NUMBER_CLOSED;")
						&& body(wheel, "privatevoidrenderSteelNumber(").contains("DarkShadowText.draw("),
				"the numbers of both rings have the same three tones, with the shadow of the numbers beside the bars");
		require(body(wheel, "privatevoidrenderSecondRing(").contains("Stringdigit=entry.isEmpty()?null:InputHandler.getInstance().hotbarNumberKeyLabel(entry.number()-1);"),
				"an empty place has no number in the classic look either");
		require(body(wheel, "privatevoidrenderSecondRing(").contains("entry.isLocked()?CLASSIC_CLOSED_ICON_TINT:BlitFloat.NO_TINT);"
						+ "if(entry.isLocked()){renderPadlock(pose,iconX,iconY);}")
						&& body(wheel, "privatevoidrenderSecondRing(").contains("digitPos[1]-minecraft.font.lineHeight/2,WheelRingStyle.NUMBER);"),
				"in the classic look an add-on's closed entry is darker and has the padlock, its numbers are white");
		require(body(wheel, "privatevoidrenderSecondRing(").contains("booleanhighlight=i==ringSelection.place()&&!entry.isEmpty();"
						+ "floatalpha=!highlight?CLASSIC_SECTOR_ALPHA:entry.canPick()?CLASSIC_POINTED_ALPHA:CLASSIC_CLOSED_POINTED_ALPHA;")
						&& body(wheel, "privatevoidrenderSecondRing(").contains("ARGB.white(alpha));"),
				"a closed place pointed at has the mark too, dimmed");
		require(wheel.contains("if(line!=null){line.drawOverHotbar(guiGraphics,shown);}elseif(!abilityNames.isEmpty()){TooltipParams.set(TooltipParams.paperStyle());"),
				"the R775 wheel and an add-on's ring name what is pointed at over the hotbar, the classic wheel its abilities on paper");
		require(body(wheel, "privatevoidrenderExtraRow(").contains("BlitFloat.blitRadial(pose,minecraft,EXTRA_ROW_TEXTURE,")
						&& body(wheel, "privatevoidrenderSecondRing(").contains("BlitFloat.blitRadial(pose,minecraft,EXTRA_ROW_TEXTURE,"),
				"the classic look cuts what lies round its ring from ROTP's picture");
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

	private static Set<Integer> colours(int[] art) {
		Set<Integer> set = new HashSet<>();
		for (int c : art) {
			set.add(c);
		}
		return set;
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

	private static int alpha(BufferedImage im, int x, int y) {
		return im.getRGB(x, y) >>> 24;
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
