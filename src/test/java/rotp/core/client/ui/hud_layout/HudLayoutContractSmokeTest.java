package rotp.core.client.ui.hud_layout;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;
import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.AttackIndicatorStatus;
import rotp.core.client.ui.hud_power.BarReadout;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.hud_power.ResolveLevelStrip;
import rotp.core.client.ui.hud_power.ResolvePips;
import rotp.core.config.client.StandToggle;

/**
 * The core's default HUD layout: every core element in its sample state at its largest box, at the owner's 640x400 and the
 * six sizes of the design's call 7, over every power, Stand, Resolve layout, attack indicator, arm, effect and boss bar
 * count, offhand, status column height, air and XP slot holder. No two shown elements share a pixel, none covers a vanilla
 * box, none leaves the screen, except the pairs allowed below with their reason and case. Also: each default box is clear of the
 * vanilla boxes on a quiet screen, an element that comes and goes in seconds never moves one that stays, the boss bars move
 * only right and only as far as they may, and the Resolve box holds what the bar draws. The classic look's boxes keep the
 * same rules over fewer cases (classicLookKeepsTheContract). On the owner's screen both looks hold the core's elements with
 * the add-ons' in the top band, everything a player can have at once, and on a 1080p one the top band holds
 * (ownerScreenHoldsEverything); in every scene the top band stays above the crosshair. Writes build/reports/hud-layout/defaults.tsv and owner-640.tsv for review.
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

		@Override
		public String toString() {
			return width + "x" + height + " " + power + (stand ? "+stand" : "") + (pips ? " pips" : " strip") + " " + indicator
					+ (rightArm ? " right-arm" : " left-arm") + " effects " + beneficial + "+" + harmful + " boss " + bossBars
					+ (offhand ? " offhand" : "") + " " + status + (underwater ? " underwater" : "") + " xp " + xp
					+ (classic ? " classic" : "") + context;
		}
	}

	private static final int[][] EFFECTS = {{0, 0}, {3, 2}, {8, 0}};
	private static final int[] BOSS_BARS = {0, 1, 2, 3};
	private static final int SKILL_BAR_WIDTH = 201;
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
	private static final Set<String> TRANSIENT = Set.of(CoreHudLayout.STAND_TOGGLES, CoreHudLayout.NOTIFICATIONS,
			CoreHudLayout.HAMON_TRAINING, CoreHudLayout.HAMON_EXERCISE_DONE, SPIN_PROGRESS);
	private static final Set<String> MESSAGE_LINES = Set.of(CoreHudLayout.SUNSET_CLOCK, CoreHudLayout.HAMON_EXERCISE_DONE);
	/** TWOH's overtime bars as the migration registers them: boss-bar rows under vanilla's. */
	private static final String OVERTIME_BARS = "rotp_twoh:overtime_bars";
	private static final Set<String> BOSS_ROWS = Set.of(BOSS_BAR_ROWS, OVERTIME_BARS);
	private static final List<String> COLUMN = List.of(CoreHudLayout.STAMINA, CoreHudLayout.POWER_ENERGY, CoreHudLayout.STAND_RANGE,
			CoreHudLayout.STAND_TOGGLES, CoreHudLayout.SKILL_BAR);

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
	/** The owner's screen pass: no overlap of the column and the boss bars is allowed. */
	private static boolean strictColumn;
	/**
	 * The skill bar as PowerHudControlsElement builds it: this many key rows over the bar's line with its text line, and,
	 * in the owner's screen pass, {@link #warningLines} under them.
	 */
	private static int skillBarRows = SKILL_BAR_ROWS;
	private static int warningLines;
	/** The packing of the scenario {@link #run} checks. */
	private static HudPacker.Result lastPacked;
	/** What the owner's screen pass adds to a scenario's name. */
	private static String context = "";
	private static int rangeWidth;
	private static int readoutWidth;
	private static int sunsetWidth;
	private static int noticeWidth;
	private static int statWidth;
	private static int doneWidth;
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
		bossBarsClearTheColumn(specs);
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
		List<String> owner = ownerScreenHoldsEverything();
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
	// (a 1080p screen's automatic GUI scale) for the top band

	/** One Stand: a plain one, or one whose add-on hangs its own element in the top-left column. */
	enum OwnerStand { NONE, PLAIN, TWOH, CHOCOLATE_DISCO, TOMB_OF_THE_BOOM, TUBULAR_BELLS }

	/** An add-on's player power instead of one of the core's four, with its own bar in the top-left column. */
	enum AddonPower { NONE, SPIN, ULTIMATE_LIFEFORM, SPEEDWAGON }

	private static final int[][] OWNER_EFFECTS = {{0, 0}, {1, 0}, {3, 2}, {6, 0}, {8, 0}, {8, 8}};
	private static final String LEDGER = "rotp_sugarmountain:sunset_ledger";
	/** What the 480x270 pass checks against one another (topBandHolds). */
	private static final Set<String> TOP_BAND_RIGHT = Set.of(OVERTIME_BARS, LEDGER, EFFECTS_ROWS, BOSS_BAR_ROWS);
	/**
	 * TWOH's widest overtime title in each language it ships, a Dark Dimension row with a five-digit cost: en_us's, which
	 * every language TWOH does not ship shows, and zh_cn's (zh_tw's is as wide).
	 */
	private static final String[][] OVERTIME_TITLES = {
			{"en_us", "Dark Dimension \u00b7 12,345/s now \u00d70.1 \u00b7 120s left"},
			{"zh_cn", "\u9ed1\u6697\u7ef4\u5ea6\u8d85\u65f6 \u00b7 \u6bcf\u79d2 12,345 \u00d70.1 \u00b7 \u5269 120 \u79d2"}};
	private static OwnerStand ownerStand = OwnerStand.NONE;
	private static AddonPower addonPower = AddonPower.NONE;
	private static int progressRows;
	private static boolean hostEye;
	private static boolean ledger;
	private static String overtimeTitle = OVERTIME_TITLES[0][1];

	/**
	 * At 640x400 in both looks: each Stand with each player power (one at a time), Spin's progress rows, the Stand's range
	 * and toggles, no boss bar to three and 0 to 2 of TWOH's overtime rows with their titles in each language TWOH ships,
	 * the effect icons from none to two full rows, the Killer Queen eye and the Sugar Mountain ledger, the bar numbers on
	 * and off, the skill bar at its real size (TWOH's three key rows, two for the others, the bar's line with its text line)
	 * with no warning under it to two: the main rules, with no overlap allowed between the column and the boss bars. The
	 * same scenes at 480x270 for the top band (topBandHolds). Returns the placed boxes of the review frames' scenes.
	 */
	private static List<String> ownerScreenHoldsEverything() {
		long before = checks;
		List<String> report = new ArrayList<>();
		report.add("look\tid\tdefault\tplaced");
		strictColumn = true;
		int scenes = ownerScenes(640, 400, HudLayoutContractSmokeTest::run);
		int small = ownerScenes(480, 270, HudLayoutContractSmokeTest::topBandHolds);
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
		strictColumn = false;
		System.out.println("Owner's screen 640x400: " + scenes + " scenes in both looks; at 480x270 the top band in " + small
				+ " (in " + fullScreens + " of them a top-centre member found the screen full); " + (checks - before) + " checks");
		return report;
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
		report.add(name + "\t" + BOSS_BAR_ROWS + "\t" + text(frame.ref(HudRef.BOSS_BARS)) + "\t" + text(packed.bossBars()));
		report.add(name + "\t" + EFFECTS_ROWS + "\t" + text(frame.ref(HudRef.EFFECTS)) + "\t" + text(frame.ref(HudRef.EFFECTS)));
	}

	/** The owner pass's scenes at one size, in both looks, each checked by {@code check}. */
	private static int ownerScenes(int width, int height, BiConsumer<List<HudSpec>, Scenario> check) {
		int scenes = 0;
		for (boolean look : new boolean[] {false, true}) {
			classic = look;
			List<HudSpec> specs = new ArrayList<>(coreSpecs());
			specs.addAll(addonSpecs(look));
			for (OwnerStand stand : OwnerStand.values()) {
				for (Power power : Power.values()) {
					for (AddonPower addon : AddonPower.values()) {
						if (power != Power.NONE && addon != AddonPower.NONE) {
							continue;
						}
						for (int rows = 0; rows <= (addon == AddonPower.SPIN ? 3 : 0); rows++) {
							for (int column = 0; column < (stand == OwnerStand.NONE ? 1 : 4); column++) {
								for (int bars = 0; bars <= 3; bars++) {
									for (int overtime = 0; overtime <= (stand == OwnerStand.TWOH ? 2 : 0); overtime++) {
										for (String[] title : overtime == 0 ? new String[][] {OVERTIME_TITLES[0]} : OVERTIME_TITLES) {
											for (int[] effects : OWNER_EFFECTS) {
												for (int extras = 0; extras < 4; extras++) {
													for (boolean numbers : look ? new boolean[] {true} : new boolean[] {true, false}) {
														for (int warnings = 0; warnings <= 2; warnings++) {
															ownerStand = stand;
															addonPower = addon;
															progressRows = rows;
															rangeShown = (column & 1) != 0;
															togglesShown = (column & 2) != 0;
															overtimeRows = overtime;
															overtimeTitle = title[1];
															hostEye = (extras & 1) != 0;
															ledger = (extras & 2) != 0;
															numbersShown = numbers;
															// TWOH's three key rows as LIVE-A shows them (the mouse buttons and its own key), two for the others
															skillBarRows = stand == OwnerStand.TWOH ? 3 : 2;
															warningLines = warnings;
															context = " " + stand + " " + addon + " rows " + rows + (rangeShown ? " range" : "")
																	+ (togglesShown ? " toggles" : "") + " overtime " + overtime
																	+ (overtime > 0 ? " " + title[0] : "") + (hostEye ? " eye" : "")
																	+ (ledger ? " ledger" : "") + (numbers ? "" : " numbers-off")
																	+ " skill bar " + skillBarHeight();
															check.accept(specs, new Scenario(width, height, power, stand != OwnerStand.NONE, true,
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
		return scenes;
	}

	/**
	 * The add-ons' elements of the top band as they register them (each add-on's own test pins its box), their texts the
	 * wider of en_us and zh_cn at 6 px an ASCII glyph and 9 a CJK one: Spin's bar with its number's room (rotp_spin:energy)
	 * and its progress rows (rotp_spin:progress), the Ultimate Lifeform's and Speedwagon's bars, TWOH's soul row and
	 * overtime rows, the text lines Chocolate Disco, Tomb of the Boom and Tubular Bells hang at (251, 28), the Killer Queen
	 * eye under the boss bars and the Sugar Mountain ledger on the effect icons' first row.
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
		// SpeedwagonEnergyHud.box: "Speedwagon" and its number over a 92 x 7 bar
		specs.add(addon("rotp_sp:speedwagon_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				frame -> new HudBox(81, 28, Math.max(92, width("Speedwagon") + (numbersShown ? BarReadout.GAP + readoutWidth : 0)),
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
		// SunsetHud.box: right-aligned on the first effect row, "Sunset in 05:20, unspent rewards 2"
		specs.add(HudSpec.builder(LEDGER, "rotp_sugarmountain").anchor(HudAnchor.TOP_RIGHT)
				.stack(HudStack.TOP_RIGHT, HudTier.PERSISTENT).box(frame -> {
					int text = width("Sunset in 05:20, unspent rewards 2");
					return new HudBox(frame.width() - 1 - text, 1, text, 9);
				}).visible(() -> ledger).build());
		return specs;
	}

	private static HudSpec addon(String id, HudStack stack, HudTier tier, HudBoxSource box, BooleanSupplier visible) {
		return HudSpec.builder(id, id.substring(0, id.indexOf(':'))).anchor(HudAnchor.TOP_LEFT).stack(stack, tier).box(box)
				.visible(visible).build();
	}

	// sample texts: the widest of en_us and zh_cn, 6 px an ASCII glyph and 9 a CJK one

	private static void measureTexts() throws IOException {
		List<JsonObject> langs = List.of(lang("en_us"), lang("zh_cn"));
		for (JsonObject lang : langs) {
			int distance = width("12.34 m");
			rangeWidth = Math.max(rangeWidth, Math.max(distance, width(format(lang, "jojo_ripples.overlay.stand_strength", "99.99%"))));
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
		check(rangeWidth > 0 && sunsetWidth > 0 && noticeWidth > 0 && statWidth > 0 && doneWidth > 0, "sample texts found");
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
		specs.add(CoreHudLayout.template(CoreHudLayout.SKILL_BAR).box(frame -> CoreHudLayout.skillBar(SKILL_BAR_WIDTH, skillBarHeight(), look))
				.reserved(frame -> CoreHudLayout.skillBarReserved(skillBarHeight(), look)).visible(anyPower).build());
		specs.add(spec(CoreHudLayout.POWER_ICON, frame -> CoreHudLayout.powerIcon(), anyPower));
		// the classic look draws only the official pips (PowerHud.Resolve.pipsLayout)
		specs.add(spec(CoreHudLayout.RESOLVE, frame -> CoreHudLayout.resolve(look || now.pips(), look), stand));
		// the R775 look's stamina bar packs with its number's room (PowerHud.Stamina.occupiedBox); the classic one has none
		specs.add(spec(CoreHudLayout.STAMINA, frame -> look ? CoreHudLayout.stamina(false, true)
				: CoreHudLayout.staminaReserved(numbersShown ? readoutWidth : 0), stand));
		// the classic energy bar takes the stamina bar's row, or the row under it while that shows (PowerHud.placeClassicRows)
		specs.add(spec(CoreHudLayout.POWER_ENERGY, frame -> look ? CoreHudLayout.classicEnergy(energy(now.power()), now.stand())
				: CoreHudLayout.energy(energy(now.power())), () -> now.power() != Power.NONE));
		specs.add(spec(CoreHudLayout.STAND_RANGE, frame -> CoreHudLayout.standRange(rangeWidth, true, look), () -> now.stand() && rangeShown));
		specs.add(spec(CoreHudLayout.STAND_TOGGLES, frame -> look ? CoreHudLayout.classicStandToggles(toggles,
						now.anyPower() ? CoreHudLayout.skillBar(SKILL_BAR_WIDTH, skillBarHeight(), true).bottom() : -1)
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
		// a puppet's timer is the same gauge in the same slot and never shows with it: the two take turns with the main arm
		specs.add(spec(CoreHudLayout.SOUL_TIMER, CoreHudLayout::soulTimer, () -> now.xp() == Xp.SOUL && now.rightArm()));
		specs.add(spec(CoreHudLayout.PUPPET_GRIP, CoreHudLayout::puppetGrip, () -> now.xp() == Xp.SOUL && !now.rightArm()));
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
	 * PowerHudControlsElement: each key row 22, the bar's line 8 under them and 22 tall, its text line (the classic switch
	 * hint, or the number keys while selecting) 11, and the warnings 4 under all that, 16 each (occupiedBox).
	 */
	static int skillBarHeight() {
		int controls = skillBarRows * 22 + 8 + 22 + 11;
		return warningLines > 0 ? controls + 4 + 16 * warningLines : controls;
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
		HudBox bossBars = scenario.bossBars() == 0 ? null
				: HudBox.ofEdges(scenario.width() / 2 - 91, 3, scenario.width() / 2 + 91, 12 + 19 * (scenario.bossBars() - 1) + 5);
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
				CoreHudLayout.STAND_SPEED)) {
			allow(CoreHudLayout.OUT_OF_BREATH, other, "a 15-tick burst over the crosshair");
		}
		for (String xp : List.of(CoreHudLayout.STAND_EXP, CoreHudLayout.STAND_VIRUS_XP)) {
			for (String column : List.of(STATUS_LEFT, STATUS_RIGHT)) {
				allow(xp, column, "the number over the XP bar stands between the status columns as vanilla's level does; "
						+ "the box spans the bar's width");
			}
		}
		for (String member : COLUMN) {
			for (String rows : BOSS_ROWS) {
				allow(member, rows, "the boss bars went right as far as they may, to the screen's edge or 4 short of the effect "
						+ "icons on their rows, and still reach the right end of the bars' column left of them, which keeps its place "
						+ "because going down under them would take the column onto what lies under it (a 480x270 screen)",
						HudLayoutContractSmokeTest::columnHeldBesideBars);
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

	/**
	 * The bars at their limit, the member starting left of where vanilla draws the bars' stack, and the column with no room
	 * under them above what lies under it (HudStackSmokeTest proves that choice); never on the owner's screen.
	 */
	private static boolean columnHeldBesideBars(Scenario scenario, Drawn a, Drawn b) {
		Drawn member = COLUMN.contains(a.id()) ? a : b;
		HudBox bars = (member == a ? b : a).box();
		HudBox start = lastPacked.defaults().get(member.id());
		HudBox effects = frame(scenario).ref(HudRef.EFFECTS);
		int limit = scenario.width();
		if (!effects.isEmpty() && effects.y() < bars.bottom() && bars.y() < effects.bottom()) {
			limit = Math.min(limit, effects.x() - HudPacker.BOSS_BAR_CLEARANCE);
		}
		return !strictColumn && bars.right() >= limit && start != null && start.x() < bars.x() - lastPacked.bossBarShift();
	}

	/** Clearing the other box would take the line over the action bar past the packer's reach, over the crosshair. */
	private static boolean heldUnderCrosshair(Scenario scenario, Drawn a, Drawn b) {
		Drawn line = MESSAGE_LINES.contains(a.id()) ? a : b;
		Drawn other = line == a ? b : a;
		int reach = HudPacker.reach(HudStack.MESSAGES, frame(scenario));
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
		lastPacked = packed;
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
		for (int i = 0; i < mods.size(); i++) {
			Drawn a = mods.get(i);
			for (int j = i + 1; j < mods.size(); j++) {
				overlap(a, mods.get(j), scenario);
			}
			for (Drawn b : vanilla) {
				overlap(a, b, scenario);
			}
		}
		topBandAboveCrosshair(specs, shown, frame, scenario, Set.of(HudStack.TOP_CENTRE, HudStack.TOP_RIGHT));
		bossStackMovesOnlyRight(frame, packed, scenario);
		// the boss-bar stack follows the toggles: only while they would collide does it stand aside (ruling R775-4)
		HudPacker.Result steady = HudPacker.pack(frame, specs, spec -> spec.visible() && !TRANSIENT.contains(spec.id()), id -> false);
		Map<String, HudBox> withoutTransient = placed(specs, frame, steady);
		withoutTransient.forEach((id, box) -> expect(TRANSIENT.contains(id) || BOSS_ROWS.contains(id) || box.equals(shown.get(id)),
				id + " moves when an element that comes and goes in seconds shows", scenario));
	}

	/**
	 * At 480x270 (a 1080p screen's automatic GUI scale) with the owner's set: the top band holds. TWOH's rows and the ledger
	 * cover neither the effect icons, the boss bars nor each other, the top right stays above the crosshair, the top
	 * centre's other members fit (topCentreFits) and the boss-bar stack moves only right. What else the whole set overflows
	 * at this size is outside this pass.
	 */
	private static void topBandHolds(List<HudSpec> specs, Scenario scenario) {
		now = scenario;
		HudFrameState frame = frame(scenario);
		HudPacker.Result packed = HudPacker.pack(frame, specs, HudSpec::visible, id -> false);
		lastPacked = packed;
		List<Drawn> mods = new ArrayList<>();
		Map<String, HudBox> shown = placed(specs, frame, packed);
		shown.forEach((id, box) -> {
			if (TOP_BAND_RIGHT.contains(id)) {
				mods.add(new Drawn(id, box));
			}
		});
		List<Drawn> vanilla = new ArrayList<>();
		for (Drawn box : vanillaBoxes(frame, packed, scenario)) {
			if (TOP_BAND_RIGHT.contains(box.id())) {
				vanilla.add(box);
			}
		}
		for (int i = 0; i < mods.size(); i++) {
			for (int j = i + 1; j < mods.size(); j++) {
				overlap(mods.get(i), mods.get(j), scenario);
			}
			for (Drawn box : vanilla) {
				overlap(mods.get(i), box, scenario);
			}
		}
		topCentreFits(specs, shown, frame, packed, scenario);
		topBandAboveCrosshair(specs, shown, frame, scenario, Set.of(HudStack.TOP_RIGHT));
		bossStackMovesOnlyRight(frame, packed, scenario);
	}

	/**
	 * At 480x270, the top centre's members other than the boss-bar rows, which the crosshair may send aside: each covers
	 * nothing of vanilla's nor of the stacks packed before it or beside it (the bottom-left corner and the lines over the
	 * action bar pack after it and keep off it themselves) and reaches no crosshair, unless no place of its size on the
	 * screen, no higher than its own place, is free of everything drawn there, as the packer keeps its room (a skill bar's
	 * reserved width), and off the crosshair: the screen is full ({@link #fullScreens}).
	 */
	private static void topCentreFits(List<HudSpec> specs, Map<String, HudBox> shown, HudFrameState frame,
			HudPacker.Result packed, Scenario scenario) {
		HudBox crosshair = HudPacker.crosshairArea(frame);
		List<Drawn> vanilla = vanillaBoxes(frame, packed, scenario);
		for (HudSpec spec : specs) {
			HudBox box = shown.get(spec.id());
			if (box == null || spec.stack() != HudStack.TOP_CENTRE || spec.bossBarRows()) {
				continue;
			}
			Drawn member = new Drawn(spec.id(), box);
			List<Drawn> before = new ArrayList<>(vanilla);
			List<Drawn> reserved = new ArrayList<>(vanilla);
			for (HudSpec other : specs) {
				HudBox at = shown.get(other.id());
				if (at == null || other == spec) {
					continue;
				}
				reserved.add(new Drawn(other.id(), packed.packed().getOrDefault(other.id(), at)));
				if (other.stack() != HudStack.BOTTOM_LEFT && other.stack() != HudStack.MESSAGES) {
					before.add(new Drawn(other.id(), at));
				}
			}
			checks++;
			Drawn covered = null;
			for (Drawn other : before) {
				if (covered == null && covers(member, other, scenario)) {
					covered = other;
				}
			}
			boolean reaches = HudPacker.reachesCrosshair(box, crosshair);
			if (covered == null && !reaches) {
				continue;
			}
			HudBox room = room(box, packed.defaults().get(spec.id()).y(), reserved, crosshair, frame);
			if (room == null) {
				fullScreens++;
			}
			else {
				fail(spec.id() + (reaches ? " reaches the crosshair" : " covers " + covered.id()) + " with room free at "
						+ scenario.width() + "x" + scenario.height(), scenario + ": " + box + ", free at " + room);
			}
		}
	}

	/** Scenes where a top-centre member found no free place of its size on the 480x270 screen. */
	private static int fullScreens;

	/**
	 * A place of the box's size on the screen, no higher than {@code top}, that covers none of {@code boxes} nor the top
	 * centre's gap under them and reaches no crosshair, or null.
	 */
	@Nullable
	private static HudBox room(HudBox box, int top, List<Drawn> boxes, HudBox crosshair, HudFrame frame) {
		for (int y = top; y + box.h() <= frame.height(); y++) {
			for (int x = 0; x + box.w() <= frame.width(); x++) {
				HudBox at = box.at(x, y);
				if (HudPacker.reachesCrosshair(at, crosshair)) {
					continue;
				}
				boolean free = true;
				for (Drawn other : boxes) {
					HudBox o = other.box();
					if (!o.isEmpty() && at.overlaps(new HudBox(o.x(), o.y(), o.w(), o.h() + HudStack.TOP_CENTRE.gap()))) {
						free = false;
						break;
					}
				}
				if (free) {
					return at;
				}
			}
		}
		return null;
	}

	/** The top band stays above the crosshair: a member of the {@code stacks} over its area ends above it. */
	private static void topBandAboveCrosshair(List<HudSpec> specs, Map<String, HudBox> shown, HudFrame frame,
			Scenario scenario, Set<HudStack> stacks) {
		HudBox crosshair = HudPacker.crosshairArea(frame);
		for (HudSpec spec : specs) {
			HudBox box = shown.get(spec.id());
			if (box != null && spec.stack() != null && stacks.contains(spec.stack())) {
				expect(!HudPacker.reachesCrosshair(box, crosshair),
						spec.id() + " reaches the crosshair with " + scenario.bossBars() + " boss bars", scenario);
			}
		}
	}

	private static void bossStackMovesOnlyRight(HudFrameState frame, HudPacker.Result packed, Scenario scenario) {
		HudBox rowsStart = packed.defaults().get(OVERTIME_BARS);
		if (scenario.bossBars() > 0 || rowsStart != null) {
			// the stack: vanilla's bars and the rows under them where vanilla puts them, the rows under the effect icons they
			// would reach there, all moved right as one
			HudBox effects = frame.ref(HudRef.EFFECTS);
			HudBox vanillaBars = frame.ref(HudRef.BOSS_BARS);
			HudBox rows = rowsStart == null ? HudBox.EMPTY : packed.packed().get(OVERTIME_BARS);
			int shift = packed.bossBarShift();
			if (rowsStart != null) {
				int down = rows.y() - rowsStart.y();
				expect(rows.x() == rowsStart.x() + shift && rows.w() == rowsStart.w() && rows.h() == rowsStart.h() && down >= 0
						&& (down == 0 || rowsStart.overlaps(effects)), "the overtime rows move other than right and off the effect icons",
						scenario);
			}
			HudBox where = rowsStart == null ? vanillaBars : vanillaBars.union(rows.moved(-shift, 0));
			HudBox drawn = packed.bossBars();
			expect(drawn.equals(where.moved(shift, 0)) && shift >= 0, "the boss bars move other than right", scenario);
			expect(drawn.right() <= scenario.width(), "the boss bars leave the screen", scenario);
			expect(!drawn.overlaps(effects) || where.overlaps(effects), "the boss bars move onto the effect icons", scenario);
		}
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

	private static void overlap(Drawn a, Drawn b, Scenario scenario) {
		checks++;
		if (covers(a, b, scenario)) {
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
		if (scenario.bossBars() > 0) {
			boxes.add(new Drawn(BOSS_BAR_ROWS, frame.ref(HudRef.BOSS_BARS).moved(packed.bossBarShift(), 0)));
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

	// the owner's case: the Stand's toggles (or its range) and an energy bar under 1 to 3 boss bars, vanilla's or TWOH's; where
	// the screen's edge stops the bars short of the column, what of it they still lie on goes down under them, at 480x270 only
	// what starts within their span where the whole column would reach what lies under it: there the stamina number keeps its
	// place by their left end

	private static void bossBarsClearTheColumn(List<HudSpec> specs) {
		List<HudSpec> withOvertime = new ArrayList<>(specs);
		withOvertime.add(HudSpec.builder(OVERTIME_BARS, "rotp_twoh").anchor(HudAnchor.TOP_CENTRE)
				.stack(HudStack.TOP_CENTRE, HudTier.INLINE).bossBarRows()
				.box(frame -> new HudBox(frame.width() / 2 - 91, 3, 182, overtimeRows * 19 - 5)).visible(() -> overtimeRows > 0).build());
		int togglesRight = CoreHudLayout.standToggles(StandToggle.values().length).right();
		int rangeRight = CoreHudLayout.standRange(rangeWidth, true).right();
		List<String> seen = new ArrayList<>();
		for (int[] size : new int[][] {{640, 400}, {480, 270}}) {
			for (boolean range : new boolean[] {false, true}) {
				rangeShown = range;
				for (int bars = 1; bars <= 3; bars++) {
					for (boolean twoh : new boolean[] {false, true}) {
						overtimeRows = twoh ? bars : 0;
						Scenario scenario = new Scenario(size[0], size[1], Power.HAMON, true, true, AttackIndicatorStatus.CROSSHAIR, true,
								0, 0, twoh ? 0 : bars, false, Status.DEFAULT, false, Xp.NONE);
						now = scenario;
						run(withOvertime, scenario);
						HudFrameState frame = frame(scenario);
						HudPacker.Result packed = HudPacker.pack(frame, withOvertime, HudSpec::visible, id -> false);
						Map<String, HudBox> shown = placed(withOvertime, frame, packed);
						check(shown.containsKey(CoreHudLayout.STAND_TOGGLES) && shown.containsKey(CoreHudLayout.POWER_ENERGY)
								&& shown.containsKey(CoreHudLayout.STAND_RANGE) == range, "the toggles and the energy bar shown");
						HudBox stack = twoh ? shown.get(OVERTIME_BARS) : packed.bossBars();
						check(stack.equals(packed.bossBars()), "the overtime bars are the boss-bar stack: " + stack);
						int columnRight = range ? Math.max(rangeRight, togglesRight) : togglesRight;
						int barsLeft = size[0] / 2 - 91;
						int edge = size[0] - (barsLeft + 182);
						int wide = Math.min(edge, columnRight + HudPacker.BOSS_BAR_CLEARANCE - barsLeft);
						check(packed.bossBarShift() == wide, scenario + ": the boss bars move " + packed.bossBarShift() + ", not " + wide);
						List<String> wentUnder = new ArrayList<>();
						List<String> held = new ArrayList<>();
						for (String id : COLUMN) {
							HudBox member = shown.get(id);
							HudBox start = packed.defaults().get(id);
							if (member != null && member.overlaps(stack)) {
								// only at 480, where going down would take the column onto what lies under it
								check(size[0] == 480 && member.equals(start) && start.x() < stack.x() - packed.bossBarShift(),
										scenario + ": " + id + " " + member + " under the boss bars " + stack);
								held.add(id.substring(id.indexOf(':') + 1));
							}
							if (member != null && start != null && start.overlaps(stack) && member.y() >= stack.bottom()) {
								wentUnder.add(id.substring(id.indexOf(':') + 1));
							}
						}
						check(size[0] == 640 ? wentUnder.isEmpty() && held.isEmpty()
										: wentUnder.contains("stand_toggles") && (held.isEmpty() || held.equals(List.of("stamina"))),
								scenario + ": the column under the bars at " + size[0] + ": " + wentUnder + ", beside them " + held);
						String line = size[0] + "x" + size[1] + (range ? " range" : " toggles") + " " + packed.bossBarShift() + " px"
								+ (wentUnder.isEmpty() ? "" : ", under them " + String.join(" ", wentUnder))
								+ (held.isEmpty() ? "" : ", their left end on " + String.join(" ", held));
						if (!seen.contains(line)) {
							seen.add(line);
						}
					}
				}
			}
		}
		rangeShown = true;
		overtimeRows = 0;
		System.out.println("Boss bars moved right (1 to 3 bars, vanilla's or TWOH's, no effects): " + String.join("; ", seen));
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
					+ text(frame.ref(HudRef.BOSS_BARS)) + "\t" + text(packed.bossBars()) + "\ttrue");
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
