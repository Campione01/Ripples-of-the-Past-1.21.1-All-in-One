package rotp.core.client.ui.hud_layout;

import javax.annotation.Nullable;

import rotp.core.client.ui.hud_power.BarSprites;

/**
 * The core's HUD elements as the layout knows them: their ids, their default boxes, and where each hangs and packs. Pure:
 * the live registration ({@code CoreHudSpecs}) and the layout tests build on the same templates and formulas.
 */
public final class CoreHudLayout {
	public static final String SKILL_BAR = id("skill_bar");
	public static final String POWER_ICON = id("power_icon");
	public static final String RESOLVE = id("resolve");
	public static final String STAMINA = id("stamina");
	public static final String POWER_ENERGY = id("power_energy");
	public static final String STAND_RANGE = id("stand_range");
	public static final String STAND_TOGGLES = id("stand_toggles");
	public static final String STAND_FINISHER = id("stand_finisher");
	public static final String WINDUP = id("windup");
	public static final String OUT_OF_BREATH = id("out_of_breath");
	public static final String STAND_SPEED = id("stand_speed");
	public static final String LEAP = id("leap");
	public static final String STAND_HELD_ITEMS = id("stand_held_items");
	public static final String STAND_EFFECTS = id("stand_effects");
	public static final String STAND_EXP = id("stand_exp");
	public static final String SOUL_TIMER = id("soul_timer");
	public static final String PUPPET_GRIP = id("puppet_grip");
	public static final String STAND_VIRUS_XP = id("stand_virus_xp");
	public static final String OXYGEN_RESERVE = id("oxygen_reserve");
	public static final String NOTIFICATIONS = id("notifications");
	public static final String HAMON_TRAINING = id("hamon_training");
	public static final String HAMON_EXERCISE_DONE = id("hamon_exercise_done");
	public static final String COCO_JUMBO_SLOT = id("coco_jumbo_slot");
	public static final String WITCH_HOTBAR = id("witch_hotbar");

	/** Ids in the order the settings list shows them. */
	public static final String[] ALL = {
			SKILL_BAR, POWER_ICON, RESOLVE, STAMINA, POWER_ENERGY, STAND_RANGE, STAND_TOGGLES, LEAP, STAND_HELD_ITEMS,
			STAND_EFFECTS, STAND_FINISHER, WINDUP, STAND_SPEED, OUT_OF_BREATH, STAND_EXP, STAND_VIRUS_XP, SOUL_TIMER, PUPPET_GRIP,
			OXYGEN_RESERVE, NOTIFICATIONS, HAMON_TRAINING, HAMON_EXERCISE_DONE, COCO_JUMBO_SLOT, WITCH_HOTBAR };

	/**
	 * The pixels with ink in the 20 px icons of the bars (minX, minY, maxX, maxY, inclusive), pinned to the textures by
	 * HudBarIconInkSmokeTest. In the classic look the packer keeps the bars apart by these, not by the sprites' empty
	 * margins; the R775 look's bars have emblems of their own (BarSprites).
	 */
	public static final int[] INK_STAMINA = {5, 3, 14, 16};
	public static final int[] INK_HAMON = {5, 5, 14, 14};
	public static final int[] INK_VAMPIRE = {5, 3, 14, 16};
	public static final int[] INK_PILLARMAN = {4, 1, 14, 17};

