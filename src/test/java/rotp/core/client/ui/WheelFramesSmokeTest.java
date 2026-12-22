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

import rotp.core.api.skillbar.SelectionWheelRing;
import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.client.input.controlscheme.WheelPlacementRules;
import rotp.core.client.input.controlscheme.WheelPressSmokeTest;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.client.ui.hud_power.PaperSlotsSmokeTest;
import rotp.core.client.ui.hud_power.SkillBarFramesSmokeTest;
import rotp.core.client.ui.hud_power.SlotFrameAtlas;

/**
 * The ability wheel in its two looks (owner 12-15) and the paper menus' slot frames. The R775 look, the default (12-22): plain
 * sectors painted at the wheel's scale (WheelRingArt), a rim round the one pointed at alone, one band round the abilities' ring,
 * the name over the hotbar. The classic look: ROTP's ring, its textures untouched, at R773's places. Checks the art, the
 * places and that the wheel draws each look.
 */
public final class WheelFramesSmokeTest {
	private static final String FRAMES = "src/main/resources/assets/jojo_ripples/" + SlotFrameAtlas.TEXTURE;
	private static final String[][] CLASSIC_SHA256 = {
		{"ability_wheel.png", "d1d195209bc08a1d4b6b096698a634db10f6019af4b492fc381c6ba3e47cf841"},
		{"ability_wheel_ring.png", "75d708d1f05c64d6c4f9887c2dfcd117018dfb12300b988dc7582c28bdf00b0f"},
	};
	private static final int[] NO_TIMES = new int[SelectionWheelRing.MAX_PLACES];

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
		return new WheelRingArt.Ring(wheel[0], wheel[1], wheel[2], hovered, current, emptyPlaces,
				hovered >= 0 ? WheelRingStyle.HOVERED_GROWTH : 0, 0);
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

	/** At rest every sector is one plain body in its band where the pointer picks it, with air to the next one, no lines. */
	private static void verifySectorsAtRest() {
		for (int[] wheel : WHEELS) {
			for (float scale : new float[] {1.0F, 0.87F, 0.6F}) {
				WheelRingArt.Ring ring = ring(wheel, -1, -1, 0);
				int side = WheelRingArt.side(ring, scale);
				int[] art = WheelRingArt.paint(ring, NO_TIMES, scale);
				int[] sectors = new int[art.length];
				Set<Integer> drawn = new HashSet<>();
				String what = Arrays.toString(wheel) + " at " + scale;
				for (int i = 0; i < art.length; i++) {
					sectors[i] = -1;
					if (art[i] == 0) {
						continue;
					}
					double dx = i % side + 0.5 - side / 2;
					double dy = i / side + 0.5 - side / 2;
					double r = Math.hypot(dx, dy) / scale;
					sectors[i] = pointedAt(dx, dy, wheel, scale);
					drawn.add(sectors[i]);
					boolean outer = sectors[i] >= wheel[0];
					require(r >= (outer ? WheelRingStyle.OUTER_FROM : WheelRingStyle.INNER_FROM)
									&& r < (outer ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO)
									&& art[i] == (outer ? WheelRingStyle.OUTER_BODY : WheelRingStyle.INNER_BODY),
							what + ": a plain body in the band of the sector the pointer has there, at r " + r);
					for (int beside : new int[] {i - 1, i - side}) {
						require(beside < 0 || sectors[beside] < 0 || sectors[beside] == sectors[i], what + ": air between two sectors, at " + dx + "," + dy);
					}
				}
				require(drawn.size() == wheel[0] + wheel[1] + wheel[2] && !drawn.contains(-1), what + ": every sector is drawn: " + drawn.size());
			}
		}
		int half = WheelRingArt.side(ring(WHEELS[6], -1, -1, 0), 1) / 2;
		require(half - 1 == 116, "the wheel ends 116 from its centre: " + half);
	}

