package rotp.core.client.ui.hud_layout;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;
import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.AttackIndicatorStatus;
import rotp.core.client.ui.hud_power.BarReadout;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
import rotp.core.client.ui.hud_power.ResolveLevelStrip;
import rotp.core.client.ui.hud_power.ResolvePips;
import rotp.core.client.ui.hud_power.SkillBarWarnings;
import rotp.core.client.ui.hud_power.StandRangeLayout;
import rotp.core.client.ui.utils.CjkWrap;
import rotp.core.config.client.StandToggle;

/**
 * The core's default HUD layout: every core element in its sample state at its largest box, at the owner's 640x400 and the
 * six sizes of the design's call 7, over every power, Stand, Resolve layout, attack indicator, arm, effect and boss bar
 * count, offhand, status column height, air and XP slot holder. No two shown elements share a pixel, none covers a vanilla
 * box, none leaves the screen, except the pairs allowed below with their reason and case. Vanilla's boss bars never move,
 * and what they would lie on goes under them. Also: each default box is clear of the vanilla boxes on a quiet screen, an
 * element that comes and goes in seconds never moves one that stays, and the Resolve box holds what the bar draws. The
 * classic look's boxes keep the same rules over fewer cases (classicLookKeepsTheContract). On the owner's screen and on a
 * 1080p one (480x270) both looks hold the core's elements with the add-ons' in the top band, everything a player can have at
 * once (ownerScreensHoldEverything); in every scene the top band stays above the crosshair. At 480x270 an element may lie on
 * another only where the screen has no room for it, which each such scene proves (noRoom). Known limits, which the packer
 * does not keep off: the chat, the tab list and the scoreboard's sidebar (sidebarCovers measures a full one); and the
 * classic look's warnings, which run on past the bar's column (skillBarWidth). Writes
 * build/reports/hud-layout/defaults.tsv and owner-640.tsv for review.
 */
public final class HudLayoutContractSmokeTest {
	enum Power { NONE, HAMON, VAMPIRE, ZOMBIE, PILLAR_MAN }

	/** Vanilla's final column heights: one row of hearts; two rows and armour; riding (three rows of mount hearts). */
	enum Status {
		DEFAULT(49, 49, false), HEARTS_AND_ARMOUR(69, 49, false), MOUNT(49, 69, true);

		final int left;
		final int right;
		final boolean jumpable;

		Status(int left, int right, boolean jumpable) {
			this.left = left;
			this.right = right;
			this.jumpable = jumpable;
		}
	}

	enum Xp { NONE, VIRUS, SOUL }

	/**
	 * A boss bar at (W/2 - 91, y) as it is drawn: from its name's top, y - 9, down to y + {@code bottom}, from W/2 +
	 * {@code left} to W/2 + {@code right}, the next one {@code increment} below. Vanilla's, and two that mods draw themselves,
	 * their textures' ink measured: Cataclysm's at its widest and lowest and the Wither's of Factory's Bosses.
	 */
	enum BossBar {
		VANILLA(-91, 91, 5, 19), CATACLYSM(-98, 98, 21, 25), WITHER(-91, 99, 44, 46);

		final int left;
		final int right;
		final int bottom;
		final int increment;

		BossBar(int left, int right, int bottom, int increment) {
			this.left = left;
			this.right = right;
			this.bottom = bottom;
			this.increment = increment;
		}
	}

	/** Boss fights by their number in a {@link Scenario}: none to three of vanilla's bars, then those with a mod's own. */
	private static final List<List<BossBar>> FIGHTS = List.of(List.of(), List.of(BossBar.VANILLA),
			List.of(BossBar.VANILLA, BossBar.VANILLA), List.of(BossBar.VANILLA, BossBar.VANILLA, BossBar.VANILLA),
			List.of(BossBar.CATACLYSM), List.of(BossBar.WITHER), List.of(BossBar.CATACLYSM, BossBar.WITHER),
			List.of(BossBar.CATACLYSM, BossBar.VANILLA), List.of(BossBar.WITHER, BossBar.VANILLA));
	private static final int VANILLA_FIGHTS = 3;

	record Scenario(int width, int height, Power power, boolean stand, boolean pips, AttackIndicatorStatus indicator,
			boolean rightArm, int beneficial, int harmful, int bossBars, boolean offhand, Status status, boolean underwater, Xp xp) {
		boolean anyPower() {
			return power != Power.NONE || stand;
		}

		/** The right column's height before the Stand's oxygen reserve: the air row under water. */
		int vanillaRight() {
			return status.right + (underwater ? 10 : 0);
		}

		boolean reserve() {
			return stand && underwater;
		}

		boolean ownBars() {
			return bossBars > VANILLA_FIGHTS;
		}

		String fight() {
			return ownBars() ? FIGHTS.get(bossBars).toString() : "" + bossBars;
		}

		@Override
		public String toString() {
			return width + "x" + height + " " + power + (stand ? "+stand" : "") + (pips ? " pips" : " strip") + " " + indicator
					+ (rightArm ? " right-arm" : " left-arm") + " effects " + beneficial + "+" + harmful + " boss " + fight()
					+ (offhand ? " offhand" : "") + " " + status + (underwater ? " underwater" : "") + " xp " + xp
					+ (classic ? " classic" : "") + context;
		}
	}

	private static final int[][] EFFECTS = {{0, 0}, {3, 2}, {8, 0}};
	private static final int[] BOSS_BARS = {0, 1, 2, 3};
	private static final int SKILL_BAR_WIDTH = 201;
	/** Soft and Wet's: a key and its seven skills. */
	private static final int SOFT_AND_WET_BAR_WIDTH = 17 + 7 * PowerHudControlsElement.SLOT_WIDTH + 2;
	/** The general contract's skill bar: the attack and ability key rows ({@link #skillBarHeight}). */
	private static final int SKILL_BAR_ROWS = 2;
	private static final int NOTICE_LINES = 4;

	private static final String HOTBAR = "minecraft:hotbar";
	private static final String HOTBAR_INDICATOR = "minecraft:hotbar_attack_indicator";
	private static final String OFFHAND = "minecraft:offhand";
	private static final String CROSSHAIR = "minecraft:crosshair";
	private static final String CROSSHAIR_INDICATOR = "minecraft:crosshair_attack_indicator";
	private static final String EFFECTS_ROWS = "minecraft:effects";
	private static final String BOSS_BAR_ROWS = "minecraft:boss_bars";
	private static final String ACTION_BAR = "minecraft:action_bar";
	private static final String STATUS_LEFT = "minecraft:status_left";
	private static final String STATUS_RIGHT = "minecraft:status_right";
	private static final String XP_BAR = "minecraft:experience_bar";
	/** Spin's progress rows (gallop, calibration, Detour), which come and go: the owner's screen pass hangs them in. */
	private static final String SPIN_PROGRESS = "rotp_spin:progress";
	private static final String HEAT_METER = "rotp_sw:shooting_heat";
	private static final String EPITAPH_NOTICE = "rotp_kingcrimson:epitaph_notice";
	private static final String EPITAPH_COUNTDOWN = "rotp_kingcrimson:epitaph_countdown";
	private static final String EXCHANGE_HINT = "rotp_rokakaka:exchange_hint";
	private static final String PAIRING_BAR = "rotp_rokakaka:pairing_bar";
	private static final Set<String> TRANSIENT = Set.of(CoreHudLayout.STAND_TOGGLES, CoreHudLayout.NOTIFICATIONS,
			CoreHudLayout.HAMON_TRAINING, CoreHudLayout.HAMON_EXERCISE_DONE, SPIN_PROGRESS, EPITAPH_NOTICE, EPITAPH_COUNTDOWN,
			EXCHANGE_HINT, PAIRING_BAR);
	private static final Set<String> MESSAGE_LINES = Set.of(CoreHudLayout.SUNSET_CLOCK, CoreHudLayout.HAMON_EXERCISE_DONE);
	/** TWOH's overtime bars as the migration registers them: boss-bar rows under vanilla's. */
	private static final String OVERTIME_BARS = "rotp_twoh:overtime_bars";
	/** An overlap allowed where {@code when} accepts it, for {@code reason}. */
	private record Allowance(String reason, When when) {}

	@FunctionalInterface
	private interface When {
		boolean test(Scenario scenario, Drawn a, Drawn b);
	}

	private static final Map<String, Allowance> ALLOWED = new HashMap<>();
	private static Scenario now;
	/** Whether {@link #coreSpecs} builds the classic look's boxes (UiLook.CLASSIC) instead of the R775 look's. */
	private static boolean classic;
	private static boolean rangeShown = true;
	private static boolean togglesShown = true;
	/** The bar numbers setting on (the default, "on change"): the stamina bar packs with its number's room. */
	private static boolean numbersShown = true;
	private static int overtimeRows;
	/**
	 * The skill bar as PowerHudControlsElement builds it: this many key rows over the bar's line, and, in the owner's screen
	 * pass, this many warnings ({@link #skillBarHeight}).
	 */
	private static int skillBarRows = SKILL_BAR_ROWS;
	private static int warningLines;
	/** What the owner's screen pass adds to a scenario's name. */
	private static String context = "";
	private static int distanceWidth;
	private static int strengthWidth;
	private static int percentageWidth;
	private static int readoutWidth;
	private static int sunsetWidth;
	private static int noticeWidth;
	private static int statWidth;
	private static int doneWidth;
	private static final List<String> LANGUAGES = List.of("en_us", "zh_cn", "zh_tw", "ja_jp", "ko_kr", "fr_fr", "de_de", "es_es",
			"ru_ru", "uk_ua");
	/** What the core's abilities can warn of (LifeformBudgets, LifeformWarnings, Crazy Diamond's repair), by the language. */
	private static final List<List<String>> WARNINGS = new ArrayList<>();
	private static long checks;
	private static long failures;
	private static final Map<String, String> FIRST_FAILURES = new LinkedHashMap<>();
	private static final Map<String, Integer> FAILURE_COUNTS = new HashMap<>();

	private HudLayoutContractSmokeTest() {}

	public static void main(String[] args) throws IOException {
		measureTexts();
		allow();
		List<HudSpec> specs = coreSpecs();
		resolveBoxHoldsWhatItDraws();
		vanillaBossBarsNeverMove();
		columnGoesUnderTheBossBars();
		columnStandsStillAtTheSmallest();
		skillBarKeepsItsHeight();
		staminaNumberGoesUnderItsBar();
		List<String> report = new ArrayList<>();
		report.add("width\theight\tarm\tpower\tstand\tcase\tid\tdefault\tplaced\tshown");
		for (int[] size : HudLayoutMathSmokeTest.SIZES) {
			for (Power power : Power.values()) {
				for (boolean stand : new boolean[] {false, true}) {
					for (boolean pips : new boolean[] {false, true}) {
						for (AttackIndicatorStatus indicator : AttackIndicatorStatus.values()) {
							for (boolean rightArm : new boolean[] {true, false}) {
								for (int[] effects : EFFECTS) {
									for (int bossBars : BOSS_BARS) {
										for (boolean offhand : new boolean[] {false, true}) {
											for (Status status : Status.values()) {
												for (boolean underwater : new boolean[] {false, true}) {
													for (Xp xp : Xp.values()) {
														run(specs, new Scenario(size[0], size[1], power, stand, pips, indicator, rightArm,
																effects[0], effects[1], bossBars, offhand, status, underwater, xp));
													}
												}
											}
										}
									}
								}
							}
						}
					}
					for (boolean rightArm : new boolean[] {true, false}) {
						Scenario quiet = new Scenario(size[0], size[1], power, stand, true, AttackIndicatorStatus.OFF, rightArm,
								0, 0, 0, false, Status.DEFAULT, false, Xp.NONE);
						defaultsAreClearAtRest(specs, quiet);
						report(report, specs, quiet, "quiet");
						report(report, specs, new Scenario(size[0], size[1], power, stand, true, AttackIndicatorStatus.HOTBAR,
								rightArm, 3, 2, 1, true, Status.HEARTS_AND_ARMOUR, true, Xp.NONE), "busy");
					}
				}
			}
			witchHotbarFits(size[0], size[1]);
		}
		classicLookKeepsTheContract();
		List<String> owner = ownerScreensHoldEverything();
		Path out = Path.of("build", "reports", "hud-layout", "defaults.tsv");
		Files.createDirectories(out.getParent());
		Files.write(out, report, StandardCharsets.UTF_8);
		Files.write(out.resolveSibling("owner-640.tsv"), owner, StandardCharsets.UTF_8);
		if (failures > 0) {
			FIRST_FAILURES.forEach((key, scenario) -> System.out.println("FAIL " + key + " (" + FAILURE_COUNTS.get(key)
					+ " times, first at " + scenario + ")"));
			throw new AssertionError(failures + " layout contract failures in " + FIRST_FAILURES.size() + " kinds; see above");
		}
		System.out.println("HUD layout contract smoke test passed (" + checks + " checks); wrote " + out);
	}