	/** The top-left bars' rectangle: x, and the stamina bar's y. */
	public static final int BAR_X = 81;
	public static final int STAMINA_Y = 16;
	/** The energy bar's y under a stamina bar: a pixel below everything that may draw. */
	public static final int ENERGY_Y = STAMINA_Y + BarSprites.BIG_ROWS + HudStack.TOP_LEFT.gap();
	/** From a bar element's x to the bar itself: its shaft's left end wall. */
	public static final int SHAFT_X = 8;
	/** The thin bar of the stamina while the Stand is away, in both looks. */
	private static final int MINI_BAR_LENGTH = 152;
	public static final int MINI_BAR_HEIGHT = 5;
	/** The stamina number has room for "0000/0000" in the vanilla font. */
	public static final int READOUT_ROOM = 54;
	public static final int LINE_HEIGHT = 9;
	/** Between that room and the column right of it: the Stand's range and toggles. */
	private static final int RIGHT_COLUMN_GAP = 4;
	public static final int SKILL_BAR_X = 4;
	/** Clear of the Resolve bar with its pips and multiplier. */
	public static final int SKILL_BAR_Y = 50;
	/**
	 * The skill bar packs so wide in both looks and on every screen: whatever sits over it starts inside this band, and the
	 * long bars' width would reach the crosshair's right side on a 480 px wide screen.
	 */
	public static final int SKILL_BAR_BAND = 237;
	/**
	 * The classic look (UiLook.CLASSIC) is the official 1.21.1 port's: its 202 x 8 bars, the energy bar on the stamina
	 * bar's row, the Stand's range 10 px right of the bars, the skill bar at (4, 44), the toggles under it (at 4, 4
	 * without it).
	 */
	public static final int CLASSIC_BAR_LENGTH = 202;
	public static final int CLASSIC_BAR_HEIGHT = 8;
	public static final int CLASSIC_RIGHT_COLUMN_X = BAR_X + 8 + CLASSIC_BAR_LENGTH + 10;
	public static final int CLASSIC_SKILL_BAR_Y = 44;
	public static final int CLASSIC_TOGGLES_Y = 4;
	/** The classic energy bar while the stamina bar shows too: the row under it, where the official port drew one over the other. */
	public static final int CLASSIC_ENERGY_UNDER_STAMINA_Y = 28;
	public static final int TOGGLE_STEP = 18;
	public static final int TOGGLE_SIZE = 16;
	public static final int ACTION_BAR_GAP = 2;
	public static final int EXERCISE_DONE_HEIGHT = 22;

	public enum Energy {
		HAMON(INK_HAMON), VAMPIRE(INK_VAMPIRE), ZOMBIE(INK_VAMPIRE), PILLAR_MAN(INK_PILLARMAN);

		private final int[] ink;

		Energy(int[] ink) {
			this.ink = ink;
		}

		public int[] ink() {
			return ink;
		}
	}

	private CoreHudLayout() {}

	public static String id(String path) {
		return HudSpec.CORE + ":" + path;
	}

	public static boolean hasTemplate(String id) {
		for (String known : ALL) {
			if (known.equals(id)) {
				return true;
			}
		}
		return false;
	}

	// the places that differ between the looks ({@code classic}: UiLook.CLASSIC)

	/** The energy bar's row: the stamina bar's, the first one, or the one under it while a stamina bar shows. */
	public static int energyY(boolean classic, boolean staminaShown) {
		return !staminaShown ? STAMINA_Y : classic ? CLASSIC_ENERGY_UNDER_STAMINA_Y : ENERGY_Y;
	}

	/** The row the energy bar is packed from by default: the classic look's first one, the R775 look's second. */
	public static int energyY(boolean classic) {
		return energyY(classic, !classic);
	}

	public static int classicEnergyY(boolean staminaShown) {
		return energyY(true, staminaShown);
	}

	/** A bar's length from end wall to end wall; the R775 look's is shorter on a screen under 640 GUI units wide. */
	public static int barLength(boolean classic, int screenWidth) {
		return classic ? CLASSIC_BAR_LENGTH : BarSprites.Shaft.of(false, screenWidth).length;
	}

	public static int rightColumnX(boolean classic, int screenWidth) {
		return classic ? CLASSIC_RIGHT_COLUMN_X
				: BAR_X + SHAFT_X + barLength(false, screenWidth) + BarSprites.NUMBER_GAP + READOUT_ROOM + RIGHT_COLUMN_GAP;
	}

	public static int skillBarY(boolean classic) {
		return classic ? CLASSIC_SKILL_BAR_Y : SKILL_BAR_Y;
	}

	// boxes at the default place, at scale 1; the ones without a look are the R775 look's