	/** Only the sector pointed at has a rim, one unbroken line round all of it; what is chosen is a shade warmer, an empty place fainter. */
	private static void verifySectorStates() {
		for (int[] wheel : WHEELS) {
			int count = wheel[0] + wheel[1] + wheel[2];
			for (int hovered = 0; hovered < count; hovered++) {
				int current = count > 1 ? (hovered + 1) % count : -1;
				WheelRingArt.Ring ring = ring(wheel, hovered, current, 0);
				int side = WheelRingArt.side(ring, 1);
				int[] art = WheelRingArt.paint(ring, NO_TIMES, 1);
				boolean outer = hovered >= wheel[0];
				int rim = outer ? WheelRingStyle.OUTER_HOVERED_RIM : WheelRingStyle.INNER_HOVERED_RIM;
				int body = outer ? WheelRingStyle.OUTER_HOVERED_BODY : WheelRingStyle.INNER_HOVERED_BODY;
				String what = Arrays.toString(wheel) + ", pointed at " + hovered;
				// a ring of one sector has an outer and an inner line
				require(pieces(art, side, rim) == (wheel[0] == 1 && hovered == 0 ? 2 : 1), what + ": the rim is unbroken");
				boolean warmer = current < 0;
				for (int y = 0; y < side; y++) {
					for (int x = 0; x < side; x++) {
						int here = art[y * side + x];
						if (here == rim || here == body) {
							require(pointedAt(x + 0.5 - side / 2, y + 0.5 - side / 2, wheel, 1) == hovered, what + ": the rim keeps to its sector");
							require(here == rim || !transparentNeighbour(art, side, x, y), what + ": the rim closes round the body");
						}
						warmer |= here == WheelRingStyle.CURRENT_BODY;
					}
				}
				require(warmer, what + ": what is chosen shows");
			}
		}
		int[] art = WheelRingArt.paint(ring(new int[] {7, 0, 11}, -1, -1, 0b100), NO_TIMES, 1);
		require(colours(art).equals(Set.of(0, WheelRingStyle.INNER_BODY, WheelRingStyle.OUTER_BODY, WheelRingStyle.EMPTY_BODY)),
				"an empty place is fainter and has no line");
		int tinted = 0xF010C0FF;
		art = WheelRingArt.paint(new WheelRingArt.Ring(6, 0, 0, 2, -1, 0, 2, tinted), NO_TIMES, 1);
		require(colours(art).contains(tinted) && !colours(art).contains(WheelRingStyle.INNER_HOVERED_RIM), "an add-on's colour is the rim's");
	}

	/** An entry's sector is bright over the share of its time still to run, from its left; the last three tenths in red. */
	private static void verifyTimeLeft() {
		for (float left : new float[] {1.0F, 0.75F, 0.5F, 0.3F, 0.1F, 0.0F}) {
			int[] times = NO_TIMES.clone();
			times[5] = WheelRingArt.timeSteps(left);
			WheelRingArt.Ring ring = ring(new int[] {7, 0, 11}, -1, -1, 0);
			int side = WheelRingArt.side(ring, 1);
			int[] art = WheelRingArt.paint(ring, times, 1);
			int bright = 0;
			int gone = 0;
			for (int c : art) {
				bright += c == (left <= 0.3F ? WheelRingStyle.TIME_LEFT_LOW_BODY : WheelRingStyle.TIME_LEFT_BODY) ? 1 : 0;
				gone += c == WheelRingStyle.TIME_GONE_BODY ? 1 : 0;
			}
			require(bright + gone > 1000 && Math.abs(bright / (double) (bright + gone) - left) < 0.03,
					"of " + left + " of the time " + bright + " of " + (bright + gone) + " pixels are bright, side " + side);
		}
		require(WheelRingArt.timeSteps(SelectionWheelRing.Entry.NO_TIME_LIMIT) == WheelRingArt.NO_TIME_LIMIT
				&& WheelRingArt.timeSteps(0.001F) == 1 && WheelRingArt.timeSteps(2) == WheelRingArt.TIME_STEPS, "whole steps, the last one kept");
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
		require(WheelPlacementRules.DIGIT_RADIUS == 90 && WheelPlacementRules.DISC_RADIUS == 71 && WheelPlacementRules.ICON_RADIUS == 75,
				"the classic ring keeps R773's radii");
		int[] widths = {5, 5, 5, 5, 5, 5, 5, 5};
		require(WheelPlacementRules.ring(8, widths, 9, true).equals(WheelPlacementRules.ring(8, widths, 9, true,
				WheelPlacementRules.ICON_RADIUS, WheelPlacementRules.DIGIT_RADIUS)), "the ring without a look is the classic one");
	}