	/**
	 * The classic look's boxes (the official port's places) under the same rules, at every size, power, Stand, Resolve
	 * layout and boss bar count, with no effect icons and with a full row of them, each arm, and the busiest status column;
	 * with the soul timer too, which has no classic variant and is drawn in both looks.
	 */
	private static void classicLookKeepsTheContract() {
		classic = true;
		List<HudSpec> specs = coreSpecs();
		for (int[] size : HudLayoutMathSmokeTest.SIZES) {
			for (Power power : Power.values()) {
				for (boolean stand : new boolean[] {false, true}) {
					for (boolean pips : new boolean[] {false, true}) {
						for (int[] effects : EFFECTS) {
							for (int bossBars : BOSS_BARS) {
								for (boolean rightArm : new boolean[] {true, false}) {
									for (Xp xp : new Xp[] {Xp.NONE, Xp.SOUL}) {
										run(specs, new Scenario(size[0], size[1], power, stand, pips, AttackIndicatorStatus.CROSSHAIR, rightArm,
												effects[0], effects[1], bossBars, true, Status.HEARTS_AND_ARMOUR, true, xp));
									}
								}
							}
						}
					}
				}
			}
		}
		classic = false;
	}

	// the owner's screen: 640x400 (GUI 5, which the forced unicode font raises to 6), in both looks, the core's elements with
	// the add-ons' elements of the top band at their default boxes, everything a player can have at once; the same at 480x270
	// (a 1080p screen's automatic GUI scale)

	/**
	 * One Stand: a plain one, one whose add-on hangs its own element in the top-left column, or one with its own near the
	 * crosshair or over the action bar; ROKAKAKA: a plain one whose user a Rokakaka turns to stone, WALL_EYES: in a pairing.
	 */
	enum OwnerStand {
		NONE, PLAIN, TWOH, CHOCOLATE_DISCO, TOMB_OF_THE_BOOM, TUBULAR_BELLS, TUSK, SOFT_AND_WET, KING_CRIMSON, SEX_PISTOLS, ROKAKAKA,
		WALL_EYES;

		/** Whether an ability of it may give the skill bar warnings: Crazy Diamond's, Gold Experience's, King Crimson's do. */
		boolean warns() {
			return this == PLAIN || this == KING_CRIMSON;
		}
	}

	/** An add-on's player power instead of one of the core's four, with its own bar in the top-left column. */
	enum AddonPower { NONE, SPIN, ULTIMATE_LIFEFORM, SPEEDWAGON }

	private static final int[][] OWNER_EFFECTS = {{0, 0}, {1, 0}, {3, 2}, {6, 0}, {8, 0}, {8, 8}};
	private static final String LEDGER = "rotp_sugarmountain:sunset_ledger";
	/** The height of the one size where an element may find no room ({@link #noRoom}). */
	private static final int SMALL_SCREEN = 270;
	/**
	 * TWOH's widest overtime title in each language it ships, a Dark Dimension row with a five-digit cost: en_us's, which
	 * every language TWOH does not ship shows, and zh_cn's (zh_tw's is as wide).
	 */
	private static final String[][] OVERTIME_TITLES = {
			{"en_us", "Dark Dimension \u00b7 12,345/s now \u00d70.1 \u00b7 120s left"},
			{"zh_cn", "\u9ed1\u6697\u7ef4\u5ea6\u8d85\u65f6 \u00b7 \u6bcf\u79d2 12,345 \u00d70.1 \u00b7 \u5269 120 \u79d2"}};
	private static final String HOLE_HINT = "rotp_t:hole_hint";
	/** Tusk's longest hole hint in each language it ships, its keys at their defaults (zh_tw's is as wide as zh_cn's). */
	private static final String[][] HOLE_HINTS = {
			{"en_us", "Torso: WASD to move, Space to emerge fully, Left Control to return to the arm, use the skill to switch "
					+ "holes, F5 to change view"},
			{"zh_cn", "\u4e0a\u8eab\u63a2\u51fa\uff1aWASD \u79fb\u52a8\uff0cSpace \u5b8c\u5168\u7a7f\u51fa\uff0c"
					+ "Left Control \u8fd4\u56de\u53f3\u624b\uff0c\u6280\u80fd\u5207\u6362\u5f39\u5b54\uff0cF5 \u5207\u6362\u89c6\u89d2"}};
	private static OwnerStand ownerStand = OwnerStand.NONE;
	private static AddonPower addonPower = AddonPower.NONE;
	private static int progressRows;
	private static boolean hostEye;
	private static boolean ledger;
	private static String overtimeTitle = OVERTIME_TITLES[0][1];
	private static String holeHint = HOLE_HINTS[0][1];

	/**
	 * At 640x400 in both looks: each Stand with each player power (one at a time), Spin's progress rows, the Stand's range
	 * and toggles, no boss bar to three and 0 to 2 of TWOH's overtime rows with their titles in each language TWOH ships
	 * (Tusk's hole hint in each of its own),
	 * the effect icons from none to two full rows, the Killer Queen eye and the Sugar Mountain ledger, the bar numbers on
	 * and off, the skill bar at its real size (TWOH's three key rows, two for the others, the bar's line) with no warning to
	 * two. The same scenes at 480x270. Returns the placed boxes of the review frames' scenes.
	 */
	private static List<String> ownerScreensHoldEverything() {
		long before = checks;
		List<String> report = new ArrayList<>();
		report.add("look\tid\tdefault\tplaced");
		int scenes = ownerScenes(640, 400, false);
		int small = ownerScenes(480, SMALL_SCREEN, false);
		int own = ownerScenes(640, 400, true) + ownerScenes(640, 360, true) + ownerScenes(480, SMALL_SCREEN, true);
		for (boolean look : new boolean[] {false, true}) {
			classic = look;
			List<HudSpec> specs = new ArrayList<>(coreSpecs());
			specs.addAll(addonSpecs(look));
			// the review frames' scenes: a TWOH user with Spin, gallop and calibration, the range and the toggles, a boss bar,
			// three good and two bad effects; the same with eight good effects, the ledger and TWOH's two overtime rows with
			// the widest title; and with three boss bars, the two rows and the Killer Queen eye
			String name = look ? "classic" : "new";
			review(report, name, specs, 1, 0, 3, 2, false, false);
			review(report, name + "-overtime", specs, 1, 2, 8, 0, true, false);
			review(report, name + "-bars3", specs, 3, 2, 3, 2, false, true);
			sidebarCovers(specs);
		}
		classic = false;
		ownerStand = OwnerStand.NONE;
		addonPower = AddonPower.NONE;
		progressRows = 0;
		rangeShown = true;
		togglesShown = true;
		overtimeRows = 0;
		hostEye = false;
		ledger = false;
		numbersShown = true;
		skillBarRows = SKILL_BAR_ROWS;
		warningLines = 0;
		context = "";
		System.out.println("Owner's screen 640x400: " + scenes + " scenes in both looks, and " + small + " at 480x270; "
				+ own + " with bosses whose bars mods draw, at both and 640x360; " + (checks - before) + " checks");
		NO_ROOM.forEach((what, limit) -> {
			System.out.println(what + " in " + limit.scenes() + " scenes, " + limit.deepestPx() + " px deep at the most");
			Limit known = KNOWN_NO_ROOM.getOrDefault(what, new Limit(0, 0));
			if (limit.scenes() > known.scenes()) {
				fail(what + " in more than the known " + known.scenes() + " scenes", limit.scenes() + " scenes");
			}
			if (limit.deepestPx() > known.deepestPx()) {
				fail(what + " deeper than the known " + known.deepestPx() + " px", limit.deepestPx() + " px");
			}
		});
		return report;
	}

	/**
	 * What a server's sidebar at its fullest, 15 lines (Gui.displayScoreboardSidebar), covers at 640x400 of a Hamon user's HUD
	 * with a Stand, two rows of effect icons and three boss bars: the last 7 px of the Stand's own effect icons, and the
	 * Sugar Mountain ledger, which the icons push down into it. Nothing else.
	 */
	private static void sidebarCovers(List<HudSpec> specs) {
		int bottom = 400 / 2 + 15 * 9 / 3;
		HudBox sidebar = HudBox.ofEdges(640 - 3 - width("Diamonds mined: 1234") - 2, bottom - 15 * 9 - 10, 640 - 1, bottom);
		ownerStand = OwnerStand.PLAIN;
		warningLines = 2;
		now = new Scenario(640, 400, Power.HAMON, true, true, AttackIndicatorStatus.CROSSHAIR, true, 8, 8, VANILLA_FIGHTS, true,
				Status.HEARTS_AND_ARMOUR, false, Xp.NONE);
		HudFrameState frame = frame(now);
		for (boolean withLedger : new boolean[] {false, true}) {
			ledger = withLedger;
			Map<String, Integer> covered = new TreeMap<>();
			placed(specs, frame, HudPacker.pack(frame, specs, HudSpec::visible, id -> false)).forEach((id, box) -> {
				if (box.overlaps(sidebar)) {
					covered.put(id, depth(box, sidebar));
				}
			});
			check(covered.equals(withLedger ? Map.of(CoreHudLayout.STAND_EFFECTS, 7, LEDGER, 17) : Map.of(CoreHudLayout.STAND_EFFECTS, 7)),
					"what a full sidebar " + sidebar + " covers, by px: " + covered + (classic ? " in the classic look" : ""));
		}
	}

	/** One review scene of the owner's screen at 640x400, its boxes into {@code report}. */
	private static void review(List<String> report, String name, List<HudSpec> specs, int bars, int overtime, int good,
			int bad, boolean withLedger, boolean eye) {
		ownerStand = OwnerStand.TWOH;
		addonPower = AddonPower.SPIN;
		progressRows = 2;
		rangeShown = true;
		togglesShown = true;
		overtimeRows = overtime;
		hostEye = eye;
		ledger = withLedger;
		numbersShown = true;
		skillBarRows = 3;
		warningLines = 0;
		now = new Scenario(640, 400, Power.NONE, true, true, AttackIndicatorStatus.CROSSHAIR, true, good, bad, bars, true,
				Status.HEARTS_AND_ARMOUR, false, Xp.NONE);
		HudFrameState frame = frame(now);
		HudPacker.Result packed = HudPacker.pack(frame, specs, HudSpec::visible, id -> false);
		Map<String, HudBox> placed = placed(specs, frame, packed);
		for (HudSpec spec : specs) {
			if (placed.containsKey(spec.id())) {
				report.add(name + "\t" + spec.id() + "\t" + text(spec.box(frame)) + "\t" + text(placed.get(spec.id())));
			}
		}
		report.add(name + "\t" + BOSS_BAR_ROWS + "\t" + text(frame.ref(HudRef.BOSS_BARS)) + "\t" + text(frame.ref(HudRef.BOSS_BARS)));
		report.add(name + "\t" + EFFECTS_ROWS + "\t" + text(frame.ref(HudRef.EFFECTS)) + "\t" + text(frame.ref(HudRef.EFFECTS)));
	}

	/**
	 * The owner pass's scenes at one size, in both looks: under vanilla's boss bars, or under those with a mod's own
	 * ({@code ownBars}), then with the bar numbers on and the skill bar at its highest.
	 */
	private static int ownerScenes(int width, int height, boolean ownBars) {
		int scenes = 0;
		for (boolean look : new boolean[] {false, true}) {
			classic = look;
			List<HudSpec> specs = new ArrayList<>(coreSpecs());
			specs.addAll(addonSpecs(look));
			for (OwnerStand stand : OwnerStand.values()) {
				if (look && stand == OwnerStand.TUSK) {
					continue;
				}
				for (Power power : Power.values()) {
					for (AddonPower addon : AddonPower.values()) {
						if (power != Power.NONE && addon != AddonPower.NONE) {
							continue;
						}
						for (int rows = 0; rows <= (addon == AddonPower.SPIN ? 3 : 0); rows++) {
							for (int column = 0; column < (stand == OwnerStand.NONE ? 1 : 4); column++) {
								for (int bars = ownBars ? VANILLA_FIGHTS + 1 : 0; bars < (ownBars ? FIGHTS.size() : VANILLA_FIGHTS + 1); bars++) {
									for (int overtime = 0; overtime <= (stand == OwnerStand.TWOH ? 2 : 0); overtime++) {
										for (String[] title : stand == OwnerStand.TUSK ? HOLE_HINTS
												: overtime == 0 ? new String[][] {OVERTIME_TITLES[0]} : OVERTIME_TITLES) {
											for (int[] effects : OWNER_EFFECTS) {
												for (int extras = 0; extras < 4; extras++) {
													for (boolean numbers : look || ownBars || stand.compareTo(OwnerStand.SOFT_AND_WET) >= 0
															? new boolean[] {true} : new boolean[] {true, false}) {
														for (int warnings = ownBars && stand.warns() ? 2 : 0; warnings <= (stand.warns() ? 2 : 0); warnings++) {
															ownerStand = stand;
															addonPower = addon;
															progressRows = rows;
															rangeShown = (column & 1) != 0;
															togglesShown = (column & 2) != 0;
															overtimeRows = overtime;
															overtimeTitle = title[1];
															holeHint = title[1];
															hostEye = (extras & 1) != 0;
															ledger = (extras & 2) != 0;
															numbersShown = numbers;
															// TWOH's three key rows as LIVE-A shows them (the mouse buttons and its own key), two for the others
															skillBarRows = stand == OwnerStand.TWOH ? 3 : 2;
															warningLines = warnings;
															context = " " + stand + " " + addon + " rows " + rows + (rangeShown ? " range" : "")
																	+ (togglesShown ? " toggles" : "") + " overtime " + overtime
																	+ (overtime > 0 || stand == OwnerStand.TUSK ? " " + title[0] : "") + (hostEye ? " eye" : "")
																	+ (ledger ? " ledger" : "") + (numbers ? "" : " numbers-off")
																	+ " skill bar " + skillBarHeight(width);
															run(specs, new Scenario(width, height, power, stand != OwnerStand.NONE, true,
																	AttackIndicatorStatus.CROSSHAIR, true, effects[0], effects[1], bars, true,
																	Status.HEARTS_AND_ARMOUR, false, Xp.NONE));
															scenes++;
														}
													}
												}
											}
										}
									}
								}
							}
						}
					}
				}
			}
		}
		overtimeTitle = OVERTIME_TITLES[0][1];
		holeHint = HOLE_HINTS[0][1];
		return scenes;
	}