	/** All that a big R775 bar may draw whose rectangle's corner is (x, y), on a screen so many GUI units wide. */
	public static HudBox bar(int x, int y, int screenWidth) {
		return new HudBox(x + SHAFT_X - BarSprites.BIG_LEFT, y - BarSprites.BIG_RISE,
				BarSprites.BIG_LEFT + barLength(false, screenWidth) + BarSprites.BIG_PAST_END, BarSprites.BIG_ROWS);
	}

	/** The same of a slim one (the Spin's, Speedwagon's). */
	public static HudBox slimBar(int x, int y, int screenWidth) {
		return new HudBox(x + SHAFT_X - BarSprites.SLIM_LEFT, y,
				BarSprites.SLIM_LEFT + BarSprites.Shaft.of(true, screenWidth).length + BarSprites.SLIM_PAST_END, BarSprites.SLIM_ROWS);
	}

	/** The classic bar whose rectangle's corner is (x, y): the bar from x + 8, and its 20 px icon at (x - 4, y - 6) where it has ink. */
	public static HudBox classicBarWithIcon(int x, int y, int[] ink) {
		int barX = x + 8;
		int iconX = barX - 12;
		int iconY = y - 6;
		return HudBox.ofEdges(Math.min(iconX + ink[0], barX), Math.min(iconY + ink[1], y),
				barX + CLASSIC_BAR_LENGTH, Math.max(iconY + ink[3] + 1, y + CLASSIC_BAR_HEIGHT));
	}

	/** The classic mini bar at (barX, y), and its icon at half size at (barX - 6, y - 3) where it has ink. */
	public static HudBox classicMiniWithIcon(int barX, int y, int[] ink) {
		int iconX = barX - 6;
		int iconY = y - 3;
		return HudBox.ofEdges(Math.min(iconX + ink[0] / 2, barX), Math.min(iconY + ink[1] / 2, y),
				barX + MINI_BAR_LENGTH, Math.max(iconY + (ink[3] + 2) / 2, y + MINI_BAR_HEIGHT));
	}

	public static HudBox bar(int x, int y, boolean classic, int[] ink, int screenWidth) {
		return classic ? classicBarWithIcon(x, y, ink) : bar(x, y, screenWidth);
	}

	/** The number of a big R775 bar whose rectangle's corner is (x, y), {@code textWidth} wide. */
	public static HudBox staminaReadout(int x, int y, int textWidth, int screenWidth) {
		return new HudBox(x + SHAFT_X + barLength(false, screenWidth) + BarSprites.NUMBER_GAP, y, textWidth, LINE_HEIGHT);
	}

	/** The number of a slim one ({@link #slimBar}), {@code textWidth} wide, level with it. */
	public static HudBox slimReadout(int x, int y, int textWidth, int screenWidth) {
		return new HudBox(x + SHAFT_X + BarSprites.Shaft.of(true, screenWidth).length + BarSprites.NUMBER_GAP, y, textWidth, LINE_HEIGHT);
	}

	/** The same number where it has no room beside the bar: under it, left of the bar's end piece. */
	public static HudBox staminaReadoutUnder(int x, int y, int textWidth, int screenWidth) {
		BarSprites.Shaft shaft = BarSprites.Shaft.of(false, screenWidth);
		return new HudBox(x + SHAFT_X + shaft.length - BarSprites.END_OVERLAP - 1 - textWidth, y + shaft.height() + 1, textWidth, LINE_HEIGHT);
	}

	public static HudBox powerIcon() {
		return new HudBox(11, 12, 16, 16);
	}

	/**
	 * The R775 look's Resolve bar with all it may draw: the mode ring's ink round it (28..65, 1..38), the level strip or
	 * pips and the multiplier under them.
	 */
	public static HudBox resolve(boolean pips) {
		return new HudBox(28, 1, 38, pips ? 46 : 44);
	}

