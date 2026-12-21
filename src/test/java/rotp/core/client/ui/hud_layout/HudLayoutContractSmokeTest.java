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
import java.util.function.BooleanSupplier;

import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.AttackIndicatorStatus;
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
 * same rules over fewer cases (classicLookKeepsTheContract). Writes
 * build/reports/hud-layout/defaults.tsv for review.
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
					+ (offhand ? " offhand" : "") + " " + status + (underwater ? " underwater" : "") + " xp " + xp;
		}
	}

	private static final int[][] EFFECTS = {{0, 0}, {3, 2}, {8, 0}};
	private static final int[] BOSS_BARS = {0, 1, 2, 3};
	private static final int SKILL_BAR_WIDTH = 201;
	private static final int SKILL_BAR_HEIGHT = 3 * 22 + 11;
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
	private static final Set<String> TRANSIENT = Set.of(CoreHudLayout.STAND_TOGGLES, CoreHudLayout.NOTIFICATIONS,
			CoreHudLayout.HAMON_TRAINING, CoreHudLayout.HAMON_EXERCISE_DONE);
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
	private static int overtimeRows;
	private static int rangeWidth;
	private static int sunsetWidth;
	private static int noticeWidth;
	private static int statWidth;
	private static int doneWidth;
	private static long checks;
	private static long failures;
	private static final Map<String, String> FIRST_FAILURES = new LinkedHashMap<>();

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
		Path out = Path.of("build", "reports", "hud-layout", "defaults.tsv");
		Files.createDirectories(out.getParent());
		Files.write(out, report, StandardCharsets.UTF_8);
		if (failures > 0) {
			FIRST_FAILURES.forEach((key, scenario) -> System.out.println("FAIL " + key + " (first at " + scenario + ")"));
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
		}
		check(rangeWidth > 0 && sunsetWidth > 0 && noticeWidth > 0 && statWidth > 0 && doneWidth > 0, "sample texts found");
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
		specs.add(CoreHudLayout.template(CoreHudLayout.SKILL_BAR).box(frame -> CoreHudLayout.skillBar(SKILL_BAR_WIDTH, SKILL_BAR_HEIGHT, look))
				.reserved(frame -> CoreHudLayout.skillBarReserved(SKILL_BAR_HEIGHT, look)).visible(anyPower).build());
		specs.add(spec(CoreHudLayout.POWER_ICON, frame -> CoreHudLayout.powerIcon(), anyPower));
		// the classic look draws only the official pips (PowerHud.Resolve.pipsLayout)
		specs.add(spec(CoreHudLayout.RESOLVE, frame -> CoreHudLayout.resolve(look || now.pips(), look), stand));
		specs.add(spec(CoreHudLayout.STAMINA, frame -> CoreHudLayout.stamina(false, look), stand));
		// the classic energy bar takes the stamina bar's row, or the row under it while that shows (PowerHud.placeClassicRows)
		specs.add(spec(CoreHudLayout.POWER_ENERGY, frame -> look ? CoreHudLayout.classicEnergy(energy(now.power()), now.stand())
				: CoreHudLayout.energy(energy(now.power())), () -> now.power() != Power.NONE));
		specs.add(spec(CoreHudLayout.STAND_RANGE, frame -> CoreHudLayout.standRange(rangeWidth, true, look), () -> now.stand() && rangeShown));
		int skillBarBottom = CoreHudLayout.skillBar(SKILL_BAR_WIDTH, SKILL_BAR_HEIGHT, true).bottom();
		specs.add(spec(CoreHudLayout.STAND_TOGGLES, frame -> look ? CoreHudLayout.classicStandToggles(toggles, now.anyPower() ? skillBarBottom : -1)
				: CoreHudLayout.standToggles(toggles), stand));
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
						+ "icons on their rows, and the column still reaches them; neither moves down (ruling R775-4)",
						HudLayoutContractSmokeTest::barsAtTheirLimit);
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

	/** Clearing the other box would take the line over the action bar past the packer's reach, over the crosshair. */
	private static boolean heldUnderCrosshair(Scenario scenario, Drawn a, Drawn b) {
		Drawn line = MESSAGE_LINES.contains(a.id()) ? a : b;
		Drawn other = line == a ? b : a;
		int reach = HudPacker.reach(HudStack.MESSAGES, frame(scenario));
		return other.box().y() - HudStack.MESSAGES.gap() - line.box().h() < reach;
	}

	/** The boss-bar stack's right end is at the screen's edge, or the clearance short of the effect icons on its rows. */
	private static boolean barsAtTheirLimit(Scenario scenario, Drawn a, Drawn b) {
		HudBox bars = (BOSS_ROWS.contains(a.id()) ? a : b).box();
		HudBox effects = frame(scenario).ref(HudRef.EFFECTS);
		int limit = scenario.width();
		if (!effects.isEmpty() && effects.y() < bars.bottom() && bars.y() < effects.bottom()) {
			limit = Math.min(limit, effects.x() - HudPacker.BOSS_BAR_CLEARANCE);
		}
		return bars.right() >= limit;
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
		for (int i = 0; i < mods.size(); i++) {
			Drawn a = mods.get(i);
			for (int j = i + 1; j < mods.size(); j++) {
				overlap(a, mods.get(j), scenario);
			}
			for (Drawn b : vanilla) {
				overlap(a, b, scenario);
			}
		}
		if (scenario.bossBars() > 0) {
			HudBox where = frame.ref(HudRef.BOSS_BARS);
			HudBox drawn = packed.bossBars();
			expect(drawn.equals(where.moved(drawn.x() - where.x(), 0)) && drawn.x() >= where.x(), "the boss bars move other than right",
					scenario);
			expect(drawn.right() <= w, "the boss bars leave the screen", scenario);
			HudBox effects = frame.ref(HudRef.EFFECTS);
			expect(!drawn.overlaps(effects) || where.overlaps(effects), "the boss bars move onto the effect icons", scenario);
		}
		// the boss-bar stack follows the toggles: only while they would collide does it stand aside (ruling R775-4)
		HudPacker.Result steady = HudPacker.pack(frame, specs, spec -> spec.visible() && !TRANSIENT.contains(spec.id()), id -> false);
		Map<String, HudBox> withoutTransient = placed(specs, frame, steady);
		withoutTransient.forEach((id, box) -> expect(TRANSIENT.contains(id) || BOSS_ROWS.contains(id) || box.equals(shown.get(id)),
				id + " moves when an element that comes and goes in seconds shows", scenario));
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
		Allowance allowance = ALLOWED.get(pair(a.id(), b.id()));
		if (a.box().overlaps(b.box()) && (allowance == null || !allowance.when().test(scenario, a, b))) {
			fail(pair(a.id(), b.id()) + " overlap at " + scenario.width() + "x" + scenario.height(),
					scenario + ": " + a.box() + " and " + b.box());
		}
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
			boxes.add(new Drawn(BOSS_BAR_ROWS, packed.bossBars()));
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

	// the owner's case: the Stand's toggles (or its range) and an energy bar under 1 to 3 boss bars, vanilla's or TWOH's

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
						int under = 0;
						for (String id : COLUMN) {
							HudBox member = shown.get(id);
							if (member != null && member.overlaps(stack)) {
								under = Math.max(under, member.right() - stack.x());
							}
						}
						int expected = size[0] == 640 ? 0 : columnRight - (size[0] - 182);
						check(under == expected, scenario + ": " + under + " px of the column under the boss bars, not " + expected);
						String line = size[0] + "x" + size[1] + (range ? " range" : " toggles") + " " + packed.bossBarShift() + " px"
								+ (under > 0 ? ", " + under + " px of the column under them" : "");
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
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