	/**
	 * TuskHudLayout.hintPlace in the R775 look on a screen under 1290 wide: lines centred between the bars' column and three of
	 * the Stand's effect icons (the screen's edge where that is under 120 wide), 4 from both, 2 under the row of every toggle,
	 * itself a pixel under the boss bars and the effect icons it would lie on; right of the crosshair's area by 4 where they
	 * would reach down to it.
	 */
	private static HudBox holeHint(HudFrame frame) {
		HudBox row = CoreHudLayout.standToggles(StandToggle.values().length);
		for (HudRef above : new HudRef[] {HudRef.BOSS_BARS, HudRef.EFFECTS, HudRef.BOSS_BARS}) {
			if (row.overlaps(frame.ref(above))) {
				row = row.at(row.x(), frame.ref(above).bottom() + 1);
			}
		}
		int left = CoreHudLayout.SKILL_BAR_X + CoreHudLayout.SKILL_BAR_BAND + 4;
		int icons = CoreHudLayout.standEffects(frame.width(), 3, 0, false).x();
		int right = (icons - 4 - left < 120 ? frame.width() : icons) - 4;
		int[] points = holeHint.codePoints().toArray();
		int lines = 0;
		int widest = 0;
		for (int[] line : CjkWrap.lines(points, i -> glyph(points[i]), right - left)) {
			lines++;
			widest = Math.max(widest, Arrays.stream(points, line[0], line[1]).map(HudLayoutContractSmokeTest::glyph).sum());
		}
		HudBox box = new HudBox((left + right) / 2 - widest / 2, row.bottom() + 2, widest, lines * 9);
		int beside = frame.width() / 2 + 16 + 4;
		return box.bottom() > frame.height() / 2 - 16 && box.x() < beside && beside + widest <= frame.width() ? box.at(beside, box.y()) : box;
	}