	/**
	 * The Resolve bar's box in the look given. The classic look's is its official ring's ink (30..63, 3..36): the pips' ink
	 * (to 35) and the multiplier over the kanji (from 4) lie inside it, so the skill bar keeps the official place under it.
	 */
	public static HudBox resolve(boolean pips, boolean classic) {
		return classic ? new HudBox(30, 3, 34, 34) : resolve(pips);
	}

	public static HudBox stamina(boolean mini, boolean classic, int screenWidth) {
		if (mini) {
			return classic ? classicMiniWithIcon(BAR_X + SHAFT_X, STAMINA_Y, INK_STAMINA)
					: new HudBox(BAR_X + SHAFT_X, STAMINA_Y, MINI_BAR_LENGTH, MINI_BAR_HEIGHT);
		}
		return bar(BAR_X, STAMINA_Y, classic, INK_STAMINA, screenWidth);
	}

	/** What packing keeps free for the stamina bar: with its number beside it when {@code readoutWidth} > 0 (the R775 look only). */
	public static HudBox staminaReserved(int readoutWidth, int screenWidth) {
		HudBox bar = stamina(false, false, screenWidth);
		return readoutWidth > 0 ? bar.union(staminaReadout(BAR_X, STAMINA_Y, readoutWidth, screenWidth)) : bar;
	}

	/** The stamina bar with its number under it ({@link #staminaReadoutUnder}): narrower than {@link #staminaReserved}, and taller. */
	public static HudBox staminaCompact(int readoutWidth, int screenWidth) {
		return stamina(false, false, screenWidth).union(staminaReadoutUnder(BAR_X, STAMINA_Y, readoutWidth, screenWidth));
	}

	public static HudBox energy(Energy energy, boolean classic, int screenWidth) {
		return bar(BAR_X, energyY(classic), classic, energy.ink(), screenWidth);
	}

	/** From one small bar of a held power to the next: in a row, in the classic look one under the other. */
	public static final int HELD_ENERGY_STEP = 58;
	/** From what the energy bar may draw to the small bars' emblems: their shafts lie 15 under its shaft, as agreed on sheet 133. */
	private static final int HELD_ENERGY_GAP = 2;
	private static final int CLASSIC_HELD_ENERGY_STEP = 11;
	/** From the classic energy bar's y to the first official mini bar under it, clear of both bars' icons. */
	private static final int CLASSIC_HELD_ENERGY_DROP = 17;

	/**
	 * The shaft's corner of the small bar number {@code index} under the energy bar at {@code energyY}: x, y.
	 * {@code numberUnder}: the energy bar has its number under it ({@link #staminaReadoutUnder}).
	 */
	public static int[] heldEnergyAt(int index, int energyY, boolean numberUnder, boolean classic) {
		if (classic) {
			return new int[] {BAR_X + SHAFT_X, energyY + CLASSIC_HELD_ENERGY_DROP + index * CLASSIC_HELD_ENERGY_STEP};
		}
		HudBox above = numberUnder ? staminaReadoutUnder(BAR_X, energyY, 0, BarSprites.WIDE_SCREEN_WIDTH)
				: bar(BAR_X, energyY, BarSprites.WIDE_SCREEN_WIDTH);
		return new int[] {BAR_X + SHAFT_X + index * HELD_ENERGY_STEP, above.bottom() + HELD_ENERGY_GAP + BarSprites.SMALL_RISE};
	}

	/** All that the small bar with its shaft's corner at {@code at} may draw; {@code ink}: its classic icon's, null without one. */
	public static HudBox heldEnergy(int[] at, boolean classic, @Nullable int[] ink) {
		if (!classic) {
			return new HudBox(at[0] - BarSprites.SMALL_LEFT, at[1] - BarSprites.SMALL_RISE,
					BarSprites.SMALL_LEFT + BarSprites.Shaft.SMALL.length, BarSprites.SMALL_ROWS);
		}
		return ink != null ? classicMiniWithIcon(at[0], at[1], ink) : new HudBox(at[0], at[1], MINI_BAR_LENGTH, MINI_BAR_HEIGHT);
	}