	/** On every size the R775 wheel, with one ring or two, stays on the screen, off the skill bar and above the line over the hotbar. */
	private static void verifyPlacement() {
		int lineHeight = 9;
		int[] widths = {5, 5, 5, 5, 5, 5, 5, 5, 5, 5};
		List<WheelPlacementRules.Box> alone = WheelPlacementRules.ring(10, widths, lineHeight, true, WheelRingStyle.INNER_ICONS,
				WheelRingStyle.INNER_NUMBERS);
		List<WheelPlacementRules.Box> inHollow = WheelPlacementRules.ring(10, widths, lineHeight, true, WheelRingStyle.INNER_ICONS,
				WheelRingStyle.INNER_NUMBERS_IN_HOLLOW);
		List<WheelPlacementRules.Box> arc = WheelPlacementRules.extraRowR775(2, new int[] {5, 5}, lineHeight);
		int withNumbers = WheelRingRules.R775.discRadius();
		int withoutNumbers = (int) WheelRingStyle.OUTER_TO + WheelRingStyle.HOVERED_GROWTH;
		WheelPlacementRules.Box bar = new WheelPlacementRules.Box(4, 50, 121, 33);
		for (int[] screen : new int[][] { {640, 400}, {768, 480}, {480, 270}, {427, 240}, {320, 240}, {640, 360} }) {
			int foot = screen[1] - 64;
			for (int disc : new int[] {(int) WheelRingStyle.REACH, withNumbers, withoutNumbers}) {
				boolean single = disc == (int) WheelRingStyle.REACH;
				WheelPlacementRules.Placement placement = WheelPlacementRules.place(screen[0], screen[1], foot, List.of(bar),
						single ? alone : inHollow, single ? List.of() : arc, disc);
				WheelPlacementRules.Box bounds = placement.bounds();
				String what = "a wheel of " + disc + " on " + screen[0] + " x " + screen[1];
				require(bounds.x() >= 0 && bounds.y() >= 0 && bounds.right() <= screen[0] && bounds.bottom() <= foot,
						what + " stays on the screen, above the line: " + bounds);
				double dx = Math.max(Math.max(bar.x() - placement.centreX(), 0), placement.centreX() - bar.right());
				double dy = Math.max(Math.max(bar.y() - placement.centreY(), 0), placement.centreY() - bar.bottom());
				require(Math.hypot(dx, dy) >= disc * (double) placement.scale(), what + " keeps off the skill bar");
			}
		}
		WheelPlacementRules.Placement middle = WheelPlacementRules.place(640, 400, 336, List.of(bar), inHollow, List.of(), withNumbers);
		require(middle.centreX() == 320 && middle.centreY() == 200 && middle.scale() == 1.0F, "at 640 x 400 both rings stand in the middle, with their numbers");
		float numbers = WheelPlacementRules.place(480, 270, 206, List.of(bar), inHollow, List.of(), withNumbers).scale();
		float none = WheelPlacementRules.place(480, 270, 206, List.of(bar), inHollow, List.of(), withoutNumbers).scale();
		require(numbers < 0.8F && none > 0.85F && WheelPlacementRules.partScale(none) == 1.0F,
				"at 480 x 270 the outer numbers give way, so that the icons keep their size: " + numbers + ", " + none);
		int[] bare = {-1, -1, -1, -1, -1, -1};
		List<WheelPlacementRules.Box> bareClassic = WheelPlacementRules.ring(6, bare, lineHeight, true);
		require(WheelPlacementRules.place(480, 270, List.of(bar), bareClassic, List.of()).equals(
						WheelPlacementRules.place(480, 270, 270, List.of(bar), bareClassic, List.of(), WheelPlacementRules.DISC_RADIUS)),
				"the wheel placed without a look is ROTP's");
	}

	/** The R775 look unless the classic one is chosen or a skin draws its own wheel; ROTP's ring kept for the classic look. */
	private static void verifyWheelDrawsBothLooks() throws IOException {
		String wheel = compact(source("client/ui/AbilitySelectionWheel.java"));
		require(wheel.contains("protectedbooleansteelLook(){return!UiLook.classic()&&DEFAULT_TEXTURE.equals(texture);}"),
				"the wheel takes the chosen look, and a skin's own wheel texture keeps ROTP's ring");
		require(wheel.contains("if(steel){renderSteelWheel(guiGraphics,sectors,selectable,extraRow!=null?extraRow.row():null,partialTick);}"
						+ "else{renderClassicRing(guiGraphics,sectors,selectable,x,y,width,height,textColor,partialTick,tooltipObstacles);"
						+ "if(extraRow!=null){renderExtraRow(guiGraphics,extraRow.row(),textColor,tooltipObstacles);}"
						+ "if(secondRing!=null){renderSecondRing(guiGraphics,secondRing.ring(),ringColor,tooltipObstacles);}}"),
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
		String steel = wheel.substring(wheel.indexOf("privatevoidrenderSteelWheel("), wheel.indexOf("protectedbooleansteelLook()"));
		require(steel.contains("WheelRingTexture.render(guiGraphics.pose(),minecraft,centreX,centreY,") && !steel.contains("blitRadial")
						&& steel.contains("CoolingIcon.draw(guiGraphics,x,y,cooldown,()->icon.drawAt(x,y));"),
				"the R775 wheel is painted, its icons show their cooldown");
		require(steel.contains("booleanlocked=!selectable[slot.index];")
						&& steel.contains("inttint=locked?PowerHudControlsElement.LOCKED_ICON_TINT:PowerHudControlsElement.abilityColor(BlitFloat.NO_TINT,ability);")
						&& steel.contains("if(locked){SkillSpritepadlock=SkillSprite.PADLOCK;"),
				"a locked ability has its padlock and tint");
		require(steel.contains("if(outerNumbers){") && steel.contains("if(outerNumbers&&entry.number()!=")
						&& wheel.contains("outerNumbers=!steel||placement.scale()==1.0F;"),
				"the outer numbers are drawn where they have room");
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

	private static boolean transparentNeighbour(int[] art, int side, int x, int y) {
		return x == 0 || y == 0 || x == side - 1 || y == side - 1 || art[y * side + x - 1] == 0 || art[y * side + x + 1] == 0
				|| art[(y - 1) * side + x] == 0 || art[(y + 1) * side + x] == 0;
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