	/**
	 * The add-ons' elements of the top band as they register them (each add-on's own test pins its box), their texts the
	 * wider of en_us and zh_cn at 6 px an ASCII glyph and 9 a CJK one: Spin's bar with its number's room (rotp_spin:energy)
	 * and its progress rows (rotp_spin:progress), the Ultimate Lifeform's and Speedwagon's bars, TWOH's soul row and
	 * overtime rows, the text lines Chocolate Disco, Tomb of the Boom and Tubular Bells hang at (251, 28), the Killer Queen
	 * eye under the boss bars, Tusk's hole hint and the Sugar Mountain ledger on the effect icons' first row.
	 */
	private static List<HudSpec> addonSpecs(boolean look) {
		List<HudSpec> specs = new ArrayList<>();
		// SpinEnergyBar: 92 x 10 at (81, 28), the number 4 right of it and 1 down, as wide as "1000/1000"
		specs.add(addon("rotp_spin:energy", HudStack.TOP_LEFT, HudTier.PERSISTENT, frame -> {
			HudBox bar = new HudBox(81, 28, 92, 10);
			return numbersShown ? bar.union(new HudBox(81 + 92 + 4, 29, readoutWidth, 9)) : bar;
		}, () -> addonPower == AddonPower.SPIN));
		// SpinEnergyBar.progressBox: rows of a name over a 5 px bar, 17 apart
		specs.add(HudSpec.builder(SPIN_PROGRESS, "rotp_spin").anchor(HudAnchor.TOP_LEFT).stack(HudStack.TOP_CENTRE, HudTier.TRANSIENT)
				.box(frame -> new HudBox(251, 28, 92, progressRows * 17 - 2))
				.visible(() -> addonPower == AddonPower.SPIN && progressRows > 0).build());
		// UltimateLifeformHud.place: the 1.16 bar at (81, 28) in the classic look, else in the core's energy row
		specs.add(addon("rotp_ul:energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				frame -> look ? new HudBox(81, 28, 210, 8) : new HudBox(CoreHudLayout.BAR_X, CoreHudLayout.ENERGY_Y, 160, 8),
				() -> addonPower == AddonPower.ULTIMATE_LIFEFORM));
		// SpeedwagonEnergyHud.box: "Speedwagon" and its number over a 92 x 7 bar; in the classic look the core's own bar
		specs.add(addon("rotp_sp:speedwagon_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				frame -> look ? new HudBox(CoreHudLayout.BAR_X + 8, CoreHudLayout.classicEnergyY(now.stand()),
						CoreHudLayout.CLASSIC_BAR_LENGTH, CoreHudLayout.CLASSIC_BAR_HEIGHT)
						: new HudBox(81, 28, Math.max(92, width("Speedwagon") + (numbersShown ? BarReadout.GAP + readoutWidth : 0)),
								9 + 2 + 7),
				() -> addonPower == AddonPower.SPEEDWAGON));
		// SoulHud: the soul glyph, a four-digit count, the corpse pips, the marks sign and the parts
		specs.add(addon("rotp_twoh:souls", HudStack.TOP_LEFT, HudTier.PERSISTENT, frame -> new HudBox(81, 28, 160, 9),
				() -> ownerStand == OwnerStand.TWOH));
		// OwBossBars.packedBox: the rows from 19 under vanilla's last bar, as wide as the widest title (OVERTIME_TITLES)
		specs.add(HudSpec.builder(OVERTIME_BARS, "rotp_twoh").anchor(HudAnchor.TOP_CENTRE).stack(HudStack.TOP_CENTRE, HudTier.INLINE)
				.bossBarRows().box(frame -> {
					HudBox vanilla = frame.ref(HudRef.BOSS_BARS);
					int firstY = vanilla.isEmpty() ? 12 : vanilla.bottom() + 14;
					int half = Math.max(91, (width(overtimeTitle) + 1) / 2);
					return HudBox.ofEdges(frame.width() / 2 - half, firstY - 9, frame.width() / 2 + half, firstY + 19 * (overtimeRows - 1) + 5);
				}).visible(() -> overtimeRows > 0).build());
		// DiscoHud's sample: "Ready to drop: Iron Nugget" the widest of four lines, 10 apart
		specs.add(addon("rotp_chocolatedisco:grid_status", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				frame -> new HudBox(251, 28, width("Ready to drop: Iron Nugget"), 39),
				() -> ownerStand == OwnerStand.CHOCOLATE_DISCO));
		// MagnetismHud: all six lines, "Magnetized: 12 (blood up to 3 stacks)" the widest
		specs.add(addon("rotp_tomboftheboom:magnetism", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				frame -> new HudBox(251, 28, width("Magnetized: 12 (blood up to 3 stacks)"), 59),
				() -> ownerStand == OwnerStand.TOMB_OF_THE_BOOM));
		// BellHud's sample: "Scent tag 260 s" the widest of three lines
		specs.add(addon("rotp_tubularbells:bell_status", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				frame -> new HudBox(251, 28, width("Scent tag 260 s"), 29),
				() -> ownerStand == OwnerStand.TUBULAR_BELLS));
		// BtdHudPlacement.eyeBox: 32 px at (W/2 - 16, 4), or right of every toggle's row by 4 where centred it would lie on
		// the row or within 4 of it, so the row coming and going moves it no more
		HudBox toggleRow = CoreHudLayout.standToggles(StandToggle.values().length, look);
		specs.add(HudSpec.builder("rotp_zkq:btd_host_eye", "rotp_zkq").anchor(HudAnchor.TOP_CENTRE)
				.stack(HudStack.TOP_CENTRE, HudTier.PERSISTENT).box(frame -> {
					int x = frame.width() / 2 - 16;
					return new HudBox(x < toggleRow.right() + 4 && x + 32 > toggleRow.x() - 4 ? toggleRow.right() + 4 : x, 4, 32, 32);
				})
				.visible(() -> hostEye).build());
		// the R775 look only: the classic look keeps the add-on's old place, one line centred at y 8 whatever it covers
		specs.add(HudSpec.builder(HOLE_HINT, "rotp_t").anchor(HudAnchor.TOP_CENTRE).stack(HudStack.TOP_CENTRE, HudTier.PERSISTENT)
				.box(HudLayoutContractSmokeTest::holeHint).visible(() -> ownerStand == OwnerStand.TUSK && !look).build());
		// ShootingHud: the heat meter with its mark left of the crosshair, the spin meter with its star right of it
		specs.add(HudSpec.builder(HEAT_METER, "rotp_sw").anchor(HudAnchor.leftOf(HudRef.CROSSHAIR))
				.stack(HudStack.CROSSHAIR_LEFT, HudTier.PERSISTENT)
				.box(frame -> new HudBox((frame.width() - 15) / 2 - 4 - 41 - 2 - 8, (frame.height() - 15) / 2 + 5 - 1, 8 + 2 + 41, 8))
				.visible(() -> ownerStand == OwnerStand.SOFT_AND_WET).build());
		specs.add(HudSpec.builder("rotp_sw:shooting_spin", "rotp_sw").anchor(HudAnchor.rightOf(HudRef.CROSSHAIR))
				.stack(HudStack.CROSSHAIR_RIGHT, HudTier.PERSISTENT)
				.box(frame -> new HudBox((frame.width() - 15) / 2 + 15 + 4, (frame.height() - 15) / 2 + 5, 41 + 2 + 5, 5))
				.visible(() -> ownerStand == OwnerStand.SOFT_AND_WET).build());
		// EpitaphNotice, and EpitaphClipCountdown under the attack indicator: an icon and "12.5 s"
		specs.add(HudSpec.builder(EPITAPH_NOTICE, "rotp_kingcrimson").anchor(HudAnchor.TOP_CENTRE)
				.stack(HudStack.TOP_CENTRE, HudTier.TRANSIENT).box(frame -> centred(frame, 12, width("Epitaph foresees you"), 9))
				.visible(() -> ownerStand == OwnerStand.KING_CRIMSON).build());
		specs.add(HudSpec.builder(EPITAPH_COUNTDOWN, "rotp_kingcrimson").anchor(HudAnchor.below(HudRef.CROSSHAIR))
				.stack(HudStack.CROSSHAIR_BELOW, HudTier.TRANSIENT)
				.box(frame -> centred(frame, frame.height() / 2 + 28, 12 + 3 + width("12.5 s"), 12))
				.visible(() -> ownerStand == OwnerStand.KING_CRIMSON).build());
		// SexPistolsHud: six chambers over the action bar with "Cylinder Open" beside them and five or six Pistols in one, in
		// rows of two over it; the selected Pistol's line at the top right
		specs.add(HudSpec.builder("rotp_sex_pistols:revolver_ammo", "rotp_sex_pistols").anchor(HudAnchor.above(HudRef.ACTION_BAR))
				.stack(HudStack.MESSAGES, HudTier.PERSISTENT).box(frame -> new HudBox((frame.width() - 106) / 2,
						frame.height() - 64 - 16 - 2 - 3 * 10, 106 + 4 + width("Cylinder Open"), 3 * 10 + 2 + 16))
				.visible(() -> ownerStand == OwnerStand.SEX_PISTOLS).build());
		specs.add(HudSpec.builder("rotp_sex_pistols:stand_status", "rotp_sex_pistols").anchor(HudAnchor.TOP_RIGHT)
				.stack(HudStack.TOP_RIGHT, HudTier.PERSISTENT).box(frame -> {
					int text = width("No. 6 | Friendly | Distance");
					return new HudBox(frame.width() - 8 - text - 3 - 16, 4, 16 + 3 + text, 16);
				}).visible(() -> ownerStand == OwnerStand.SEX_PISTOLS).build());
		// RokakakaHudSpecs: the hint's icon and line over the action bar, Wall Eyes' line over a bar under the crosshair
		specs.add(HudSpec.builder(EXCHANGE_HINT, "rotp_rokakaka").anchor(HudAnchor.above(HudRef.ACTION_BAR))
				.stack(HudStack.MESSAGES, HudTier.TRANSIENT).box(frame -> centred(frame, frame.ref(HudRef.ACTION_BAR).y() - 2 - 17,
						Math.min(220, 16 + 4 + width("Heart & vitals turned to stone")), 17))
				.visible(() -> ownerStand == OwnerStand.ROKAKAKA || ownerStand == OwnerStand.WALL_EYES).build());
		specs.add(HudSpec.builder(PAIRING_BAR, "rotp_rokakaka").anchor(HudAnchor.below(HudRef.CROSSHAIR))
				.stack(HudStack.CROSSHAIR_BELOW, HudTier.TRANSIENT)
				.box(frame -> centred(frame, frame.height() / 2 + 16, width("Wall Eyes resonance 2.0 s"), 16))
				.visible(() -> ownerStand == OwnerStand.WALL_EYES).build());
		// SunsetHud.bounds: right-aligned on the first effect row
		specs.add(HudSpec.builder(LEDGER, "rotp_sugarmountain").anchor(HudAnchor.TOP_RIGHT)
				.stack(HudStack.TOP_RIGHT, HudTier.PERSISTENT).box(HudLayoutContractSmokeTest::ledgerBox).visible(() -> ledger).build());
		return specs;
	}

	/** SunsetReadout.wrapWidth: one line, or two of about the same width where one would reach vanilla's boss bars. */
	private static HudBox ledgerBox(HudFrame frame) {
		boolean oneLine = width("Sunset in 05:20, unspent rewards 2") <= frame.width() / 2 - 96;
		int text = oneLine ? width("Sunset in 05:20, unspent rewards 2") : Math.max(width("Sunset in 05:20,"), width("unspent rewards 2"));
		return new HudBox(frame.width() - 1 - text, 1, text, oneLine ? 9 : 18);
	}

	private static HudBox centred(HudFrame frame, int y, int width, int height) {
		return new HudBox(frame.width() / 2 - width / 2, y, width, height);
	}

	private static HudSpec addon(String id, HudStack stack, HudTier tier, HudBoxSource box, BooleanSupplier visible) {
		return HudSpec.builder(id, id.substring(0, id.indexOf(':'))).anchor(HudAnchor.TOP_LEFT).stack(stack, tier).box(box)
				.visible(visible).build();
	}

	// sample texts: the widest of en_us and zh_cn, 6 px an ASCII glyph and 9 a CJK one

	private static void measureTexts() throws IOException {
		List<JsonObject> langs = List.of(lang("en_us"), lang("zh_cn"));
		for (JsonObject lang : langs) {
			distanceWidth = width("12.34 m");
			percentageWidth = width("99.99%");
			strengthWidth = Math.max(strengthWidth, width(format(lang, "jojo_ripples.overlay.stand_strength", "99.99%")));
			sunsetWidth = Math.max(sunsetWidth, width(format(lang, "jojo_ripples.clock.sunset_in", "12:34")));
			noticeWidth = Math.max(noticeWidth, Math.max(width(format(lang, "jojo_ripples.notification.stand_skill")),
					width(format(lang, "jojo_ripples.list.entry.no_newline", format(lang, "jojo_ripples.skill.barrage")))));
			for (String stat : new String[] {"breathing", "control", "strength"}) {
				statWidth = Math.max(statWidth, width(format(lang, "hamon.stat_lvl_increase",
						format(lang, "hamon.stat_lvl_increase." + stat), "12")));
			}
			doneWidth = Math.max(doneWidth, Math.max(width(format(lang, "hamon.exercise.all.count.message.4", "4", "4")),
					Math.max(width(format(lang, "hamon.exercise.all.count.message2.3", "2")),
							width(format(lang, "hamon.exercise.all.count.message2.4", "1")))));
			// the stamina number at its widest for the most stamina, 1000 (BarReadout.width), or its resolve mode word
			readoutWidth = Math.max(readoutWidth, Math.max(width("1000/1000"), width(format(lang, "ripples_hud.bar_readout.infinite"))));
		}
		for (String language : LANGUAGES) {
			JsonObject lang = lang(language);
			String name = format(lang, "jojo_ripples.skill.barrage");
			String refusal = "jojo.message.action_condition.";
			WARNINGS.add(List.of(format(lang, refusal + "ge_points_above_cap", name, "90", "12"),
					format(lang, refusal + "ge_points_over", "14", "12"), format(lang, refusal + "ge_points_boss_empty"),
					format(lang, refusal + "ge_points_insufficient", name, "12", "11"),
					format(lang, refusal + "ge_lifeform_humanoid", name), format(lang, refusal + "ge_gene_boss"),
					format(lang, refusal + "ge_gene_needs_resolve"), format(lang, "jojo.crazy_diamond_fix.warning", name)));
		}
		check(strengthWidth > 0 && sunsetWidth > 0 && noticeWidth > 0 && statWidth > 0 && doneWidth > 0, "sample texts found");
		check(readoutWidth == CoreHudLayout.READOUT_ROOM, "the stamina number's room is CoreHudLayout's: " + readoutWidth);
	}

	private static JsonObject lang(String name) throws IOException {
		try (Reader reader = Files.newBufferedReader(Path.of("src/main/resources/assets/jojo_ripples/lang", name + ".json"),
				StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		}
	}

	private static String format(JsonObject lang, String key, String... args) {
		check(lang.has(key), "lang key " + key);
		String text = lang.get(key).getAsString();
		for (String arg : args) {
			int at = text.indexOf("%s");
			if (at >= 0) {
				text = text.substring(0, at) + arg + text.substring(at + 2);
			}
		}
		return text.replace("%%", "%");
	}

	/**
	 * The advance of a glyph of vanilla's font: how many lines the game breaks a sentence into, which 6 px a glyph overrates.
	 * Of the Cyrillic letters only those wider than 6 are told apart.
	 */
	private static int glyph(int codePoint) {
		if (codePoint >= 0x2E80) {
			return 9;
		}
		return "!',.:;i|".indexOf(codePoint) >= 0 ? 2 : "`l".indexOf(codePoint) >= 0 ? 3 : " \"()*I[]t{}".indexOf(codePoint) >= 0 ? 4
				: "<>fk".indexOf(codePoint) >= 0 ? 5 : "@~\u0414\u0434\u0449\u044b".indexOf(codePoint) >= 0 ? 7
				: "\u0428\u044e".indexOf(codePoint) >= 0 ? 8 : codePoint == 0x2014 ? 9 : 6;
	}

	private static int width(String text) {
		int width = 0;
		for (int i = 0; i < text.length(); ) {
			int codePoint = text.codePointAt(i);
			width += codePoint >= 0x2E80 ? 9 : 6;
			i += Character.charCount(codePoint);
		}
		return width;
	}

	// the core's elements, as CoreHudSpecs, PowerHud and HudElement register them, in sample state

	private static List<HudSpec> coreSpecs() {
		int toggles = StandToggle.values().length;
		BooleanSupplier anyPower = () -> now.anyPower();
		BooleanSupplier stand = () -> now.stand();
		BooleanSupplier hamon = () -> now.power() == Power.HAMON;
		List<HudSpec> specs = new ArrayList<>();
		boolean look = classic;
		specs.add(CoreHudLayout.template(CoreHudLayout.SKILL_BAR)
				.box(frame -> CoreHudLayout.skillBar(skillBarWidth(frame.width()), skillBarHeight(frame.width()), look))
				.reserved(frame -> CoreHudLayout.skillBarReserved(skillBarHeight(frame.width()), look)).visible(anyPower).build());
		specs.add(spec(CoreHudLayout.POWER_ICON, frame -> CoreHudLayout.powerIcon(), anyPower));
		// the classic look draws only the official pips (PowerHud.Resolve.pipsLayout)
		specs.add(spec(CoreHudLayout.RESOLVE, frame -> CoreHudLayout.resolve(look || now.pips(), look), stand));
		// the R775 look's stamina bar packs with its number's room beside it (PowerHud.Stamina.occupiedBox) or under it
		// (compactBox); the classic one has none
		specs.add(CoreHudLayout.template(CoreHudLayout.STAMINA).box(frame -> look ? CoreHudLayout.stamina(false, true)
				: CoreHudLayout.staminaReserved(numbersShown ? readoutWidth : 0))
				.compact(frame -> look || !numbersShown ? null : CoreHudLayout.staminaCompact(readoutWidth)).visible(stand).build());
		// the classic energy bar takes the stamina bar's row, or the row under it while that shows (PowerHud.placeClassicRows)
		specs.add(spec(CoreHudLayout.POWER_ENERGY, frame -> look ? CoreHudLayout.classicEnergy(energy(now.power()), now.stand())
				: CoreHudLayout.energy(energy(now.power())), () -> now.power() != Power.NONE));
		// PowerHud.StandRange: two lines in the right column, or one row over the header where the screen ends before them
		specs.add(spec(CoreHudLayout.STAND_RANGE, frame -> {
			StandRangeLayout at = StandRangeLayout.place(CoreHudLayout.rightColumnX(look), CoreHudLayout.STAMINA_Y, frame.width(), 9,
					distanceWidth, strengthWidth, percentageWidth);
			return new HudBox(at.x(), at.y(), at.width(), at.height());
		}, () -> now.stand() && rangeShown));
		specs.add(spec(CoreHudLayout.STAND_TOGGLES, frame -> look ? CoreHudLayout.classicStandToggles(toggles,
						now.anyPower() ? CoreHudLayout.skillBar(SKILL_BAR_WIDTH, skillBarHeight(frame.width()), true).bottom() : -1)
				: CoreHudLayout.standToggles(toggles), () -> now.stand() && togglesShown));
		specs.add(spec(CoreHudLayout.STAND_FINISHER, CoreHudLayout::finisher, stand));
		specs.add(spec(CoreHudLayout.WINDUP, CoreHudLayout::windup, anyPower));
		specs.add(spec(CoreHudLayout.OUT_OF_BREATH, CoreHudLayout::outOfBreath, hamon));
		specs.add(spec(CoreHudLayout.STAND_SPEED, CoreHudLayout::standSpeed, stand));
		specs.add(spec(CoreHudLayout.LEAP, CoreHudLayout::leap, anyPower));
		specs.add(spec(CoreHudLayout.STAND_HELD_ITEMS, CoreHudLayout::standHeldItems, stand));
		specs.add(spec(CoreHudLayout.STAND_EFFECTS, frame -> CoreHudLayout.standEffects(frame.width(), 3, 1, false), stand));
		// the classic look's official bar is 182 wide (StandExpBar.CLASSIC_WIDTH)
		specs.add(spec(CoreHudLayout.STAND_EXP, frame -> CoreHudLayout.standExp(frame, look), stand));
		// both looks draw it: the official port has no soul timer, so there is no classic variant (ControllerSoul.showsSoulTimer)
		specs.add(spec(CoreHudLayout.SOUL_TIMER, CoreHudLayout::soulTimer, () -> now.xp() == Xp.SOUL));
		specs.add(spec(CoreHudLayout.STAND_VIRUS_XP, CoreHudLayout::standVirusXp, () -> now.xp() == Xp.VIRUS));
		specs.add(spec(CoreHudLayout.SUNSET_CLOCK, frame -> CoreHudLayout.sunsetClock(frame, sunsetWidth),
				() -> now.power() == Power.VAMPIRE || now.power() == Power.ZOMBIE));
		specs.add(spec(CoreHudLayout.OXYGEN_RESERVE, frame -> CoreHudLayout.oxygenReserve(frame.width(), frame.height(), now.vanillaRight()),
				() -> now.reserve()));
		specs.add(spec(CoreHudLayout.NOTIFICATIONS, frame -> CoreHudLayout.notifications(frame, NOTICE_LINES, noticeWidth), stand));
		specs.add(spec(CoreHudLayout.HAMON_TRAINING, frame -> CoreHudLayout.hamonTraining(frame, 3, 4, statWidth), hamon));
		specs.add(spec(CoreHudLayout.HAMON_EXERCISE_DONE, frame -> CoreHudLayout.hamonExerciseDone(frame, doneWidth), hamon));
		specs.add(spec(CoreHudLayout.COCO_JUMBO_SLOT, CoreHudLayout::cocoJumboSlot, () -> true));
		for (String id : CoreHudLayout.ALL) {
			check(id.equals(CoreHudLayout.WITCH_HOTBAR) || specs.stream().anyMatch(spec -> spec.id().equals(id)), id + " is in the contract");
		}
		return specs;
	}

	/**
	 * PowerHudControlsElement: each key row 22, the bar's line 8 under them and 22 tall, in the classic look its text line 11
	 * (the R775 look has it in the 8 px gap), and 4 under all that the warnings that do not stand beside the key rows
	 * (occupiedBox, SkillBarWarnings): in the classic look all of them.
	 */
	static int skillBarHeight(int screenWidth) {
		int controls = skillBarRows * 22 + 8 + 22 + (classic ? 11 : 0);
		int under = warningsUnder(screenWidth);
		return under > 0 ? controls + 4 + under : controls;
	}

	/**
	 * The slots of its widest row, or to where its warnings may reach (SkillBarWarnings). In the classic look the slots: its
	 * warnings run on under the bar to the screen's end, over what is there, as the official port's do.
	 */
	private static int skillBarWidth(int screenWidth) {
		int slots = ownerStand == OwnerStand.SOFT_AND_WET ? SOFT_AND_WET_BAR_WIDTH : SKILL_BAR_WIDTH;
		int warnings = !classic && warningLines > 0
				? SkillBarWarnings.TEXT_X + SkillBarWarnings.textRoomUnder(CoreHudLayout.SKILL_BAR_X, screenWidth, false) : 0;
		return Math.max(slots, warnings);
	}

	private static final Map<List<Object>, Integer> UNDER = new HashMap<>();

	/**
	 * How high the {@link #warningLines} stand under the bar that the key rows, two slots wide, do not hold beside them: the
	 * most over the languages and over which of the {@link #WARNINGS} they are.
	 */
	private static int warningsUnder(int screenWidth) {
		return warningLines == 0 ? 0 : UNDER.computeIfAbsent(List.of(screenWidth, skillBarRows, warningLines, classic), key -> {
			int rowsRight = CoreHudLayout.SKILL_BAR_X + 17 + 2 * PowerHudControlsElement.SLOT_WIDTH + 2;
			int beside = classic ? 0 : SkillBarWarnings.textRoom(rowsRight, screenWidth);
			int under = SkillBarWarnings.textRoomUnder(CoreHudLayout.SKILL_BAR_X, screenWidth, classic);
			int most = 0;
			for (List<String> texts : WARNINGS) {
				for (String first : texts) {
					for (String second : warningLines > 1 ? texts : List.of("")) {
						if (second.equals(first)) {
							continue;
						}
						List<String> shown = warningLines > 1 ? List.of(first, second) : List.of(first);
						int held = beside > 0 ? SkillBarWarnings.beside(shown.stream().mapToInt(text -> warningHeight(text, beside)).toArray(),
								skillBarRows * 22) : 0;
						most = Math.max(most, shown.stream().skip(held).mapToInt(text -> warningHeight(text, under)).sum());
					}
				}
			}
			return most;
		});
	}

	private static int warningHeight(String text, int room) {
		int[] points = text.codePoints().toArray();
		return SkillBarWarnings.height(CjkWrap.lines(points, i -> glyph(points[i]), room).size(), 9);
	}

	private static HudSpec spec(String id, HudBoxSource box, BooleanSupplier visible) {
		return CoreHudLayout.template(id).box(box).visible(visible).build();
	}

	private static CoreHudLayout.Energy energy(Power power) {
		return switch (power) {
			case HAMON, NONE -> CoreHudLayout.Energy.HAMON;
			case VAMPIRE -> CoreHudLayout.Energy.VAMPIRE;
			case ZOMBIE -> CoreHudLayout.Energy.ZOMBIE;
			case PILLAR_MAN -> CoreHudLayout.Energy.PILLAR_MAN;
		};
	}

	static HudFrameState frame(Scenario scenario) {
		int rightHeight = scenario.vanillaRight() + (scenario.reserve() ? 10 : 0);
		HudBox bossBars = null;
		int y = 12;
		for (BossBar bar : FIGHTS.get(scenario.bossBars())) {
			HudBox room = HudRefs.bossBar(scenario.width() / 2 - 91, y, HudRefs.HOTBAR_WIDTH, bar != BossBar.VANILLA, bar.increment);
			bossBars = bossBars == null ? room : room == null ? bossBars : bossBars.union(room);
			y += bar.increment;
		}
		return new HudFrameState(scenario.width(), scenario.height(), 2, scenario.rightArm(), scenario.indicator(),
				scenario.status().left, rightHeight, scenario.offhand(), scenario.status().jumpable,
				scenario.beneficial(), scenario.harmful(), false, bossBars, text -> 0);
	}

	// the allowed overlaps, each with its reason

	private static void allow() {
		allow(CoreHudLayout.WINDUP, CoreHudLayout.STAND_FINISHER, "the charge is drawn inside the finisher ring");
		allow(CoreHudLayout.WINDUP, CROSSHAIR, "the charge is drawn on the crosshair");
		allow(CoreHudLayout.STAND_FINISHER, CROSSHAIR, "the finisher ring is drawn round the crosshair");
		for (String other : List.of(CROSSHAIR, CROSSHAIR_INDICATOR, CoreHudLayout.WINDUP, CoreHudLayout.STAND_FINISHER,
				CoreHudLayout.STAND_SPEED, HEAT_METER)) {
			allow(CoreHudLayout.OUT_OF_BREATH, other, "a 15-tick burst over the crosshair");
		}
		for (String xp : List.of(CoreHudLayout.STAND_EXP, CoreHudLayout.STAND_VIRUS_XP)) {
			for (String column : List.of(STATUS_LEFT, STATUS_RIGHT)) {
				allow(xp, column, "the number over the XP bar stands between the status columns as vanilla's level does; "
						+ "the box spans the bar's width");
			}
		}
		for (String line : MESSAGE_LINES) {
			for (String other : List.of(CROSSHAIR, CROSSHAIR_INDICATOR, CoreHudLayout.STAND_SPEED, CoreHudLayout.OUT_OF_BREATH,
					CoreHudLayout.WINDUP, CoreHudLayout.STAND_FINISHER, CoreHudLayout.NOTIFICATIONS, CoreHudLayout.HAMON_TRAINING)) {
				allow(line, other, "the line stays under the crosshair: on a 480x270 screen a raised action bar or a tall bottom-left "
						+ "corner leaves it no room there, and clearing this box would take it over the crosshair",
						HudLayoutContractSmokeTest::heldUnderCrosshair);
			}
		}
	}

	/** Clearing the other box would take the line over the action bar past the packer's last limit, over the crosshair. */
	private static boolean heldUnderCrosshair(Scenario scenario, Drawn a, Drawn b) {
		Drawn line = MESSAGE_LINES.contains(a.id()) ? a : b;
		Drawn other = line == a ? b : a;
		int reach = HudPacker.lastReach(frame(scenario));
		return other.box().y() - HudStack.MESSAGES.gap() - line.box().h() < reach;
	}

	private static void allow(String a, String b, String reason) {
		allow(a, b, reason, (scenario, first, second) -> true);
	}

	private static void allow(String a, String b, String reason, When when) {
		ALLOWED.put(pair(a, b), new Allowance(reason, when));
	}

	private static String pair(String a, String b) {
		return a.compareTo(b) < 0 ? a + " | " + b : b + " | " + a;
	}

	// one scenario

	private record Drawn(String id, HudBox box) {}

	private static void run(List<HudSpec> specs, Scenario scenario) {
		now = scenario;
		HudFrameState frame = frame(scenario);
		HudPacker.Result packed = HudPacker.pack(frame, specs, HudSpec::visible, id -> false);
		Map<String, HudBox> shown = placed(specs, frame, packed);
		List<Drawn> mods = new ArrayList<>();
		shown.forEach((id, box) -> mods.add(new Drawn(id, box)));
		int w = scenario.width();
		int h = scenario.height();
		for (Drawn mod : mods) {
			// vanilla's own offhand frame, and the boxes copied from it, hang 1 px under the screen
			expect(mod.box().x() >= 0 && mod.box().y() >= 0 && mod.box().right() <= w && mod.box().bottom() <= h + 1,
					mod.id() + " leaves the screen", scenario);
		}
		List<Drawn> vanilla = vanillaBoxes(frame, packed, scenario);
		Scene scene = new Scene(specs, frame, packed, shown, vanilla);
		for (int i = 0; i < mods.size(); i++) {
			Drawn a = mods.get(i);
			for (int j = i + 1; j < mods.size(); j++) {
				overlap(a, mods.get(j), scenario, scene);
			}
			for (Drawn b : vanilla) {
				overlap(a, b, scenario, scene);
			}
		}
		topBandAboveCrosshair(scene, scenario);
		linesUnderTheCrosshairsArea(scene, scenario);
		noRoomHere.forEach((id, deep) -> NO_ROOM.merge("At " + w + "x" + h
				+ (scenario.ownBars() ? " with a mod's own boss bars" : "") + " no room for " + id, new Limit(1, deep), Limit::plus));
		noRoomHere.clear();
		if (overtimeRows > 0) {
			overtimeRowsPlace(scene, scenario);
		}
		HudPacker.Result steady = HudPacker.pack(frame, specs, spec -> spec.visible() && !TRANSIENT.contains(spec.id()), id -> false);
		Map<String, HudBox> withoutTransient = placed(specs, frame, steady);
		withoutTransient.forEach((id, box) -> expect(TRANSIENT.contains(id) || box.equals(shown.get(id)),
				id + " moves when an element that comes and goes in seconds shows", scenario));
		if (overtimeRows > 0) {
			columnStandsStill(specs, frame, scenario);
		}
	}

	/**
	 * With an add-on's boss-bar rows up, the rows and the bars' column stay where they are when the skill bar's height changes,
	 * by a key row or by warnings, and what stands over the energy bar stays when that comes or goes (Hamon's at 0 energy).
	 */
	private static void columnStandsStill(List<HudSpec> specs, HudFrameState frame, Scenario scenario) {
		HudPacker.Result packed = HudPacker.pack(frame, specs, HudSpec::visible, id -> false);
		int rows = skillBarRows;
		for (int other = 1; other <= 3; other++) {
			skillBarRows = other;
			expectStill(packed, HudPacker.pack(frame, specs, HudSpec::visible, id -> false), specs, Integer.MAX_VALUE,
					"the skill bar's height changes", scenario);
		}
		skillBarRows = rows;
		HudBox energy = packed.packed().get(CoreHudLayout.POWER_ENERGY);
		if (energy != null) {
			expectStill(packed, HudPacker.pack(frame, specs, spec -> spec.visible() && !spec.id().equals(CoreHudLayout.POWER_ENERGY),
					id -> false), specs, energy.y(), "the energy bar goes", scenario);
		}
	}

	/** The boss-bar rows and the column's members packed over {@code above}, but the skill bar and what comes and goes, in one place. */
	private static void expectStill(HudPacker.Result before, HudPacker.Result after, List<HudSpec> specs, int above, String when,
			Scenario scenario) {
		for (HudSpec spec : specs) {
			HudBox at = before.packed().get(spec.id());
			if (at != null && (spec.bossBarRows() || spec.stack() == HudStack.TOP_LEFT && spec.tier() != HudTier.TRANSIENT
					&& spec.tier() != HudTier.LAST && at.y() < above)) {
				expect(at.equals(after.packed().get(spec.id())), spec.id() + " jumps when " + when, scenario);
			}
		}
	}

	/** TWOH's rows at 427x240, vanilla's own GUI scale at 1440p, 4K and 854x480, where the skill bar once moved the column. */
	private static void columnStandsStillAtTheSmallest() {
		ownerStand = OwnerStand.TWOH;
		for (boolean look : new boolean[] {false, true}) {
			classic = look;
			List<HudSpec> specs = new ArrayList<>(coreSpecs());
			specs.addAll(addonSpecs(look));
			for (Power power : Power.values()) {
				for (AddonPower addon : power == Power.NONE ? AddonPower.values() : new AddonPower[] {AddonPower.NONE}) {
					addonPower = addon;
					for (int bars = 0; bars <= VANILLA_FIGHTS; bars++) {
						for (overtimeRows = 1; overtimeRows <= 2; overtimeRows++) {
							now = new Scenario(427, 240, power, true, true, AttackIndicatorStatus.CROSSHAIR, true, 3, 2, bars, true,
									Status.HEARTS_AND_ARMOUR, false, Xp.NONE);
							columnStandsStill(specs, frame(now), now);
						}
					}
				}
			}
		}
		classic = false;
		overtimeRows = 0;
		addonPower = AddonPower.NONE;
		ownerStand = OwnerStand.NONE;
	}

	/** One scenario as packed: what shows, where it is drawn, and vanilla's boxes. */
	private record Scene(List<HudSpec> specs, HudFrameState frame, HudPacker.Result packed, Map<String, HudBox> shown,
			List<Drawn> vanilla) {
		HudSpec spec(String id) {
			for (HudSpec spec : specs) {
				if (spec.id().equals(id) && shown.containsKey(id)) {
					return spec;
				}
			}
			return null;
		}

		/** Everything that shows but {@code id}, a stacked member and the boss bars with the room the packer keeps for them. */
		List<HudBox> others(String id) {
			List<HudBox> boxes = new ArrayList<>();
			shown.forEach((other, box) -> {
				if (!other.equals(id)) {
					boxes.add(packed.packed().getOrDefault(other, box));
				}
			});
			for (Drawn box : vanilla) {
				boxes.add(box.id().equals(BOSS_BAR_ROWS) ? frame.ref(HudRef.BOSS_BARS) : box.box());
			}
			return boxes;
		}

		/** What the top stacks end above: the action bar, and the hotbar with the status rows over it. */
		List<HudBox> floors() {
			HudBox hotbar = frame.ref(HudRef.HOTBAR);
			return List.of(frame.ref(HudRef.ACTION_BAR), HudBox.ofEdges(hotbar.x(), frame.ref(HudRef.STATUS_TOP).y(), hotbar.right(),
					hotbar.bottom()));
		}
	}

	/**
	 * In how many scenes an element has no room, and at the most how deep it lies in what it covers there: the fewest px that
	 * take the one off the other.
	 */
	private record Limit(int scenes, int deepestPx) {
		Limit plus(Limit other) {
			return new Limit(scenes + other.scenes, Math.max(deepestPx, other.deepestPx));
		}
	}

	/** Where an element has no room, by the screen and the element ({@link #noRoom}, {@link #topBandAboveCrosshair}). */
	private static final Map<String, Limit> NO_ROOM = new TreeMap<>();
	/**
	 * In how many scenes an element may have no room and how deep: today's, each a known limit of the screen, none of which
	 * may grow. The skill bar's at 480x270 in the R775 look are TWOH's, whose bar has three key rows, 12 px deep and with its
	 * two overtime rows 50, and those of a bar of two key rows with warnings under it, 19 px with the longest French or German
	 * one and 54 with the longest two. In the classic look they are any Stand's, with the official port's text line and all
	 * warnings under the bar, up to 56. Under boss bars that mods draw a bar without warnings may have no room either. The
	 * skill bar does not move TWOH's rows aside, so that the column does not jump with its height: where they stay over a
	 * column that only the skill bar overruns, its scenes are among these, none of them deeper. The toggles' are TWOH's in the
	 * classic look under the bars of Cataclysm and the Wither and both overtime rows, 96 for each energy bar at the
	 * core's classic row (Hamon's, the vampire's, the zombie's, the ultimate lifeform's, Speedwagon's, Spin's for each of its
	 * four counts of rows): the skill bar ends 1 to 7 px over the screen's foot there, and beside it is only the crosshair's foot.
	 */
	private static final Map<String, Limit> KNOWN_NO_ROOM = Map.ofEntries(
			Map.entry("At 427x240 no room for jojo_ripples:hamon_exercise_done", new Limit(5664, 45)),
			Map.entry("At 427x240 no room for jojo_ripples:hamon_training", new Limit(288, 11)),
			Map.entry("At 427x240 no room for jojo_ripples:skill_bar", new Limit(47520, 33)),
			Map.entry("At 480x270 no room for jojo_ripples:hamon_exercise_done", new Limit(4986, 60)),
			Map.entry("At 480x270 no room for jojo_ripples:hamon_training", new Limit(184, 22)),
			Map.entry("At 480x270 no room for jojo_ripples:skill_bar", new Limit(58368, 56)),
			Map.entry("At 480x270 no room for rotp_rokakaka:exchange_hint", new Limit(160, 15)),
			Map.entry("At 480x270 no room for rotp_sex_pistols:revolver_ammo", new Limit(2692, 26)),
			Map.entry("At 480x270 no room for rotp_t:hole_hint", new Limit(336, 23)),
			Map.entry("At 480x270 with a mod's own boss bars no room for jojo_ripples:hamon_exercise_done", new Limit(5588, 71)),
			Map.entry("At 480x270 with a mod's own boss bars no room for jojo_ripples:hamon_training", new Limit(1244, 76)),
			Map.entry("At 480x270 with a mod's own boss bars no room for jojo_ripples:notifications", new Limit(8, 29)),
			Map.entry("At 480x270 with a mod's own boss bars no room for jojo_ripples:skill_bar", new Limit(80136, 71)),
			Map.entry("At 480x270 with a mod's own boss bars no room for jojo_ripples:stand_toggles", new Limit(864, 15)),
			Map.entry("At 480x270 with a mod's own boss bars no room for jojo_ripples:sunset_clock", new Limit(600, 26)),
			Map.entry("At 480x270 with a mod's own boss bars no room for rotp_rokakaka:exchange_hint", new Limit(2666, 35)),
			Map.entry("At 480x270 with a mod's own boss bars no room for rotp_rokakaka:pairing_bar", new Limit(96, 6)),
			Map.entry("At 480x270 with a mod's own boss bars no room for rotp_sex_pistols:revolver_ammo", new Limit(7868, 26)),
			Map.entry("At 480x270 with a mod's own boss bars no room for rotp_spin:progress", new Limit(48, 19)),
			Map.entry("At 480x270 with a mod's own boss bars no room for rotp_t:hole_hint", new Limit(1976, 23)),
			Map.entry("At 480x270 with a mod's own boss bars no room for rotp_twoh:overtime_bars", new Limit(4224, 2)),
			Map.entry("At 640x360 with a mod's own boss bars no room for rotp_t:hole_hint", new Limit(264, 72)));
	/** The elements with no room in the scene at hand and how deep each lies, in px. */
	private static final Map<String, Integer> noRoomHere = new HashMap<>();

	/** The fewest px that take one of two overlapping boxes off the other. */
	private static int depth(HudBox a, HudBox b) {
		return Math.min(Math.min(a.right() - b.x(), b.right() - a.x()), Math.min(a.bottom() - b.y(), b.bottom() - a.y()));
	}

	/** What vanilla draws over the column's top. */
	private static final Set<String> TOP_ROWS = Set.of(BOSS_BAR_ROWS, EFFECTS_ROWS);
	/** The stacks whose members keep off the bars' column: they are placed after it. */
	private static final Set<HudStack> AFTER_COLUMN = EnumSet.of(HudStack.TOP_CENTRE, HudStack.BOTTOM_LEFT, HudStack.MESSAGES,
			HudStack.CROSSHAIR_BELOW);

	/**
	 * Whether two elements that share a pixel at 480x270 do so because the screen has no room for one of them: one placed
	 * after the bars' column for which no place of its size is free where its stack may put it ({@link #noPlace}); or the
	 * column's own last members (the skill bar, the classic toggles under it), with no gap left to close above them
	 * ({@link #columnFull}).
	 */
	private static boolean noRoom(Drawn a, Drawn b, Scenario scenario, Scene scene) {
		if (scenario.height() > SMALL_SCREEN) {
			return false;
		}
		HudSpec first = scene.spec(a.id());
		HudSpec second = scene.spec(b.id());
		boolean after = false;
		for (HudSpec spec : new HudSpec[] {first, second}) {
			if (spec != null && spec.bossBarRows() && scenario.ownBars() && !roomAside(scene, scene.packed().defaults().get(spec.id()))) {
				noRoomHere.merge(spec.id(), depth(a.box(), b.box()), Math::max);
				return true;
			}
			if (spec != null && spec.stack() != null && AFTER_COLUMN.contains(spec.stack()) && !spec.bossBarRows()) {
				after = true;
				if (noPlace(spec, scene)) {
					noRoomHere.merge(spec.id(), depth(a.box(), b.box()), Math::max);
					return true;
				}
			}
		}
		HudSpec full = after ? null : columnFull(first, b, scene) ? first : columnFull(second, a, scene) ? second : null;
		if (full != null) {
			noRoomHere.merge(full.id(), depth(a.box(), b.box()), Math::max);
		}
		return full != null;
	}

	/**
	 * Whether this member of the bars' column runs past the column's end ({@link #closed} up to there): onto what lies under
	 * the column, or off the screen, where it is drawn moved up onto the rest of the column.
	 */
	private static boolean columnFull(@Nullable HudSpec spec, Drawn other, Scene scene) {
		if (spec == null || !inFullColumn(spec, scene)) {
			return false;
		}
		HudSpec member = scene.spec(other.id());
		boolean ofTheTop = TOP_ROWS.contains(other.id()) || member != null && member.stack() != null
				&& member.stack().direction() == HudStack.Direction.DOWN;
		if (ofTheTop && (member == null || !inFullColumn(member, scene))) {
			return false;
		}
		int end = ofTheTop ? scene.frame().height() : other.box().y();
		return scene.packed().packed().get(spec.id()).bottom() > end && closed(spec, scene);
	}

	/**
	 * Whether the column has no gap left to close above this member: it is in its own place, or right under vanilla's boss
	 * bars or effect icons, or right under a member of its stack (at 427 px wide the range's one row reaches over the stamina
	 * bar) or the boss-bar rows for which that holds too.
	 */
	private static boolean closed(HudSpec spec, Scene scene) {
		HudBox box = scene.packed().packed().get(spec.id());
		if (box.equals(scene.packed().defaults().get(spec.id())) || rightAbove(scene.frame().ref(HudRef.BOSS_BARS), box, spec)
				|| rightAbove(scene.frame().ref(HudRef.EFFECTS), box, spec)) {
			return true;
		}
		return scene.specs().stream().anyMatch(member -> (member.bossBarRows() || member.stack() == HudStack.TOP_LEFT)
				&& scene.packed().packed().containsKey(member.id())
				&& rightAbove(scene.packed().packed().get(member.id()), box, spec) && closed(member, scene));
	}

	/** Under boss bars that mods draw themselves the texts and the toggles right of the bars' column may run past their end too. */
	private static boolean inFullColumn(HudSpec spec, Scene scene) {
		return inColumn(spec, scene) || now.ownBars() && spec.stack() == HudStack.TOP_LEFT;
	}

	private static boolean inColumn(HudSpec spec, Scene scene) {
		HudBox start = scene.packed().defaults().get(spec.id());
		return spec.stack() == HudStack.TOP_LEFT && start != null && start.x() < HudPacker.COLUMN_END;
	}

	/** Whether {@code at} ends right above {@code box}, the member's, by its stack's gap. */
	private static boolean rightAbove(HudBox at, HudBox box, HudSpec member) {
		return !at.isEmpty() && at.bottom() + member.stack().gap() == box.y() && at.x() < box.right() && box.x() < at.right();
	}

	/**
	 * Whether no place of the member's size is free where its stack may put it: a top-centre one from its own height down,
	 * above or beside the crosshair and over the action bar and the hotbar; a bottom-left one up from its own height, under
	 * the top band and off the hotbar's column; one under the crosshair from its own height down, over the action bar and the
	 * hotbar; a line over the action bar between the crosshair's foot and its own height.
	 */
	private static boolean noPlace(HudSpec spec, Scene scene) {
		return noPlace(spec, scene, HudPacker.lastReach(scene.frame()));
	}

	/** The same, a line over the action bar going up to {@code linesReach} at the most. */
	private static boolean noPlace(HudSpec spec, Scene scene, int linesReach) {
		HudFrameState frame = scene.frame();
		HudBox crosshair = HudPacker.crosshairArea(frame);
		HudBox start = scene.packed().defaults().get(spec.id());
		int gap = spec.stack().gap();
		List<HudBox> others = scene.others(spec.id());
		return room(start, others, gap, frame, switch (spec.stack()) {
			case TOP_CENTRE -> at -> topCentreMayTake(at, start, scene);
			case BOTTOM_LEFT -> at -> at.y() <= start.y() && !at.overlaps(crosshair)
					&& scene.floors().stream().noneMatch(at::overlaps) && scene.specs().stream()
					.filter(member -> member.stack() != null && member.stack().direction() == HudStack.Direction.DOWN)
					.map(member -> scene.packed().packed().get(member.id()))
					.noneMatch(top -> top != null && at.x() < top.right() && top.x() < at.right() && at.y() < top.bottom());
			case CROSSHAIR_BELOW -> at -> at.y() >= start.y() && scene.floors().stream().noneMatch(at::overlaps);
			case MESSAGES -> at -> at.y() <= start.y() && at.y() >= linesReach;
			default -> at -> true;
		}) == null;
	}

	/** Whether a top-centre member may stand there: no higher than {@code start}, and over the crosshair and what is under it. */
	private static boolean topCentreMayTake(HudBox at, HudBox start, Scene scene) {
		return at.y() >= start.y() && !HudPacker.reachesCrosshair(at, HudPacker.crosshairArea(scene.frame()))
				&& scene.floors().stream().noneMatch(floor -> at.x() < floor.right() && floor.x() < at.right()
						&& at.bottom() + HudStack.TOP_CENTRE.gap() > floor.y());
	}

	/**
	 * A place of the box's size on the screen that keeps the gap from all of {@code others} and that {@code may} accepts, or
	 * null. Such a place can be moved left and up until it meets the screen's edge or another box, or the edge of what it
	 * may take: only these places are tried, over every height.
	 */
	@Nullable
	private static HudBox room(HudBox box, List<HudBox> others, int gap, HudFrame frame, Predicate<HudBox> may) {
		Set<Integer> xs = new TreeSet<>(List.of(0, box.x(), frame.width() - box.w(), HudPacker.crosshairArea(frame).right()));
		for (HudBox other : others) {
			xs.add(other.right() + gap);
			xs.add(other.x() - gap - box.w());
		}
		for (int x : xs) {
			if (x < 0 || x + box.w() > frame.width()) {
				continue;
			}
			for (int y = 0; y + box.h() <= frame.height(); y++) {
				HudBox at = box.at(x, y);
				HudBox kept = new HudBox(x - gap, y - gap, box.w() + 2 * gap, box.h() + 2 * gap);
				if (may.test(at) && others.stream().noneMatch(kept::overlaps)) {
					return at;
				}
			}
		}
		return null;
	}

	/**
	 * The top band stays above the crosshair: a top-centre or top-right member over its area ends above it. At 480x270, and
	 * under boss bars that mods draw themselves, up to 83 px of them, a top-centre one may have no place there: then none is
	 * free ({@link #noPlace}).
	 */
	private static void topBandAboveCrosshair(Scene scene, Scenario scenario) {
		HudBox crosshair = HudPacker.crosshairArea(scene.frame());
		for (HudSpec spec : scene.specs()) {
			HudBox box = scene.shown().get(spec.id());
			if (box != null && (spec.stack() == HudStack.TOP_CENTRE || spec.stack() == HudStack.TOP_RIGHT)
					&& HudPacker.reachesCrosshair(box, crosshair)) {
				boolean small = scenario.ownBars() || scenario.height() <= SMALL_SCREEN;
				boolean noPlace = small && spec.stack() == HudStack.TOP_CENTRE && (spec.bossBarRows()
						? !roomAside(scene, scene.packed().defaults().get(spec.id())) : noPlace(spec, scene));
				expect(noPlace, spec.id() + " reaches the crosshair with boss bars " + scenario.fight(), scenario);
				if (noPlace) {
					// up over the crosshair's area or off it sideways; under it is no place for the top band
					noRoomHere.merge(spec.id(), Math.min(box.bottom() - crosshair.y(),
							Math.min(box.right() - crosshair.x(), crosshair.right() - box.x())), Math::max);
				}
			}
		}
	}

	/**
	 * A line over the action bar rises into what is drawn round the crosshair (the out-of-breath burst, the charge) only where
	 * no place of its size is free under it or beside it.
	 */
	private static void linesUnderTheCrosshairsArea(Scene scene, Scenario scenario) {
		HudBox crosshair = HudPacker.crosshairArea(scene.frame());
		for (HudSpec spec : scene.specs()) {
			HudBox box = spec.stack() == HudStack.MESSAGES ? scene.shown().get(spec.id()) : null;
			if (box != null && box.overlaps(crosshair)) {
				expect(noPlace(spec, scene, HudPacker.reach(HudStack.MESSAGES, scene.frame())),
						spec.id() + " rises into the crosshair's area with a place free", scenario);
			}
		}
	}

	/**
	 * TWOH's rows stand centred under vanilla's boss bars and the effect icons they would reach. They stand aside, clear of
	 * everything, exactly where the bars' column would run past its end under them and a place aside is free.
	 */
	private static void overtimeRowsPlace(Scene scene, Scenario scenario) {
		HudFrameState frame = scene.frame();
		HudBox start = scene.packed().defaults().get(OVERTIME_BARS);
		HudBox at = scene.packed().packed().get(OVERTIME_BARS);
		HudBox centred = !start.overlaps(frame.ref(HudRef.EFFECTS)) ? start
				: start.at(start.x(), frame.ref(HudRef.EFFECTS).bottom() + HudStack.TOP_CENTRE.gap());
		if (at.equals(centred)) {
			expect(!columnRunsPast(scene, centred) || !roomAside(scene, start), OVERTIME_BARS
					+ " leave the bars' column no room with a place aside free", scenario);
		}
		else {
			expect(at.x() != start.x() && columnRunsPast(scene, centred), OVERTIME_BARS + " leave their place for nothing", scenario);
		}
	}

	/** Whether the bars' column under vanilla's boss bars with rows at {@code rows}, but the skill bar, runs onto what lies under it. */
	private static boolean columnRunsPast(Scene scene, HudBox rows) {
		HudFrameState frame = scene.frame();
		HudSpec fixed = HudSpec.builder(OVERTIME_BARS, "rotp_twoh").anchor(HudAnchor.TOP_CENTRE)
				.stack(HudStack.TOP_CENTRE, HudTier.INLINE).bossBarRows().box(screen -> rows).build();
		List<HudSpec> column = new ArrayList<>(List.of(fixed));
		for (HudSpec spec : scene.specs()) {
			if (spec.visible() && spec.tier() != HudTier.TRANSIENT && spec.tier() != HudTier.LAST && inColumn(spec, scene)) {
				column.add(spec);
			}
		}
		// a screen with no floor: the packer has no reason to move the rows
		HudFrameState tall = new HudFrameState(frame.width(), 4 * frame.height(), 2, frame.mainArmRight(), frame.attackIndicator(), 49, 49,
				false, false, frame.beneficialEffects(), frame.harmfulEffects(), false, frame.ref(HudRef.BOSS_BARS), text -> 0);
		HudPacker.Result packed = HudPacker.pack(tall, column, spec -> true, id -> false);
		HudBox crosshair = HudPacker.crosshairArea(frame);
		for (HudSpec spec : column) {
			if (spec == fixed) {
				continue;
			}
			HudBox drawn = spec.box(frame).moved(0, packed.shift(spec.id())[1]);
			if (HudPacker.reachesCrosshair(drawn, crosshair) || drawn.bottom() > frame.height() || scene.floors().stream()
					.anyMatch(floor -> drawn.x() < floor.right() && floor.x() < drawn.right() && drawn.bottom() > floor.y())) {
				return true;
			}
		}
		return false;
	}

	private static final Map<List<Object>, Boolean> ROOM_ASIDE = new HashMap<>();

	/** Whether the rows have a place clear of everything that stays, packed without them, above or beside the crosshair. */
	private static boolean roomAside(Scene scene, HudBox start) {
		HudFrameState frame = scene.frame();
		HudPacker.Result without = HudPacker.pack(frame, scene.specs(), spec -> spec.visible() && !spec.bossBarRows()
				&& spec.tier() != HudTier.TRANSIENT, id -> false);
		List<HudBox> others = new ArrayList<>();
		for (HudSpec spec : scene.specs()) {
			if ((spec.stack() == HudStack.TOP_LEFT || spec.stack() == HudStack.TOP_RIGHT) && without.packed().containsKey(spec.id())) {
				others.add(without.packed().get(spec.id()));
			}
		}
		others.add(frame.ref(HudRef.EFFECTS));
		others.add(frame.ref(HudRef.BOSS_BARS));
		return ROOM_ASIDE.computeIfAbsent(List.of(frame.width(), start, others, scene.floors()), key -> room(start, others,
				HudStack.TOP_CENTRE.gap(), frame, at -> topCentreMayTake(at, start, scene)) != null);
	}

	private static Map<String, HudBox> placed(List<HudSpec> specs, HudFrame frame, HudPacker.Result packed) {
		Map<String, HudBox> shown = new LinkedHashMap<>();
		for (HudSpec spec : specs) {
			if (!spec.visible()) {
				continue;
			}
			Placement.Fixed placement = HudResolver.resolve(spec, spec.box(frame), null, packed, frame);
			if (placement.shown()) {
				shown.put(spec.id(), placement.screenBox());
			}
		}
		return shown;
	}

	private static void overlap(Drawn a, Drawn b, Scenario scenario, Scene scene) {
		checks++;
		if (covers(a, b, scenario) && !noRoom(a, b, scenario, scene)) {
			fail(pair(a.id(), b.id()) + " overlap at " + scenario.width() + "x" + scenario.height(),
					scenario + ": " + a.box() + " and " + b.box());
		}
	}

	/** Whether the two overlap where no allowance lets them. */
	private static boolean covers(Drawn a, Drawn b, Scenario scenario) {
		Allowance allowance = ALLOWED.get(pair(a.id(), b.id()));
		return a.box().overlaps(b.box()) && (allowance == null || !allowance.when().test(scenario, a, b));
	}

	private static List<Drawn> vanillaBoxes(HudFrameState frame, HudPacker.Result packed, Scenario scenario) {
		int w = scenario.width();
		int h = scenario.height();
		int centre = w / 2;
		List<Drawn> boxes = new ArrayList<>();
		boxes.add(new Drawn(HOTBAR, frame.ref(HudRef.HOTBAR)));
		if (scenario.indicator() == AttackIndicatorStatus.HOTBAR) {
			boxes.add(new Drawn(HOTBAR_INDICATOR, frame.ref(HudRef.HOTBAR_MAIN)));
		}
		if (scenario.offhand()) {
			boxes.add(new Drawn(OFFHAND, frame.ref(HudRef.HOTBAR_OFF)));
		}
		boxes.add(new Drawn(CROSSHAIR, frame.ref(HudRef.CROSSHAIR)));
		if (scenario.indicator() == AttackIndicatorStatus.CROSSHAIR) {
			boxes.add(new Drawn(CROSSHAIR_INDICATOR, HudRefs.crosshairIndicator(frame)));
		}
		boxes.add(new Drawn(EFFECTS_ROWS, frame.ref(HudRef.EFFECTS)));
		int barY = 12;
		for (BossBar bar : FIGHTS.get(scenario.bossBars())) {
			boxes.add(new Drawn(BOSS_BAR_ROWS, HudBox.ofEdges(centre + bar.left, barY - 9, centre + bar.right, barY + bar.bottom)));
			barY += bar.increment;
		}
		boxes.add(new Drawn(ACTION_BAR, frame.ref(HudRef.ACTION_BAR)));
		int left = scenario.status().left;
		int right = scenario.vanillaRight();
		boxes.add(new Drawn(STATUS_LEFT, new HudBox(centre - 91, h - left + 10, 81, left - 40)));
		boxes.add(new Drawn(STATUS_RIGHT, new HudBox(centre + 10, h - right + 10, 81, right - 40)));
		if (!packed.hidesVanillaExperience() || packed.slotWinner().equals(HudPacker.VANILLA_JUMP_METER)) {
			boxes.add(new Drawn(XP_BAR, new HudBox(centre - 91, h - 29, 182, 5)));
		}
		return boxes;
	}

	/**
	 * Vanilla's boss bars, and a mod's drawn through them, stay where vanilla draws them: of the core's sources only the
	 * power HUD names their layer, to draw under it, and only the layout listens to them, to keep off their place. That
	 * nothing covers that place is checked in every scenario.
	 */
	private static void vanillaBossBarsNeverMove() throws IOException {
		Map<String, List<String>> named = new TreeMap<>();
		try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
				for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
					if (line.contains("BOSS_OVERLAY") || line.contains("BossHealthOverlay") || line.contains("BossEventProgress")) {
						named.computeIfAbsent(file.getFileName().toString(), key -> new ArrayList<>()).add(line.strip());
					}
				}
			}
		}
		check(named.keySet().equals(Set.of("HudLayoutClient.java", "PowerHud.java")),
				"vanilla's boss bars never move: only the power HUD and the layout's listener name them: " + named);
		check(named.get("PowerHud.java").equals(List.of("event.registerBelow(VanillaGuiLayers.BOSS_OVERLAY,")),
				"vanilla's boss bars never move: the power HUD draws under their layer: " + named.get("PowerHud.java"));
		check(named.get("HudLayoutClient.java").equals(List.of(
				"private static final List<CustomizeGuiOverlayEvent.BossEventProgress> BOSS_BARS = new ArrayList<>();",
				"public static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {",
				"for (CustomizeGuiOverlayEvent.BossEventProgress event : BOSS_BARS) {")),
				"vanilla's boss bars never move: the layout only listens to them: " + named.get("HudLayoutClient.java"));
		String client = Files.readString(Path.of("src/main/java/rotp/core/client/ui/hud_layout/HudLayoutClient.java"), StandardCharsets.UTF_8);
		check(!client.substring(client.indexOf("BOSS_BARS")).contains("event.setIncrement(") && !client.contains("pose()"),
				"vanilla's boss bars never move: the listener changes neither their place nor their spacing");
		check(client.contains("(priority = EventPriority.LOWEST, receiveCanceled = true)\n\tpublic static void bossBar("
				+ "CustomizeGuiOverlayEvent.BossEventProgress event) {\n\t\tBOSS_BARS.add(event);\n\t}"),
				"a bar that a mod cancels and draws itself is heard too, and only kept: a mod may cancel it after the listeners");
		check(client.contains("LiveHudFrame.bossBars = lastFramesBossBars(mc.font);") && client.contains("event.isCanceled(),\n"),
				"what became of the last frame's bars is read when the next one starts");
	}

	/**
	 * The bars' column of a Hamon user with a Stand under vanilla's boss bars, in both looks: at 640x400 and 480x270 the
	 * stamina bar, the energy bar and the skill bar go under the last bar, one right under the other, while what the bars do
	 * not reach keeps its place; at 960x540 nothing moves.
	 */
	private static void columnGoesUnderTheBossBars() {
		for (boolean look : new boolean[] {false, true}) {
			classic = look;
			List<HudSpec> specs = coreSpecs();
			for (int bars = 0; bars <= 3; bars++) {
				for (int[] size : new int[][] {{640, 400}, {480, SMALL_SCREEN}, {960, 540}}) {
					now = new Scenario(size[0], size[1], Power.HAMON, true, true, AttackIndicatorStatus.CROSSHAIR, true, 0, 0, bars, false,
							Status.DEFAULT, false, Xp.NONE);
					HudFrameState frame = frame(now);
					HudPacker.Result packed = HudPacker.pack(frame, specs, HudSpec::visible, id -> false);
					String where = " with " + bars + " boss bars at " + size[0] + "x" + size[1] + (look ? " in the classic look" : "");
					for (String id : List.of(CoreHudLayout.POWER_ICON, CoreHudLayout.RESOLVE)) {
						check(!packed.pushed(id), id + " keeps its place beside the bars" + where);
					}
					HudBox above = null;
					for (String id : List.of(CoreHudLayout.STAMINA, CoreHudLayout.POWER_ENERGY, CoreHudLayout.SKILL_BAR)) {
						HudBox home = packed.defaults().get(id);
						int y = home.y();
						if (frame.ref(HudRef.BOSS_BARS).overlaps(home)) {
							y = frame.ref(HudRef.BOSS_BARS).bottom() + HudStack.TOP_LEFT.gap();
						}
						if (above != null) {
							y = Math.max(y, above.bottom() + HudStack.TOP_LEFT.gap());
						}
						above = packed.packed().get(id);
						check(above.equals(home.at(home.x(), y)), id + " goes right under vanilla's bars and the column above it: " + above
								+ where);
					}
					check(size[0] != 960 || !packed.pushed(CoreHudLayout.STAMINA), "the column keeps its place beside the bars" + where);
				}
			}
		}
		classic = false;
	}

	/**
	 * The R775 look's skill bar keeps no line it does not draw, and at 640x400 any one warning stands beside the key rows in
	 * every language and adds nothing to its height. At 480x270 three key rows hold any one too, two do not hold the longest
	 * French and German ones of six lines: those stand under the bar in four. The classic look keeps the official port's line
	 * and has the warnings under the bar, the longest in two lines.
	 */
	private static void skillBarKeepsItsHeight() {
		for (int rows = 2; rows <= 3; rows++) {
			skillBarRows = rows;
			for (int width : new int[] {640, 480}) {
				warningLines = 0;
				int bare = skillBarHeight(width);
				check(bare == rows * 22 + 8 + 22, rows + " key rows and the bar's line at " + width + " wide: " + bare);
				warningLines = 1;
				int under = width == 480 && rows == 2 ? 4 + 4 * 9 - 1 : 0;
				check(skillBarHeight(width) == bare + under, "the longest warning with " + rows + " key rows at " + width + " wide: "
						+ skillBarHeight(width));
				classic = true;
				check(skillBarHeight(width) == bare + 11 + 4 + 2 * 9 - 1, "the classic look keeps its text line and the warning under it: "
						+ skillBarHeight(width));
				classic = false;
			}
		}
		skillBarRows = SKILL_BAR_ROWS;
		warningLines = 0;
	}

	/**
	 * At 480x270 eight effect icons start 19 px left of where the stamina number would end: the bar keeps its place with the
	 * number under it, off the icons, and what is under it goes down by 5. At 640x400, with seven icons, and under two boss
	 * bars, which take the bar past the icons, the number stays beside the bar.
	 */
	private static void staminaNumberGoesUnderItsBar() {
		List<HudSpec> specs = coreSpecs();
		for (int bars = 0; bars <= 2; bars++) {
			for (int[] size : new int[][] {{480, SMALL_SCREEN, 8}, {480, SMALL_SCREEN, 7}, {640, 400, 8}}) {
				now = new Scenario(size[0], size[1], Power.HAMON, true, true, AttackIndicatorStatus.CROSSHAIR, true, size[2], 0, bars, false,
						Status.DEFAULT, false, Xp.NONE);
				HudFrameState frame = frame(now);
				HudPacker.Result packed = HudPacker.pack(frame, specs, HudSpec::visible, id -> false);
				HudBox at = packed.packed().get(CoreHudLayout.STAMINA);
				String where = " with " + bars + " boss bars and " + size[2] + " icons at " + size[0] + "x" + size[1] + ": " + at;
				boolean under = size[0] == 480 && size[2] == 8 && bars < 2;
				check(packed.compacted().equals(under ? Set.of(CoreHudLayout.STAMINA) : Set.of()), "the number's place" + where);
				check(!at.overlaps(frame.ref(HudRef.EFFECTS)), "the stamina bar and its number keep off the icons" + where);
				int top = bars == 0 ? 12 : frame.ref(HudRef.BOSS_BARS).bottom() + 1;
				check(at.y() == top && at.right() == (under ? 241 : 299) && at.h() == (under ? 21 : 16), "the stamina bar stays up" + where);
				check(packed.packed().get(CoreHudLayout.POWER_ENERGY).y() == at.bottom() + 1, "the energy bar right under it" + where);
			}
		}
	}

	// a quiet screen: each default box alone is clear of the vanilla boxes, so packing moves nothing there

	private static void defaultsAreClearAtRest(List<HudSpec> specs, Scenario scenario) {
		now = scenario;
		HudFrameState frame = frame(scenario);
		for (HudSpec spec : specs) {
			if (spec.stack() == null || !spec.visible()) {
				continue;
			}
			HudPacker.Result alone = HudPacker.pack(frame, List.of(spec), HudSpec::visible, id -> false);
			expect(!alone.pushed(spec.id()), spec.id() + " is pushed by a vanilla box on a quiet screen", scenario);
		}
	}

	// the witch's potion bar is drawn while the camera is on the witch: no hotbar, XP bar or ability HUD of the player

	private static void witchHotbarFits(int w, int h) {
		HudSpec witch = CoreHudLayout.template(CoreHudLayout.WITCH_HOTBAR).box(CoreHudLayout::witchHotbar).visible(() -> true).build();
		for (boolean rightArm : new boolean[] {true, false}) {
			for (Status status : Status.values()) {
				Scenario scenario = new Scenario(w, h, Power.NONE, false, false, AttackIndicatorStatus.OFF, rightArm, 0, 0, 0, false,
						status, false, Xp.NONE);
				HudFrameState frame = frame(scenario);
				HudPacker.Result packed = HudPacker.pack(frame, List.of(witch), HudSpec::visible, id -> false);
				check(packed.slotWinner().equals(witch.id()) && packed.hidesVanillaExperience(), "the witch's bar holds the XP slot");
				HudBox box = HudResolver.resolve(witch, witch.box(frame), null, packed, frame).screenBox();
				expect(box.x() >= 0 && box.right() <= w && box.bottom() <= h, "the witch's bar leaves the screen", scenario);
				expect(!box.overlaps(frame.ref(HudRef.ACTION_BAR)) && !box.overlaps(frame.ref(HudRef.CROSSHAIR)),
						"the witch's bar covers the action bar or the crosshair", scenario);
			}
		}
	}

	// the Resolve box holds the bar (31,12,32,16) with the kanji's ink frame, the ring's ink, the strip or the pips, and the
	// multiplier under them; the classic look's official ring and pips, and its multiplier over the kanji, in their own box

	private static void resolveBoxHoldsWhatItDraws() throws IOException {
		HudBox strip = CoreHudLayout.resolve(false);
		HudBox pips = CoreHudLayout.resolve(true);
		HudBox bar = new HudBox(31, 12, 32, 16);
		int frame = PowerHud.Resolve.KANJI_FRAME;
		HudBox kanji = new HudBox(bar.x() - frame, bar.y() - frame, bar.w() + 2 * frame, bar.h() + 2 * frame);
		HudBox ringInk = ringInk("textures/hud/v1/resolve/mode_ring.png", bar);
		check(ringInk.equals(HudBox.ofEdges(28, 1, 66, 39)), "the R775 ring's ink is 28..65 x 1..38: " + ringInk);
		for (HudBox box : List.of(strip, pips)) {
			check(holds(box, kanji) && holds(box, ringInk), "the Resolve box holds the framed kanji and the ring");
		}
		int stripY = bar.bottom() + ResolveLevelStrip.GAP;
		check(stripY == 30 && holds(strip, new HudBox(31, stripY, 32, ResolveLevelStrip.HEIGHT))
				&& holds(strip, new HudBox(32, stripY + ResolveLevelStrip.HEIGHT + 1, 30, 9)), "STRIP: the strip at y 30 and x1.25 at y 36");
		int pipsY = bar.bottom() + ResolvePips.Y;
		check(holds(pips, new HudBox(bar.x() + ResolvePips.x(0, 4), pipsY, ResolvePips.x(3, 4) + ResolvePips.CELL - 1, ResolvePips.CELL))
				&& holds(pips, new HudBox(32, 38, 30, 9)), "PIPS: the pips and x1.25 at y 38");
		HudBox classic = CoreHudLayout.resolve(false, true);
		check(classic.equals(CoreHudLayout.resolve(true, true)), "the classic look has the pips' box whatever the setting");
		check(holds(classic, bar) && holds(classic, ringInk("textures/hud/stand_resolve_mode_bar.png", bar))
				&& holds(classic, ringInk("textures/hud/stand_resolve/stand_resolve_stages_h.png", new HudBox(31, 28, 32, 16)))
				&& holds(classic, new HudBox(32, bar.y() - 8, 30, 9)),
				"the classic Resolve box holds the official kanji, ring and pips, and x1.25 at y 4");
		check(classic.bottom() < CoreHudLayout.CLASSIC_SKILL_BAR_Y, "the classic Resolve box leaves the skill bar its official row");
	}

	// where a mode ring's opaque pixels fall when PowerHud.Resolve centres it on the bar
	private static HudBox ringInk(String texture, HudBox bar) throws IOException {
		BufferedImage ring = ImageIO.read(Path.of("src/main/resources/assets/jojo_ripples", texture).toFile());
		int left = bar.x() + (bar.w() - ring.getWidth()) / 2;
		int top = bar.y() + (bar.h() - ring.getHeight()) / 2;
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
		for (int y = 0; y < ring.getHeight(); y++) {
			for (int x = 0; x < ring.getWidth(); x++) {
				if ((ring.getRGB(x, y) >>> 24) != 0) {
					minX = Math.min(minX, x);
					minY = Math.min(minY, y);
					maxX = Math.max(maxX, x);
					maxY = Math.max(maxY, y);
				}
			}
		}
		return HudBox.ofEdges(left + minX, top + minY, left + maxX + 1, top + maxY + 1);
	}

	private static boolean holds(HudBox outer, HudBox inner) {
		return inner.x() >= outer.x() && inner.y() >= outer.y() && inner.right() <= outer.right() && inner.bottom() <= outer.bottom();
	}

	private static void report(List<String> report, List<HudSpec> specs, Scenario scenario, String label) {
		now = scenario;
		HudFrameState frame = frame(scenario);
		HudPacker.Result packed = HudPacker.pack(frame, specs, HudSpec::visible, id -> false);
		for (HudSpec spec : specs) {
			if (!spec.visible()) {
				continue;
			}
			HudBox box = spec.box(frame);
			Placement.Fixed placement = HudResolver.resolve(spec, box, null, packed, frame);
			report.add(scenario.width() + "\t" + scenario.height() + "\t" + (scenario.rightArm() ? "right" : "left") + "\t"
					+ scenario.power() + "\t" + scenario.stand() + "\t" + label + "\t" + spec.id() + "\t" + text(box) + "\t"
					+ text(placement.screenBox()) + "\t" + placement.shown());
		}
		if (scenario.bossBars() > 0) {
			report.add(scenario.width() + "\t" + scenario.height() + "\t" + (scenario.rightArm() ? "right" : "left") + "\t"
					+ scenario.power() + "\t" + scenario.stand() + "\t" + label + "\t" + BOSS_BAR_ROWS + "\t"
					+ text(frame.ref(HudRef.BOSS_BARS)) + "\t" + text(frame.ref(HudRef.BOSS_BARS)) + "\ttrue");
		}
	}

	private static String text(HudBox box) {
		return box.x() + "," + box.y() + "," + box.w() + "," + box.h();
	}

	private static void expect(boolean condition, String message, Scenario scenario) {
		checks++;
		if (!condition) {
			fail(message + " at " + scenario.width() + "x" + scenario.height(), scenario.toString());
		}
	}

	private static void fail(String key, String detail) {
		failures++;
		FIRST_FAILURES.putIfAbsent(key, detail);
		FAILURE_COUNTS.merge(key, 1, Integer::sum);
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