	public static HudBox classicEnergy(Energy energy, boolean staminaShown) {
		return classicBarWithIcon(BAR_X, classicEnergyY(staminaShown), energy.ink());
	}

	public static HudBox standRange(int textWidth, boolean strengthLine, boolean classic, int screenWidth) {
		return new HudBox(rightColumnX(classic, screenWidth), STAMINA_Y, textWidth, strengthLine ? 21 : 9);
	}

	/** The toggles' row on a screen 640 GUI units wide or wider, for add-ons that place something by it. */
	public static HudBox standToggles(int shown) {
		return standToggles(shown, false);
	}

	public static HudBox standToggles(int shown, boolean classic) {
		return standToggles(shown, classic, BarSprites.WIDE_SCREEN_WIDTH);
	}

	/** The toggles' row; in the classic look where it stands with no skill bar shown. */
	public static HudBox standToggles(int shown, boolean classic, int screenWidth) {
		return classic ? classicStandToggles(shown, -1)
				: new HudBox(rightColumnX(false, screenWidth), 12, Math.max(1, shown) * TOGGLE_STEP - 2, TOGGLE_SIZE);
	}

	/** The classic toggles' row: under the skill bar ending at {@code skillBarBottom}, at (4, 4) when it is not shown (below 0). */
	public static HudBox classicStandToggles(int shown, int skillBarBottom) {
		return new HudBox(SKILL_BAR_X, skillBarBottom >= 0 ? skillBarBottom : CLASSIC_TOGGLES_Y,
				Math.max(1, shown) * TOGGLE_STEP - 2, TOGGLE_SIZE);
	}

	public static HudBox skillBar(int width, int height) {
		return skillBar(width, height, false);
	}

	public static HudBox skillBar(int width, int height, boolean classic) {
		return new HudBox(SKILL_BAR_X, skillBarY(classic), width, height);
	}

	public static HudBox skillBarReserved(int height) {
		return skillBarReserved(height, false);
	}

	public static HudBox skillBarReserved(int height, boolean classic) {
		return new HudBox(SKILL_BAR_X, skillBarY(classic), SKILL_BAR_BAND, height);
	}

	/** The finisher ring's ink (pixels 7..24 of its 32 px sprite), centred on the crosshair. */
	public static HudBox finisher(HudFrame frame) {
		HudBox crosshair = frame.ref(HudRef.CROSSHAIR);
		return new HudBox(crosshair.x() - 1, crosshair.y() - 1, 18, 18);
	}

	/** The charge over the crosshair, with its flash grown by a quarter. */
	public static HudBox windup(HudFrame frame) {
		HudBox crosshair = frame.ref(HudRef.CROSSHAIR);
		return new HudBox(crosshair.x() - 2, crosshair.y() - 2, 19, 19);
	}

	public static HudBox outOfBreath(HudFrame frame) {
		return new HudBox(frame.width() / 2 - 16, frame.height() / 2 - 16, 32, 32);
	}

	/** The remote Stand's speed bar: the ink of its 16 px sprite drawn at (W/2 + 4, H/2 - 8). */
	public static HudBox standSpeed(HudFrame frame) {
		return new HudBox(frame.width() / 2 + 10, frame.height() / 2 - 8, 4, 16);
	}

	public static HudBox leap(HudFrame frame) {
		return frame.ref(HudRef.HOTBAR_MAIN);
	}

	/** The Stand's two held-item frames beside the hotbar, on the main arm's side. */
	public static HudBox standHeldItems(HudFrame frame) {
		int centre = frame.width() / 2;
		return new HudBox(frame.mainArmRight() ? centre + 119 : centre - 163, frame.height() - 23, 44, 24);
	}

	/** The Stand's effect icons: its own rows under vanilla's, beneficial at 57, harmful at 83 (15 lower in demo mode). */
	public static HudBox standEffects(int width, int beneficial, int harmful, boolean demo) {
		int top = demo ? 72 : 57;
		HudBox rows = HudBox.EMPTY;
		if (beneficial > 0) {
			rows = rows.union(new HudBox(width - 25 * beneficial, top, 25 * beneficial - 1, 24));
		}
		if (harmful > 0) {
			rows = rows.union(new HudBox(width - 25 * harmful, top + 26, 25 * harmful - 1, 24));
		}
		return rows;
	}

	/** The Stand's development bar (152 wide, centred) with its number over it. */
	public static HudBox standExp(HudFrame frame) {
		return new HudBox(frame.width() / 2 - 76, frame.height() - 36, 152, 12);
	}

	/** The same in the look given: the classic look's official bar is 182 wide, as vanilla's. */
	public static HudBox standExp(HudFrame frame, boolean classic) {
		return classic ? new HudBox(frame.width() / 2 - 91, frame.height() - 36, 182, 12) : standExp(frame);
	}

	public static HudBox soulTimer(HudFrame frame) {
		return new HudBox(frame.width() / 2 - 76, frame.height() - 29, 152, 5);
	}

	/** The same in the look given: the classic look's strip of 1.16 is as wide as vanilla's experience bar. */
	public static HudBox soulTimer(HudFrame frame, boolean classic) {
		return classic ? new HudBox(frame.width() / 2 - 91, frame.height() - 29, 182, 5) : soulTimer(frame);
	}

	/** In the soul timer's place, as wide as it in either look. */
	public static HudBox puppetGrip(HudFrame frame, boolean classic) {
		return soulTimer(frame, classic);
	}

	public static HudBox standVirusXp(HudFrame frame) {
		return new HudBox(frame.width() / 2 - 91, frame.height() - 36, 182, 12);
	}

	/** One line of text centred over the action bar, clear of it by the gap. */
	public static HudBox aboveActionBar(HudFrame frame, int textWidth, int height) {
		HudBox actionBar = frame.ref(HudRef.ACTION_BAR);
		return new HudBox((frame.width() - textWidth) / 2, actionBar.y() - ACTION_BAR_GAP - height, textWidth, height);
	}

	public static HudBox hamonExerciseDone(HudFrame frame, int widestLine) {
		return aboveActionBar(frame, widestLine, EXERCISE_DONE_HEIGHT);
	}

	/** The reserve's row of ten bubbles, on top of the right column. */
	public static HudBox oxygenReserve(int width, int height, int rightHeight) {
		return new HudBox(width / 2 + 10, height - rightHeight, 81, 9);
	}

	/** {@code lines} notices at half size, ending 5 above the bottom; {@code widest}: the widest line at full size. */
	public static HudBox notifications(HudFrame frame, int lines, int widest) {
		int height = 6 * lines;
		return new HudBox(9, frame.height() - 5 - height - 1, (widest + 1) / 2 + 3, height + 2);
	}

	/** The Hamon training lines at half size and the exercise bars under them, ending 5 above the bottom. */
	public static HudBox hamonTraining(HudFrame frame, int statLines, int exerciseBars, int widestStat) {
		int height = 6 * statLines + 9 * exerciseBars;
		int width = Math.max(exerciseBars > 0 ? 96 : 0, (widestStat + 1) / 2 + 4);
		return new HudBox(7, frame.height() - 5 - height - 1, width, height + 1);
	}

	public static HudBox cocoJumboSlot(HudFrame frame) {
		return frame.ref(HudRef.HOTBAR_OFF);
	}

	/** The witch's potion bar in the hotbar's place, with its offhand frame and the mode key's label above it. */
	public static HudBox witchHotbar(HudFrame frame) {
		return new HudBox(frame.width() / 2 - 120, frame.height() - 33, 211, 33);
	}

	// where each element hangs and packs

	/**
	 * The element's template: anchor, stack and tier, XP slot, status column and tags. The caller adds its box, its
	 * visibility, its relevance and its preview.
	 */
	public static HudSpec.Builder template(String id) {
		HudSpec.Builder builder = HudSpec.builder(id, HudSpec.CORE);
		return switch (id.substring(id.indexOf(':') + 1)) {
			case "skill_bar" -> builder.anchor(HudAnchor.TOP_LEFT).stack(HudStack.TOP_LEFT, HudTier.LAST).tags("any");
			case "power_icon" -> builder.anchor(HudAnchor.TOP_LEFT).stack(HudStack.TOP_LEFT, HudTier.PERSISTENT).tags("any");
			case "resolve", "stamina", "stand_range" ->
					builder.anchor(HudAnchor.TOP_LEFT).stack(HudStack.TOP_LEFT, HudTier.PERSISTENT).tags("stand");
			case "power_energy" -> builder.anchor(HudAnchor.TOP_LEFT).stack(HudStack.TOP_LEFT, HudTier.PERSISTENT)
					.tags("power:hamon", "power:vampire", "power:zombie", "power:pillarman");
			// they show for two seconds after a toggle's key; the classic look hangs them under the skill bar
			case "stand_toggles" -> builder.anchor(HudAnchor.TOP_LEFT).stack(HudStack.TOP_LEFT, HudTier.TRANSIENT).tags("stand");
			case "stand_finisher" -> builder.anchor(HudAnchor.centreOf(HudRef.CROSSHAIR)).tags("stand");
			case "windup" -> builder.anchor(HudAnchor.centreOf(HudRef.CROSSHAIR)).tags("any");
			case "out_of_breath" -> builder.anchor(HudAnchor.CENTRE).tags("power:hamon");
			case "stand_speed" -> builder.anchor(HudAnchor.rightOf(HudRef.CROSSHAIR))
					.stack(HudStack.CROSSHAIR_RIGHT, HudTier.PERSISTENT).tags("stand");
			case "leap" -> builder.anchor(HudAnchor.outward(HudRef.HOTBAR_MAIN))
					.stack(HudStack.HOTBAR_MAIN_SIDE, HudTier.PERSISTENT).tags("any");
			case "stand_held_items" -> builder.anchor(HudAnchor.outward(HudRef.HOTBAR_MAIN))
					.stack(HudStack.HOTBAR_MAIN_SIDE, HudTier.PERSISTENT).tags("stand");
			case "stand_effects" -> builder.anchor(HudAnchor.TOP_RIGHT).stack(HudStack.TOP_RIGHT, HudTier.PERSISTENT).tags("stand");
			case "stand_exp" -> builder.anchor(HudAnchor.above(HudRef.HOTBAR)).xpSlot(8).scalable(true).tags("stand");
			case "soul_timer", "puppet_grip" -> builder.anchor(HudAnchor.above(HudRef.HOTBAR)).xpSlot(2).tags("any");
			case "stand_virus_xp" -> builder.anchor(HudAnchor.above(HudRef.HOTBAR)).xpSlot(7).tags("any");
			case "oxygen_reserve" -> builder.anchor(new HudAnchor(HudRef.HOTBAR, 1, 0, 1, 1, false))
					.statusRow(HudRef.STATUS_RIGHT).tags("stand");
			case "notifications" -> builder.anchor(HudAnchor.BOTTOM_LEFT).stack(HudStack.BOTTOM_LEFT, HudTier.TRANSIENT).tags("stand");
			case "hamon_training" -> builder.anchor(HudAnchor.BOTTOM_LEFT).stack(HudStack.BOTTOM_LEFT, HudTier.TRANSIENT)
					.tags("power:hamon");
			case "hamon_exercise_done" -> builder.anchor(HudAnchor.above(HudRef.ACTION_BAR))
					.stack(HudStack.MESSAGES, HudTier.TRANSIENT).tags("power:hamon");
			case "coco_jumbo_slot" -> builder.anchor(HudAnchor.outward(HudRef.HOTBAR_OFF))
					.stack(HudStack.HOTBAR_OFF_SIDE, HudTier.PERSISTENT).tags("any");
			case "witch_hotbar" -> builder.anchor(HudAnchor.BOTTOM_CENTRE).xpSlot(1).tags("any");
			default -> throw new IllegalArgumentException("Not a core HUD element: " + id);
		};
	}
}
