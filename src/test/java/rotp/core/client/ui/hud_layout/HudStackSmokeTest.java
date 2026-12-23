package rotp.core.client.ui.hud_layout;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import net.minecraft.client.AttackIndicatorStatus;
import rotp.core.config.client.ClientModSettings.HudPlacement;

/**
 * The default layout's packing: members stay at their default unless they collide, then move along their stack by its
 * gap, in tier order, around the stack's vanilla boxes and what earlier stacks placed; the XP slot goes to one claimant.
 */
public final class HudStackSmokeTest {
	private static int checks;

	private HudStackSmokeTest() {}

	public static void main(String[] args) throws ReflectiveOperationException {
		loneMemberStays();
		collisionsMoveByTheGapInEachDirection();
		orderIsTierThenCoreThenPlace();
		movedMembersLeaveTheirStack();
		skillBarGoesUnderItsBand();
		obstaclesAreKeptClear();
		laterStacksKeepOffEarlierOnes();
		bottomLeftKeepsOffTheHotbar();
		messagesStayUnderTheCrosshair();
		theColumnGoesUnderVanillasBossBars();
		whatStandsUnderAnotherStaysUnderIt();
		aBossBarsRoomIsItsBarOrTheRowsItsModAsksFor();
		bossBarRowsStandUnderVanillas();
		bossBarRowsGoAsideWhereTheColumnHasNoRoom();
		whatComesAndGoesMovesNothingThatStays();
		topMembersGoAsideAboveTheCrosshair();
		textColumnsStayOutOfTheBarsColumn();
		cornerStaysUnderTheTopBand();
		theLineOverTheActionBarGoesFirstAtTheTopRight();
		aCompactShapeIsTakenWhereItEndsHigher();
		theSkillBarKeepsItsPlaceBesideTheCrosshair();
		whatStandsUnderTheCrosshairKeepsOffTheActionBar();
		linesHeldOnSomethingGoWhereTheyAreClear();
		onlyTheBarsThatStayTakeTheRowsAside();
		xpSlotGoesToTheHighestPriority();
		statusRowsReserveOnlyWhileUnmoved();
		classicLookPacksAsTheOfficial();
		visibilityTestsMayAskWhatShows();
		packsOnADedicatedServer();
		System.out.println("HUD stack smoke test passed (" + checks + " checks).");
	}

	private static HudFrameState frame(int width, int height) {
		return HudFrameState.plain(width, height, 2, text -> 0);
	}

	private static HudSpec member(String id, HudStack stack, HudTier tier, HudBox box) {
		return HudSpec.builder(id, id.substring(0, id.indexOf(':'))).stack(stack, tier).box(frame -> box).visible(() -> true).build();
	}

	private static HudSpec claimant(String id, int priority) {
		return HudSpec.builder(id, id.substring(0, id.indexOf(':'))).xpSlot(priority).visible(() -> true).build();
	}

	private static HudPacker.Result pack(HudFrame frame, List<HudSpec> specs) {
		return HudPacker.pack(frame, specs, spec -> true, id -> false);
	}

	private static HudBox at(HudPacker.Result result, String id) {
		HudBox box = result.packed().get(id);
		check(box != null, id + " was not packed");
		return box;
	}

	// (1)
	private static void loneMemberStays() {
		for (HudStack stack : HudStack.values()) {
			HudBox box = new HudBox(10, 100, 20, 10);
			HudPacker.Result result = pack(frame(640, 400), List.of(member("jojo_ripples:alone", stack, HudTier.PERSISTENT, box)));
			check(at(result, "jojo_ripples:alone").equals(box) && !result.pushed("jojo_ripples:alone"), "a lone member moved in " + stack);
		}
	}

	// (2) the second of two members on one box goes past the first by the gap
	private static void collisionsMoveByTheGapInEachDirection() {
		HudFrameState frame = frame(640, 400);
		HudBox top = new HudBox(10, 60, 30, 10);
		HudPacker.Result down = pack(frame, List.of(member("jojo_ripples:a", HudStack.TOP_LEFT, HudTier.PERSISTENT, top),
				member("jojo_ripples:b", HudStack.TOP_LEFT, HudTier.PERSISTENT, top)));
		check(at(down, "jojo_ripples:a").equals(top) && at(down, "jojo_ripples:b").equals(top.at(10, 71)), "down by gap 1");
		HudBox bottom = new HudBox(10, 330, 30, 10);
		HudPacker.Result up = pack(frame, List.of(member("jojo_ripples:a", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT, bottom),
				member("jojo_ripples:b", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT, bottom)));
		check(at(up, "jojo_ripples:b").equals(bottom.at(10, 330 - 2 - 10)), "up by gap 2");
		HudBox side = new HudBox(400, 100, 10, 10);
		check(HudPacker.place(side, List.of(), List.of(side), HudStack.CROSSHAIR_RIGHT).equals(side.at(412, 100)), "right by gap 2");
		check(HudPacker.place(side, List.of(), List.of(side), HudStack.CROSSHAIR_LEFT).equals(side.at(388, 100)), "left by gap 2");
		check(HudPacker.place(side, List.of(), List.of(side.at(400, 120)), HudStack.CROSSHAIR_RIGHT).equals(side),
				"a box not on the same row is no collision");
		check(!HudPacker.hits(top.at(10, 71), top, HudStack.TOP_LEFT) && HudPacker.hits(top.at(10, 70), top, HudStack.TOP_LEFT),
				"the gap after a member counts, one pixel more does not");

		for (boolean rightArm : new boolean[] {true, false}) {
			HudFrameState armed = frame.withArm(rightArm);
			HudBox slot = armed.ref(HudRef.HOTBAR_MAIN);
			HudPacker.Result side2 = pack(armed, List.of(member("jojo_ripples:a", HudStack.HOTBAR_MAIN_SIDE, HudTier.PERSISTENT, slot),
					member("jojo_ripples:b", HudStack.HOTBAR_MAIN_SIDE, HudTier.PERSISTENT, slot)));
			HudBox second = at(side2, "jojo_ripples:b");
			check(rightArm ? second.x() == slot.right() + 2 : second.right() == slot.x() - 2,
					"the main arm's side packs away from the hotbar (" + (rightArm ? "right" : "left") + " arm)");
		}
	}

	// (3)
	private static void orderIsTierThenCoreThenPlace() {
		HudFrameState frame = frame(640, 400);
		HudBox box = new HudBox(10, 60, 30, 10);
		HudPacker.Result tiers = pack(frame, List.of(member("jojo_ripples:a_transient", HudStack.TOP_LEFT, HudTier.TRANSIENT, box),
				member("addon:z_persistent", HudStack.TOP_LEFT, HudTier.PERSISTENT, box),
				member("addon:inline", HudStack.TOP_LEFT, HudTier.INLINE, box)));
		check(at(tiers, "addon:inline").equals(box), "INLINE first");
		check(at(tiers, "addon:z_persistent").y() == 71 && at(tiers, "jojo_ripples:a_transient").y() == 82,
				"PERSISTENT before TRANSIENT whatever the module and id");
		HudPacker.Result modules = pack(frame, List.of(member("aa:first_by_id", HudStack.TOP_LEFT, HudTier.PERSISTENT, box),
				member("jojo_ripples:z", HudStack.TOP_LEFT, HudTier.PERSISTENT, box)));
		check(at(modules, "jojo_ripples:z").equals(box) && at(modules, "aa:first_by_id").y() == 71, "the core before add-ons");
		HudPacker.Result ids = pack(frame, List.of(member("jojo_ripples:b", HudStack.TOP_LEFT, HudTier.PERSISTENT, box),
				member("jojo_ripples:a", HudStack.TOP_LEFT, HudTier.PERSISTENT, box)));
		check(at(ids, "jojo_ripples:a").equals(box) && at(ids, "jojo_ripples:b").y() == 71, "on one place by id");
		HudPacker.Result sides = pack(frame, List.of(member("addon:a_wide", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(40, 60, 90, 30)),
				member("addon:z_left", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(10, 60, 40, 10))));
		check(at(sides, "addon:z_left").y() == 60 && at(sides, "addon:a_wide").y() == 71, "on one height the left one before the id");

		HudBox stamina = CoreHudLayout.stamina(false, false, 640);
		HudBox energy = CoreHudLayout.energy(CoreHudLayout.Energy.VAMPIRE, false, 640);
		HudPacker.Result shared = pack(frame, List.of(member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, stamina),
				member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT, energy)));
		check(at(shared, "jojo_ripples:stamina").equals(stamina) && at(shared, "jojo_ripples:power_energy").equals(energy),
				"at their places the energy bar stands a pixel under the stamina bar, which the gap allows: both stay");
		HudBox lowered = stamina.moved(0, 2);
		HudPacker.Result bars = pack(frame, List.of(member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, lowered),
				member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT, energy)));
		check(at(bars, "jojo_ripples:stamina").equals(lowered) && at(bars, "jojo_ripples:power_energy").y() == energy.y() + 2,
				"before the id, the member the stack reaches first: a stamina bar 2 px low moves the energy bar 2 px down");
		HudPacker.Result upward = pack(frame, List.of(
				member("jojo_ripples:a_upper", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT, new HudBox(10, 325, 30, 10)),
				member("jojo_ripples:z_lower", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT, new HudBox(10, 330, 30, 10))));
		check(at(upward, "jojo_ripples:z_lower").y() == 330 && at(upward, "jojo_ripples:a_upper").y() == 318,
				"a stack that goes up keeps the lower member");
	}

	// (4)
	private static void movedMembersLeaveTheirStack() {
		HudFrameState frame = frame(640, 400);
		HudBox box = new HudBox(10, 60, 30, 10);
		List<HudSpec> specs = List.of(member("jojo_ripples:a", HudStack.TOP_LEFT, HudTier.PERSISTENT, box),
				member("jojo_ripples:b", HudStack.TOP_LEFT, HudTier.PERSISTENT, box),
				member("jojo_ripples:c", HudStack.TOP_LEFT, HudTier.PERSISTENT, box));
		HudPacker.Result all = pack(frame, specs);
		check(at(all, "jojo_ripples:c").y() == 82, "three in a column");
		HudPacker.Result moved = HudPacker.pack(frame, specs, spec -> true, id -> id.equals("jojo_ripples:a"));
		check(!moved.packed().containsKey("jojo_ripples:a"), "a moved member is not packed");
		check(at(moved, "jojo_ripples:b").equals(box) && at(moved, "jojo_ripples:c").y() == 71, "the others close up");
		HudPacker.Result hidden = HudPacker.pack(frame, specs, spec -> !spec.id().equals("jojo_ripples:b"), id -> false);
		check(at(hidden, "jojo_ripples:c").y() == 71 && !hidden.packed().containsKey("jojo_ripples:b"), "a hidden member takes no room");
	}

	// (5) the skill bar packs with the bars' band: anything above it there moves it down, the column at x 251 does not
	private static void skillBarGoesUnderItsBand() {
		HudFrameState frame = frame(640, 400);
		HudSpec skillBar = HudSpec.builder("jojo_ripples:skill_bar", "jojo_ripples").stack(HudStack.TOP_LEFT, HudTier.LAST)
				.box(f -> CoreHudLayout.skillBar(101, 22)).reserved(f -> CoreHudLayout.skillBarReserved(22)).visible(() -> true).build();
		HudSpec resolve = member("jojo_ripples:resolve", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.resolve(true));
		HudSpec stamina = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.stamina(false, false, 640));
		HudSpec energy = member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.energy(CoreHudLayout.Energy.PILLAR_MAN, false, 640));
		HudSpec column = member("jojo_ripples:stand_range", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				new HudBox(CoreHudLayout.rightColumnX(false, 640), 16, 100, 60));
		HudSpec late = member("addon:late", HudStack.TOP_LEFT, HudTier.TRANSIENT, new HudBox(81, 30, 20, 30));

		HudPacker.Result alone = pack(frame, List.of(skillBar));
		check(at(alone, skillBar.id()).y() == CoreHudLayout.SKILL_BAR_Y, "alone it stays at 50");
		HudPacker.Result pips = pack(frame, List.of(skillBar, resolve, column));
		check(at(pips, skillBar.id()).y() == 50, "the Resolve pips' multiplier (to 47) is clear of it, the column too");
		HudSpec lower = member("jojo_ripples:resolve", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.resolve(true).moved(0, 4));
		HudPacker.Result raised = pack(frame, List.of(skillBar, lower, column));
		check(at(raised, skillBar.id()).y() == 52, "a Resolve bar 4 px lower (to 51) moves it to 52");
		HudPacker.Result bars = pack(frame, List.of(skillBar, stamina, energy, late));
		check(at(bars, "jojo_ripples:power_energy").equals(CoreHudLayout.energy(CoreHudLayout.Energy.PILLAR_MAN, false, 640)),
				"Pillar Man's bar keeps its place under the stamina bar");
		check(at(bars, skillBar.id()).y() == 50, "a row that comes and goes does not move the skill bar");
		check(at(bars, "addon:late").y() == 50 + 22 + 1, "it goes under the bars and the skill bar");
		HudSpec stays = member("addon:stays", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(81, 30, 20, 30));
		HudPacker.Result kept = pack(frame, List.of(skillBar, stamina, energy, stays));
		check(at(kept, "addon:stays").y() == 41, "a row that stays goes under the bars");
		check(at(kept, skillBar.id()).y() == 72, "LAST goes under everything in its band that stays");
		HudBox drawn = HudResolver.resolve(skillBar, skillBar.box(frame), null, kept, frame).screenBox();
		check(drawn.equals(CoreHudLayout.skillBar(101, 22).at(4, 72)), "the drawn box follows the reserved band's move");
	}

	// (6)
	private static void obstaclesAreKeptClear() {
		HudFrameState frame = frame(640, 400);
		HudBox corner = new HudBox(590, 1, 49, 24);
		HudSpec topRight = member("jojo_ripples:effects_like", HudStack.TOP_RIGHT, HudTier.PERSISTENT, corner);
		check(at(pack(frame, List.of(topRight)), topRight.id()).equals(corner), "no effects: stays");
		check(at(pack(frame.withEffects(2, 0), List.of(topRight)), topRight.id()).y() == 26, "under vanilla's effect row by gap 1");
		check(at(pack(frame.withEffects(2, 1), List.of(topRight)), topRight.id()).y() == 52, "under both effect rows");

		HudFrameState narrow = frame(480, 270);
		HudSpec column = member("jojo_ripples:stand_range", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(251, 16, 132, 21));
		check(at(pack(narrow.withEffects(3, 0), List.of(column)), column.id()).y() == 16, "three effects leave x 251 free");
		check(at(pack(narrow.withEffects(8, 0), List.of(column)), column.id()).y() == 26,
				"eight effects reach x 280 at 480 wide: the top-left column goes under them");

		HudBox bars = new HudBox(320 - 91, 3, 182, 52);
		HudSpec centre = member("addon:notice", HudStack.TOP_CENTRE, HudTier.TRANSIENT, new HudBox(270, 5, 100, 9));
		check(at(pack(frame.withBossBars(bars), List.of(centre)), centre.id()).y() == 3 + 52 + 4, "under the boss bars by gap 4");
		check(at(pack(frame, List.of(centre)), centre.id()).y() == 5, "no boss bars: stays");

		HudBox below = new HudBox(320 - 8, 200 + 9, 16, 4);
		HudSpec under = member("addon:charge", HudStack.CROSSHAIR_BELOW, HudTier.PERSISTENT, below);
		check(at(pack(frame, List.of(under)), under.id()).equals(below), "no crosshair indicator: stays under the crosshair");
		check(at(pack(frame.withIndicator(AttackIndicatorStatus.CROSSHAIR), List.of(under)), under.id()).y() == 200 + 25 + 2,
				"under the reserved crosshair indicator");

		HudSpec shell = HudSpec.builder("jojo_ripples:coco_jumbo_slot", "jojo_ripples").stack(HudStack.HOTBAR_OFF_SIDE, HudTier.PERSISTENT)
				.box(CoreHudLayout::cocoJumboSlot).visible(() -> true).build();
		HudBox offFrame = frame.ref(HudRef.HOTBAR_OFF);
		check(at(pack(frame, List.of(shell)), shell.id()).equals(offFrame), "an empty offhand: the shell takes its frame's place");
		check(at(pack(frame.withOffhand(true), List.of(shell)), shell.id()).right() == offFrame.x() - 2,
				"a held offhand item keeps its frame: the shell goes outward");
		HudFrameState left = frame.withArm(false).withOffhand(true);
		check(at(pack(left, List.of(shell)), shell.id()).x() == left.ref(HudRef.HOTBAR_OFF).right() + 2,
				"left-handed, the offhand frame is on the right and the shell goes right of it");

		HudSpec leap = HudSpec.builder("jojo_ripples:leap", "jojo_ripples").stack(HudStack.HOTBAR_MAIN_SIDE, HudTier.PERSISTENT)
				.box(CoreHudLayout::leap).visible(() -> true).build();
		check(at(pack(frame, List.of(leap)), leap.id()).x() == 320 + 97, "no hotbar indicator: the leap icon takes its slot");
		check(at(pack(frame.withIndicator(AttackIndicatorStatus.HOTBAR), List.of(leap)), leap.id()).x() == 320 + 117,
				"the hotbar indicator keeps its slot: the leap icon at W/2+117");
		check(at(pack(frame.withIndicator(AttackIndicatorStatus.HOTBAR).withOffhand(true), List.of(shell)), shell.id())
				.right() == offFrame.x() - 2, "the indicator is on the main side only");
	}

	// a later stack keeps off what earlier stacks placed, only where it really covers it
	private static void laterStacksKeepOffEarlierOnes() {
		for (HudStack stack : HudStack.values()) {
			check(HudPacker.PACK_ORDER.contains(stack.resolve(true)) && HudPacker.PACK_ORDER.contains(stack.resolve(false)),
					stack + " never packs");
		}
		HudFrameState narrow = frame(480, 270);
		HudSpec shell = HudSpec.builder("jojo_ripples:coco_jumbo_slot", "jojo_ripples").stack(HudStack.HOTBAR_OFF_SIDE, HudTier.PERSISTENT)
				.box(CoreHudLayout::cocoJumboSlot).visible(() -> true).build();
		HudBox training = new HudBox(7, 270 - 60, 125, 55);
		HudSpec corner = member("jojo_ripples:hamon_training", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT, training);
		HudBox done = new HudBox(105, 172, 270, 22);
		HudSpec message = member("jojo_ripples:hamon_exercise_done", HudStack.MESSAGES, HudTier.TRANSIENT, done);
		HudPacker.Result packed = pack(narrow, List.of(shell, corner, message));
		HudBox shellBox = at(packed, shell.id());
		HudBox cornerBox = at(packed, corner.id());
		check(cornerBox.bottom() == shellBox.y() - 2 && cornerBox.x() == 7, "the bottom-left corner goes up over the shell's slot");
		check(at(packed, message.id()).bottom() == cornerBox.y() - 2, "the lines over the action bar go up over the corner");
		HudFrameState wide = frame(640, 400);
		HudPacker.Result roomy = pack(wide, List.of(shell, member(corner.id(), HudStack.BOTTOM_LEFT, HudTier.TRANSIENT,
				new HudBox(7, 400 - 60, 125, 55))));
		check(!roomy.pushed(corner.id()), "with room, nothing moves");

		HudSpec items = member("jojo_ripples:stand_held_items", HudStack.HOTBAR_MAIN_SIDE, HudTier.PERSISTENT,
				CoreHudLayout.standHeldItems(narrow));
		HudSpec column = member("addon:column", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(360, 60, 40, 195));
		check(at(pack(narrow, List.of(items, column)), column.id()).equals(new HudBox(360, 60, 40, 195)),
				"a top column long enough to reach the held items stays: under them it would leave the screen");
	}

	// at the default window (854x480, GUI 427x240) the offhand frame starts at x 93, inside the training lines' corner
	private static void bottomLeftKeepsOffTheHotbar() {
		HudFrameState window = frame(427, 240);
		HudBox training = CoreHudLayout.hamonTraining(window, 0, 4, 0);
		HudSpec corner = member("jojo_ripples:hamon_training", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT, training);
		HudSpec notices = member("jojo_ripples:notifications", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT,
				CoreHudLayout.notifications(window, 2, 200));
		check(at(pack(window, List.of(corner)), corner.id()).equals(training), "nothing in the offhand: the corner stays");
		HudFrameState offhand = window.withOffhand(true);
		HudPacker.Result held = pack(offhand, List.of(corner));
		check(at(held, corner.id()).bottom() == offhand.ref(HudRef.HOTBAR_OFF).y() - 2,
				"an item in the offhand: the corner goes up over its frame by the gap");
		HudFrameState indicator = window.withArm(false).withIndicator(AttackIndicatorStatus.HOTBAR);
		check(at(pack(indicator, List.of(corner)), corner.id()).bottom() == indicator.ref(HudRef.HOTBAR_MAIN).y() - 2,
				"left-handed, the hotbar attack indicator's slot is on the left: the corner goes up over it");
		check(at(pack(window.withIndicator(AttackIndicatorStatus.HOTBAR), List.of(corner)), corner.id()).equals(training),
				"right-handed it is on the right: the corner stays");
		HudFrameState narrow = frame(320, 240);
		check(at(pack(narrow, List.of(corner)), corner.id()).bottom() == narrow.ref(HudRef.ACTION_BAR).y() - 2,
				"at 320 wide it reaches the hotbar: it goes over the hotbar, the hearts above it and the action bar");
		for (HudFrameState frame : List.of(offhand, indicator, narrow, narrow.withOffhand(true).withIndicator(AttackIndicatorStatus.HOTBAR))) {
			HudPacker.Result result = pack(frame, List.of(corner, notices));
			for (HudBox vanilla : HudPacker.obstacles(HudStack.BOTTOM_LEFT, frame)) {
				check(!at(result, corner.id()).overlaps(vanilla) && !at(result, notices.id()).overlaps(vanilla),
						"the bottom-left corner covers a vanilla box at " + frame.width() + " wide: " + vanilla);
			}
		}
	}

	// riding with air at 480x270 the action bar rises to the crosshair: the lines over it do not fly over the crosshair
	private static void messagesStayUnderTheCrosshair() {
		HudFrameState crowded = frame(480, 270).withStatus(49, 89);
		HudBox crosshair = crowded.ref(HudRef.CROSSHAIR);
		HudBox area = HudPacker.crosshairArea(crowded);
		check(HudPacker.reach(HudStack.MESSAGES, crowded) == area.bottom() && area.bottom() > crosshair.bottom(),
				"the lines reach up to what is drawn round the crosshair, not to its own foot: " + HudPacker.reach(HudStack.MESSAGES, crowded));
		check(HudPacker.lastReach(crowded) == crosshair.bottom(), "at the last, to its own foot: " + HudPacker.lastReach(crowded));
		HudFrameState indicator = crowded.withIndicator(AttackIndicatorStatus.CROSSHAIR);
		check(HudPacker.reach(HudStack.MESSAGES, indicator) == HudRefs.crosshairIndicator(indicator).bottom()
				&& HudPacker.lastReach(indicator) == HudRefs.crosshairIndicator(indicator).bottom(),
				"with the attack indicator under the crosshair, to the indicator's foot");
		for (HudStack stack : HudStack.values()) {
			check(stack == HudStack.MESSAGES || HudPacker.reach(stack, crowded) == HudPacker.NO_REACH, stack + " has no reach");
		}
		HudSpec speed = HudSpec.builder("jojo_ripples:stand_speed", "jojo_ripples").stack(HudStack.CROSSHAIR_RIGHT, HudTier.PERSISTENT)
				.box(CoreHudLayout::standSpeed).visible(() -> true).build();
		HudBox done = CoreHudLayout.hamonExerciseDone(crowded, 264);
		check(done.equals(new HudBox(108, 142, 264, 22)), "the lines' place over the raised action bar: " + done);
		HudSpec message = member("jojo_ripples:hamon_exercise_done", HudStack.MESSAGES, HudTier.TRANSIENT, done);
		HudPacker.Result packed = pack(crowded, List.of(speed, message));
		HudBox speedBox = at(packed, speed.id());
		check(done.overlaps(speedBox), "the speed bar's foot is on the lines' place");
		check(at(packed, message.id()).equals(done), "with no room under the crosshair the lines stay: " + at(packed, message.id()));
		HudBox unbounded = HudPacker.place(done, List.of(), List.of(speedBox), HudStack.MESSAGES);
		check(unbounded.y() < crosshair.bottom(), "unbounded, the same move would take them over the crosshair: " + unbounded);
		// the two-row skill bar that eight effect icons take down reaches the lines' place: they go right of the column
		HudBox shorter = CoreHudLayout.hamonExerciseDone(crowded, 234);
		HudSpec skillBar = member("jojo_ripples:skill_bar", HudStack.TOP_LEFT, HudTier.LAST,
				CoreHudLayout.skillBarReserved(2 * 22 + 8 + 22 + 11, false).at(4, 60));
		HudSpec held = member(message.id(), HudStack.MESSAGES, HudTier.TRANSIENT, shorter);
		HudPacker.Result beside = pack(crowded, List.of(speed, skillBar, held));
		check(at(beside, held.id()).equals(shorter.at(at(beside, skillBar.id()).right() + HudStack.MESSAGES.gap(), shorter.y())),
				"the lines the crosshair holds on the skill bar's foot go right of it, the speed bar's foot still on them: "
						+ at(beside, held.id()));
		HudSpec right = member("rotp_x:right", HudStack.CROSSHAIR_RIGHT, HudTier.PERSISTENT, new HudBox(440, 140, 40, 20));
		check(at(pack(crowded, List.of(speed, right, skillBar, held)), held.id()).equals(shorter),
				"where going aside would cover what they did not, the lines stay");

		HudFrameState roomy = frame(480, 270);
		HudBox low = CoreHudLayout.hamonExerciseDone(roomy, 264);
		HudSpec clock = member("jojo_ripples:sunset_clock", HudStack.MESSAGES, HudTier.PERSISTENT, low);
		HudSpec lines = member("jojo_ripples:hamon_exercise_done", HudStack.MESSAGES, HudTier.TRANSIENT, low);
		HudPacker.Result stacked = pack(roomy, List.of(clock, lines));
		check(at(stacked, lines.id()).bottom() == low.y() - 2, "with room under the crosshair the lines still go up by the gap");

		// Rokakaka's hint over a line that ends 10 px under the out-of-breath burst, with no attack indicator: it does not
		// rise into the burst while there is a place beside it; lines too wide for one go up into it, short of the crosshair
		HudBox burst = CoreHudLayout.outOfBreath(roomy);
		HudBox sign = new HudBox(195, burst.bottom() + 10, 90, 12);
		HudSpec under = member("jojo_ripples:sunset_clock", HudStack.MESSAGES, HudTier.PERSISTENT, sign);
		HudBox place = new HudBox(180, sign.y() - 3, 120, 17);
		HudSpec hint = member("addon:exchange_hint", HudStack.MESSAGES, HudTier.TRANSIENT, place);
		HudBox hinted = at(pack(roomy, List.of(under, hint)), hint.id());
		check(sign.y() - 2 - 17 >= crosshair.bottom() && hinted.equals(place.at(burst.right() + 2, sign.y() - 2 - 17)),
				"a hint pushed up goes beside the burst and not into it: " + burst + ": " + hinted);
		HudBox broad = new HudBox(0, sign.y() - 3, 480, 17);
		HudSpec across = member("addon:across", HudStack.MESSAGES, HudTier.TRANSIENT, broad);
		HudBox raised = at(pack(roomy, List.of(under, across)), across.id());
		check(raised.equals(broad.at(0, sign.y() - 2 - 17)) && raised.y() < burst.bottom(),
				"lines with no place beside rise into the burst, under the crosshair's foot: " + raised);
	}

	// a top-centre or top-right stack piled down to the crosshair (the owner's 640x400 with three boss bars, TWOH's rows, the
	// column under them, the eye and Spin's rows) goes aside, the fewest pixels and the right first, to where it ends above
	// the crosshair, its attack indicator and what core draws round it; only where no such place is, on under them
	private static void topMembersGoAsideAboveTheCrosshair() {
		HudFrameState owner = frame(640, 400).withIndicator(AttackIndicatorStatus.CROSSHAIR);
		HudBox area = HudPacker.crosshairArea(owner);
		check(area.equals(HudBox.ofEdges(304, 184, 336, 225)), "the crosshair's area at 640x400: " + area);
		check(HudPacker.crosshairArea(frame(640, 400)).equals(HudBox.ofEdges(304, 184, 336, 216)),
				"without the indicator under it: " + HudPacker.crosshairArea(frame(640, 400)));
		HudSpec column = member("rotp_x:column", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(251, 28, 92, 140));
		HudSpec rows = member("rotp_x:rows", HudStack.TOP_CENTRE, HudTier.TRANSIENT, new HudBox(251, 28, 92, 32));
		HudPacker.Result piled = pack(owner, List.of(column, rows));
		check(at(piled, column.id()).equals(new HudBox(251, 28, 92, 140)), "the column keeps its own place");
		check(at(piled, rows.id()).equals(new HudBox(251 + 92 + 4, 28, 92, 32)),
				"the rows pushed onto the crosshair go beside the column, the right first: " + at(piled, rows.id()));
		HudSpec wall = member("rotp_x:wall", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(347, 0, 293, 190));
		check(at(pack(owner, List.of(column, wall, rows)), rows.id()).equals(new HudBox(251 - 4 - 92, 28, 92, 32)),
				"the left where the right has no room above the crosshair: " + at(pack(owner, List.of(column, wall, rows)), rows.id()));
		HudSpec tall = member("rotp_x:tall", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(251, 4, 92, 170));
		HudSpec wide = member("rotp_x:wide", HudStack.TOP_CENTRE, HudTier.TRANSIENT, new HudBox(251, 4, 150, 32));
		check(at(pack(owner.withEffects(8, 0), List.of(tall, wide)), wide.id()).equals(new HudBox(347, 25 + 4, 150, 32)),
				"beside the column, under the effect icons it would reach: " + at(pack(owner.withEffects(8, 0), List.of(tall, wide)), wide.id()));
		HudSpec band = member("rotp_x:band", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(0, 28, 640, 140));
		check(at(pack(owner, List.of(band, rows)), rows.id()).equals(new HudBox(304 - 4 - 92, 168 + 4, 92, 32)),
				"with no room above it anywhere, beside the crosshair: " + at(pack(owner, List.of(band, rows)), rows.id()));
		HudSpec across = member("rotp_x:across", HudStack.TOP_CENTRE, HudTier.TRANSIENT, new HudBox(0, 28, 640, 32));
		HudPacker.Result shut = pack(owner, List.of(column, across));
		check(at(shut, across.id()).equals(new HudBox(0, area.bottom() + HudStack.TOP_CENTRE.gap(), 640, 32)),
				"rows as wide as the screen, with no room above it or beside it, go on under the crosshair: " + at(shut, across.id()));
		HudSpec right = member("rotp_x:right", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(300, 1, 40, 180));
		HudSpec ledger = member("rotp_x:ledger", HudStack.TOP_RIGHT, HudTier.TRANSIENT, new HudBox(300, 1, 40, 9));
		check(at(pack(owner, List.of(right, ledger)), ledger.id()).equals(new HudBox(340 + HudStack.TOP_RIGHT.gap(), 1, 40, 9)),
				"so does a top-right member, by its own gap: " + at(pack(owner, List.of(right, ledger)), ledger.id()));
		HudSpec left = member("rotp_x:left", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(290, 12, 30, 170));
		HudSpec toggles = member("rotp_x:toggles", HudStack.TOP_LEFT, HudTier.TRANSIENT, new HudBox(290, 12, 30, 16));
		check(at(pack(owner, List.of(left, toggles)), toggles.id()).equals(new HudBox(320 + HudStack.TOP_LEFT.gap(), 12, 30, 16)),
				"and a top-left one that stands right of the bars' column: " + at(pack(owner, List.of(left, toggles)), toggles.id()));
		HudSpec low = member("rotp_x:low", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(300, 180, 40, 9));
		check(at(pack(owner, List.of(low)), low.id()).equals(new HudBox(300, 180, 40, 9)),
				"a member whose own place lies on the area stays there");
		HudSpec shorter = member("rotp_x:short", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(251, 28, 92, 100));
		check(at(pack(owner, List.of(shorter, rows)), rows.id()).y() == 132, "one pushed short of it stays by the gap");
	}

	// one that a mod cancels and draws itself keeps the room of its frame, up to 280 wide and down to the next bar; one
	// cancelled with no rows asked for draws nothing there
	private static void aBossBarsRoomIsItsBarOrTheRowsItsModAsksFor() {
		check(HudBox.ofEdges(229, 3, 411, 17).equals(HudRefs.bossBar(229, 12, 60, false, 19)), "vanilla's bar and the name over it");
		check(HudBox.ofEdges(170, 3, 470, 17).equals(HudRefs.bossBar(229, 12, 300, false, 19)), "a name wider than the bar");
		check(HudBox.ofEdges(229, 3, 411, 17).equals(HudRefs.bossBar(229, 12, 60, false, 46)),
				"not cancelled it is vanilla's, however far the next one is");
		check(HudBox.ofEdges(180, 3, 460, 37).equals(HudRefs.bossBar(229, 12, 60, true, 25)), "a mod's own bar, down to the next one");
		check(HudBox.ofEdges(180, 3, 460, 58).equals(HudRefs.bossBar(229, 12, 60, true, 46)), "a higher one");
		check(HudRefs.bossBar(229, 12, 60, true, 0) == null, "a cancelled bar that asks for no room");
		HudBox stamina = CoreHudLayout.staminaReserved(CoreHudLayout.READOUT_ROOM, 640);
		HudSpec bar = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, stamina);
		HudFrameState wither = frame(640, 360).withBossBars(HudRefs.bossBar(229, 12, 60, true, 46));
		check(at(pack(wither, List.of(bar)), bar.id()).y() == 59, "the stamina bar goes under a Wither's frame of a mod's own");
	}

	private static HudFrameState vanillaBars(int width, int height, int bars) {
		return frame(width, height).withBossBars(HudBox.ofEdges(width / 2 - 91, 3, width / 2 + 91, 12 + 19 * (bars - 1) + 5));
	}

	/** The skill bar as it is drawn at most, 201 wide, with the band it keeps. */
	private static HudSpec skillBar(int height) {
		return CoreHudLayout.template(CoreHudLayout.SKILL_BAR).box(f -> CoreHudLayout.skillBar(201, height, false))
				.reserved(f -> CoreHudLayout.skillBarReserved(height, false)).visible(() -> true).build();
	}

	private static HudSpec bossBarRows(HudBox box) {
		return HudSpec.builder("addon:boss_bar_rows", "addon").stack(HudStack.TOP_CENTRE, HudTier.INLINE).bossBarRows()
				.box(f -> box).visible(() -> true).build();
	}

	// vanilla's boss bars never move: what of the column would lie on them goes under them, the rest keeps its place
	private static void theColumnGoesUnderVanillasBossBars() {
		HudBox stamina = CoreHudLayout.staminaReserved(CoreHudLayout.READOUT_ROOM, 640);
		check(stamina.equals(HudBox.ofEdges(81, 13, 340, 26)), "the stamina bar with its number's room: " + stamina);
		HudBox range = CoreHudLayout.standRange(132, true, false, 640);
		HudSpec icon = member("jojo_ripples:power_icon", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.powerIcon());
		HudSpec staminaSpec = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, stamina);
		HudSpec energySpec = member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, false, 640));
		HudSpec rangeSpec = member("jojo_ripples:stand_range", HudStack.TOP_LEFT, HudTier.PERSISTENT, range);
		HudSpec togglesSpec = member("jojo_ripples:stand_toggles", HudStack.TOP_LEFT, HudTier.TRANSIENT, CoreHudLayout.standToggles(3));
		HudSpec skillBar = skillBar(85);
		HudSpec notice = member("addon:notice", HudStack.TOP_CENTRE, HudTier.TRANSIENT, new HudBox(400, 5, 60, 9));
		List<HudSpec> specs = List.of(icon, staminaSpec, energySpec, rangeSpec, togglesSpec, skillBar, notice);
		for (int bars = 1; bars <= 3; bars++) {
			HudFrameState frame = vanillaBars(640, 400, bars);
			int under = frame.ref(HudRef.BOSS_BARS).bottom() + 1;
			HudPacker.Result packed = pack(frame, specs);
			String with = " with " + bars + " boss bars: ";
			check(at(packed, icon.id()).equals(CoreHudLayout.powerIcon()), "the power icon beside the bars keeps its place" + with
					+ at(packed, icon.id()));
			check(at(packed, staminaSpec.id()).equals(stamina.at(81, under)), "the stamina bar goes 1 px under the bars" + with
					+ at(packed, staminaSpec.id()));
			check(at(packed, energySpec.id()).y() == Math.max(27, under + 14) && at(packed, skillBar.id()).y() == Math.max(50, under + 2 * 14),
					"the energy bar and the skill bar follow it" + with + at(packed, skillBar.id()));
			check(at(packed, rangeSpec.id()).equals(range.at(range.x(), under)) && at(packed, togglesSpec.id()).y() == under + 21 + 1,
					"the range goes 1 px under the bars, the toggles under it" + with + at(packed, rangeSpec.id()));
			check(at(packed, notice.id()).y() == under + 21 + 4, "a notice of the top centre goes under both" + with
					+ at(packed, notice.id()));
		}
		HudBox beside = new HudBox(100, 5, 129, 10);
		HudSpec besideSpec = member("addon:beside", HudStack.TOP_LEFT, HudTier.PERSISTENT, beside);
		check(at(pack(vanillaBars(640, 400, 1), List.of(besideSpec)), besideSpec.id()).equals(beside),
				"a row that ends at the bars' left end (229) stays: they do not cover it");
		check(!pack(vanillaBars(960, 540, 3), List.of(staminaSpec, energySpec, skillBar)).pushed(staminaSpec.id()),
				"960 wide the bars start right of the column (389): it stays");
	}

	// The World Over Heaven's soul row at rest ends left of the boss bars: nothing of them touches it, but it stands under the
	// power bars, which go under them, and follows these; what stands beside the bars, under nothing, stays
	private static void whatStandsUnderAnotherStaysUnderIt() {
		HudSpec stamina = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.staminaReserved(CoreHudLayout.READOUT_ROOM, 640));
		HudSpec energy = member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, false, 640));
		HudSpec souls = member("addon:souls", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(81, 28, 80, 9));
		HudSpec beside = member("addon:beside", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(420, 28, 60, 9));
		HudSpec skillBar = skillBar(85);
		for (int bars = 0; bars <= 3; bars++) {
			HudFrameState frame = bars == 0 ? frame(640, 400) : vanillaBars(640, 400, bars);
			String with = " with " + bars + " boss bars: ";
			for (boolean power : new boolean[] {false, true}) {
				HudPacker.Result packed = pack(frame, power ? List.of(stamina, energy, souls, beside, skillBar)
						: List.of(stamina, souls, beside, skillBar));
				HudBox over = at(packed, power ? energy.id() : stamina.id());
				HudBox row = at(packed, souls.id());
				check(row.equals(new HudBox(81, Math.max(28, over.bottom() + 1), 80, 9)), "the soul row stays right under the bar over it"
						+ with + row + " and " + over);
				check(at(packed, skillBar.id()).y() >= row.bottom() + 1, "the skill bar stays under the soul row" + with
						+ at(packed, skillBar.id()));
				check(!packed.pushed(beside.id()), "what stands right of the bars keeps its place" + with + at(packed, beside.id()));
			}
		}
	}

	// an add-on's boss bars, here with a title of 276 px, are placed first, centred under vanilla's bars and under the effect
	// icons their titles reach; all else keeps off them
	private static void bossBarRowsStandUnderVanillas() {
		HudBox own = new HudBox(182, 3, 276, 33);
		HudSpec ownRows = bossBarRows(own);
		HudSpec stamina = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.stamina(false, false, 640));
		HudSpec notice = member("addon:notice", HudStack.TOP_CENTRE, HudTier.TRANSIENT, new HudBox(290, 5, 60, 9));
		HudPacker.Result alone = pack(frame(640, 400), List.of(stamina, ownRows, notice));
		check(at(alone, ownRows.id()).equals(own), "with no vanilla bar the rows take vanilla's place: " + at(alone, ownRows.id()));
		check(at(alone, stamina.id()).y() == 36 + 1 && at(alone, notice.id()).y() == 36 + 4, "the column and the notice go under them");
		HudBox second = new HudBox(182, 22, 276, 14);
		HudPacker.Result under = pack(vanillaBars(640, 400, 1), List.of(stamina, bossBarRows(second)));
		check(at(under, ownRows.id()).equals(second), "right under vanilla's bar they stay: " + at(under, ownRows.id()));
		check(at(under, stamina.id()).y() == 36 + 1, "the stamina bar goes under both: " + at(under, stamina.id()));
		check(at(pack(vanillaBars(640, 400, 1), List.of(bossBarRows(second.at(182, 3)))), ownRows.id()).y() == 17 + 4,
				"rows that start on vanilla's bar go under it");

		HudBox wideRow = new HudBox(182, 3, 276, 14);
		HudSpec rows = bossBarRows(wideRow);
		HudFrameState eight = frame(640, 400).withEffects(8, 0);
		HudPacker.Result icons = pack(eight, List.of(rows));
		check(at(icons, rows.id()).equals(wideRow.at(182, 25 + 4)),
				"the row its title takes into the eight icons goes under them: " + at(icons, rows.id()));
		check(HudResolver.resolve(rows, wideRow, null, icons, eight).screenBox().equals(wideRow.at(182, 29)),
				"and is drawn there through its placement");
		check(at(pack(frame(640, 400).withEffects(6, 0), List.of(rows)), rows.id()).equals(wideRow), "six icons leave it its place");
		HudSpec ledger = member("addon:ledger", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(435, 1, 204, 9));
		HudPacker.Result first = pack(frame(640, 400), List.of(rows, ledger));
		check(at(first, rows.id()).equals(wideRow) && at(first, ledger.id()).equals(new HudBox(435, 17 + 1, 204, 9)),
				"the ledger the title reaches goes under the row: " + at(first, ledger.id()));
		HudPacker.Result both = pack(eight, List.of(rows, ledger));
		check(at(both, ledger.id()).y() == 29 + 14 + 1, "and under the row that went under the icons: " + at(both, ledger.id()));
		HudSpec wideLedger = member("addon:ledger", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(275, 1, 204, 9));
		HudPacker.Result narrow = pack(vanillaBars(480, 270, 1), List.of(wideLedger));
		check(at(narrow, wideLedger.id()).equals(new HudBox(275, 17 + 1, 204, 9)),
				"480 wide: the ledger goes under vanilla's bar it reaches: " + at(narrow, wideLedger.id()));
		HudSpec badge = member("addon:badge", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(470, 6, 9, 9));
		check(at(pack(vanillaBars(480, 270, 1), List.of(badge)), badge.id()).equals(new HudBox(470, 6, 9, 9)),
				"one beside the bars keeps its place");
		boolean refused = false;
		try {
			HudSpec.builder("addon:rows", "addon").stack(HudStack.TOP_LEFT, HudTier.INLINE).bossBarRows().build();
		}
		catch (IllegalArgumentException expected) {
			refused = true;
		}
		check(refused, "boss bar rows outside TOP_CENTRE are refused");
	}

	// at 480x270 a tall bar of the column under vanilla's bar and an add-on's row would run onto the action bar: the row goes
	// aside, right of the column, and the column takes its room back; a row too wide for any place aside stays centred. The
	// skill bar, whose height changes in play, moves neither
	private static void bossBarRowsGoAsideWhereTheColumnHasNoRoom() {
		HudFrameState frame = vanillaBars(480, 270, 1);
		HudSpec stamina = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.stamina(false, false, 480));
		HudBox row = new HudBox(126, 22, 228, 14);
		HudSpec rows = bossBarRows(row);
		HudSpec shortBar = skillBar(107);
		HudPacker.Result fits = pack(frame, List.of(stamina, rows, shortBar));
		check(at(fits, rows.id()).equals(row) && at(fits, stamina.id()).y() == 37 && at(fits, shortBar.id()).y() == 51,
				"with room under the row the column goes there: " + at(fits, rows.id()) + " " + at(fits, shortBar.id()));
		HudSpec tallBar = skillBar(146);
		check(51 + 146 > frame.ref(HudRef.ACTION_BAR).y(), "under the row the tall skill bar would reach the action bar");
		HudPacker.Result still = pack(frame, List.of(stamina, rows, tallBar));
		check(at(still, rows.id()).equals(row) && at(still, stamina.id()).y() == 37 && at(still, tallBar.id()).y() == 51,
				"the row and the stamina bar stay as with the short one: " + at(still, rows.id()) + " " + at(still, stamina.id()));
		HudBox place = new HudBox(72, 40, 150, 146);
		HudSpec tall = member("addon:tall", HudStack.TOP_LEFT, HudTier.PERSISTENT, place);
		HudPacker.Result aside = pack(frame, List.of(stamina, rows, tall));
		check(at(aside, rows.id()).equals(new HudBox(217 + 4, 22, 228, 14)),
				"the row goes right of the stamina bar by its gap and stays under vanilla's: " + at(aside, rows.id()));
		check(at(aside, stamina.id()).y() == 18 && at(aside, tall.id()).equals(place),
				"and the column goes under vanilla's bar alone: " + at(aside, tall.id()));
		HudBox wide = new HudBox(102, 22, 276, 14);
		HudPacker.Result shut = pack(frame, List.of(stamina, bossBarRows(wide), tall));
		check(at(shut, rows.id()).equals(wide) && at(shut, stamina.id()).y() == 37,
				"a row too wide for a place aside stays under vanilla's bar: " + at(shut, rows.id()));
	}

	// what comes and goes is placed after everything that stays, whatever stack comes first
	private static void whatComesAndGoesMovesNothingThatStays() {
		HudFrameState frame = frame(640, 400);
		HudSpec toggles = member("jojo_ripples:stand_toggles", HudStack.TOP_LEFT, HudTier.TRANSIENT, CoreHudLayout.standToggles(3));
		HudBox place = new HudBox(320, 4, 32, 32);
		HudSpec eye = member("addon:eye", HudStack.TOP_CENTRE, HudTier.PERSISTENT, place);
		HudPacker.Result packed = pack(frame, List.of(toggles, eye));
		check(at(packed, eye.id()).equals(place), "the toggles of the first stack leave a later stack's eye its place: " + at(packed, eye.id()));
		check(at(packed, toggles.id()).y() == 36 + 1, "and go under it: " + at(packed, toggles.id()));
		HudSpec clock = member("jojo_ripples:sunset_clock", HudStack.MESSAGES, HudTier.PERSISTENT, new HudBox(60, 340, 90, 9));
		HudSpec training = member("jojo_ripples:hamon_training", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT, new HudBox(7, 330, 109, 55));
		HudPacker.Result corner = pack(frame, List.of(training, clock));
		check(at(corner, clock.id()).equals(new HudBox(60, 340, 90, 9)) && at(corner, training.id()).bottom() == 340 - 2,
				"the corner's lines leave the clock its place: " + at(corner, training.id()));
	}

	// at 480x270 the bars' column ends at 241 and Tomb of the Boom's lines start at 251: under a row that takes them onto the
	// crosshair they go right, beside it, never left over the bars; a bar of the column goes left, never right
	private static void textColumnsStayOutOfTheBarsColumn() {
		HudFrameState frame = frame(480, 270).withIndicator(AttackIndicatorStatus.CROSSHAIR);
		HudBox area = HudPacker.crosshairArea(frame);
		HudSpec top = member("addon:a_row", HudStack.TOP_LEFT, HudTier.INLINE, new HudBox(251, 28, 222, 40));
		HudSpec lines = member("addon:lines", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(251, 28, 222, 59));
		check(at(pack(frame, List.of(top, lines)), lines.id()).equals(new HudBox(area.right() + 1, 69, 222, 59)),
				"the lines go beside the crosshair, out of the bars' column: " + at(pack(frame, List.of(top, lines)), lines.id()));
		HudSpec wall = member("addon:a_wall", HudStack.TOP_LEFT, HudTier.INLINE, new HudBox(72, 12, 169, 100));
		HudSpec bar = member("addon:bar", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(72, 28, 160, 16));
		check(at(pack(frame, List.of(wall, bar)), bar.id()).equals(new HudBox(area.x() - 1 - 160, 113, 160, 16)),
				"a bar of the column that would lie on the crosshair goes left of it: " + at(pack(frame, List.of(wall, bar)), bar.id()));
	}

	// the training lines climb over what fills their corner, but not onto the top band: beside, or they stay in the corner
	private static void cornerStaysUnderTheTopBand() {
		HudFrameState frame = frame(480, 270);
		HudSpec skillBar = skillBar(143);
		HudBox place = new HudBox(7, 210, 109, 55);
		HudSpec training = member("jojo_ripples:hamon_training", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT, place);
		HudSpec shell = member("addon:shell", HudStack.HOTBAR_OFF_SIDE, HudTier.PERSISTENT, new HudBox(89, 247, 29, 24));
		check(at(pack(frame, List.of(skillBar, training)), training.id()).equals(place), "with room under the skill bar they stay");
		HudPacker.Result beside = pack(frame, List.of(skillBar, training, shell));
		HudBox hotbar = frame.ref(HudRef.HOTBAR);
		check(at(beside, training.id()).equals(new HudBox(hotbar.right() + 2, 210, 109, 55)),
				"over the shell they would climb onto the skill bar: they go right of the hotbar: " + at(beside, training.id()));
		HudSpec right = member("addon:right", HudStack.HOTBAR_MAIN_SIDE, HudTier.PERSISTENT, new HudBox(333, 40, 147, 230));
		HudPacker.Result shut = pack(frame, List.of(skillBar, training, shell, right));
		check(at(shut, training.id()).equals(place.at(7, 247 - 2 - 55)),
				"with no place beside they stay in the corner, over the shell: " + at(shut, training.id()));
	}

	// at 480x270 the ledger stands over the action bar's right end, the core's effect column beside it: the ledger first, so
	// that the pair, pushed down, ends beside the action bar and not on it; at 640x400 neither is over it: the core first
	private static void theLineOverTheActionBarGoesFirstAtTheTopRight() {
		HudSpec column = member("jojo_ripples:stand_effects", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(405, 57, 74, 50));
		HudSpec ledger = member("addon:ledger", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(275, 1, 204, 9));
		HudSpec lines = member("addon:lines", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(260, 0, 220, 130));
		HudPacker.Result packed = pack(frame(480, 270), List.of(column, ledger, lines));
		check(at(packed, ledger.id()).y() == 131 && at(packed, column.id()).y() == 141,
				"480 wide: the ledger, then the effect column: " + at(packed, ledger.id()) + " " + at(packed, column.id()));
		HudSpec wideColumn = member(column.id(), HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(565, 57, 74, 50));
		HudSpec wideLedger = member(ledger.id(), HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(435, 1, 204, 9));
		HudSpec wideLines = member(lines.id(), HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(420, 0, 220, 130));
		HudPacker.Result wide = pack(frame(640, 400), List.of(wideColumn, wideLedger, wideLines));
		check(at(wide, column.id()).y() == 131 && at(wide, ledger.id()).y() == 182,
				"640 wide: the core's effect column, then the ledger: " + at(wide, column.id()) + " " + at(wide, ledger.id()));
	}

	// a wide member under the effect icons goes down with all that is under it, its compact shape beside them stays up; with
	// room for the wide one, or where that ends higher, it keeps it; one the player placed has its first shape
	private static void aCompactShapeIsTakenWhereItEndsHigher() {
		HudBox wide = new HudBox(72, 12, 227, 16);
		HudBox compact = new HudBox(72, 12, 169, 21);
		HudSpec bar = HudSpec.builder("addon:bar", "addon").stack(HudStack.TOP_LEFT, HudTier.PERSISTENT).box(f -> wide)
				.compact(f -> compact).visible(() -> true).build();
		HudSpec under = member("addon:under", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(72, 29, 169, 16));
		HudFrameState icons = new HudFrameState(480, 270, 2, true, null, 39, 39, false, false, 8, 0, false, null, text -> 0);
		HudPacker.Result packed = pack(icons, List.of(bar, under));
		check(packed.compacted().equals(Set.of(bar.id())) && at(packed, bar.id()).equals(compact) && !packed.pushed(bar.id())
				&& at(packed, under.id()).y() == 34, "beside the icons the compact shape stays: " + at(packed, bar.id()));
		Placement.Fixed drawn = HudResolver.resolve(bar, wide, null, packed, icons);
		check(drawn.screenBox().equals(compact) && drawn.defaultBox().equals(compact), "it is drawn in the shape packed: " + drawn);
		HudPacker.Result free = pack(frame(480, 270), List.of(bar, under));
		check(free.compacted().isEmpty() && at(free, bar.id()).equals(wide) && at(free, under.id()).y() == 29, "with room its first shape");
		check(HudResolver.resolve(bar, wide, null, free, frame(480, 270)).screenBox().equals(wide), "and it is drawn in that");
		HudSpec over = member("jojo_ripples:over", HudStack.TOP_LEFT, HudTier.INLINE, new HudBox(72, 12, 169, 20));
		HudPacker.Result both = pack(icons, List.of(over, bar));
		check(both.compacted().isEmpty() && at(both, bar.id()).equals(wide.at(72, 33)),
				"pushed past the icons by both, the shape that ends higher: " + at(both, bar.id()));
		HudPacker.Result placed = HudPacker.pack(icons, List.of(bar), spec -> true, id -> true);
		check(placed.compacted().isEmpty() && HudResolver.resolve(bar, wide, new HudPlacement(100, 100, 1), placed, icons).screenBox().w()
				== wide.w(), "one the player placed keeps its first shape");
		check(bar.toBuilder().build().compact(icons).equals(compact) && under.compact(icons) == null, "a copy of the spec keeps the shape");
		boolean refused = false;
		try {
			HudSpec.builder("addon:line", "addon").stack(HudStack.MESSAGES, HudTier.PERSISTENT).compact(f -> compact).build();
		}
		catch (IllegalArgumentException e) {
			refused = true;
		}
		check(refused, "only a member of a stack that goes down has one");
	}

	// the skill bar keeps its whole band under the bars above it, but nothing beside the crosshair moves it: not what only the
	// empty end of its band reaches, and Soft and Wet's heat meter, which its bar's end reaches at 427 wide, goes under it
	private static void theSkillBarKeepsItsPlaceBesideTheCrosshair() {
		for (int[] size : new int[][] {{480, 270}, {427, 240}}) {
			HudFrameState frame = frame(size[0], size[1]).withIndicator(AttackIndicatorStatus.CROSSHAIR);
			String where = " at " + size[0] + "x" + size[1] + ": ";
			HudSpec speed = HudSpec.builder("jojo_ripples:stand_speed", "jojo_ripples").stack(HudStack.CROSSHAIR_RIGHT, HudTier.PERSISTENT)
					.box(CoreHudLayout::standSpeed).visible(() -> true).build();
			HudSpec bar = skillBar(74);
			HudPacker.Result remote = pack(frame, List.of(bar, speed));
			check(at(remote, bar.id()).y() == 50 && !remote.pushed(speed.id()), "the speed bar leaves the skill bar its place" + where
					+ at(remote, bar.id()));
			HudBox place = new HudBox((size[0] - 15) / 2 - 55, (size[1] - 15) / 2 + 4, 51, 8);
			HudSpec heat = member("addon:heat", HudStack.CROSSHAIR_LEFT, HudTier.PERSISTENT, place);
			HudSpec seven = CoreHudLayout.template(CoreHudLayout.SKILL_BAR).box(f -> CoreHudLayout.skillBar(159, 74, false))
					.reserved(f -> CoreHudLayout.skillBarReserved(74, false)).visible(() -> true).build();
			HudPacker.Result shooting = pack(frame, List.of(seven, heat));
			check(at(shooting, seven.id()).y() == 50, "the heat meter leaves the skill bar its place" + where + at(shooting, seven.id()));
			check(at(shooting, heat.id()).equals(size[0] == 480 ? place : place.at(place.x(), 50 + 74 + 2)),
					"the heat meter stands beside the bar's end or under it" + where + at(shooting, heat.id()));
			HudSpec long3 = CoreHudLayout.template(CoreHudLayout.SKILL_BAR).box(f -> CoreHudLayout.skillBar(159, 96, false))
					.reserved(f -> CoreHudLayout.skillBarReserved(96, false)).visible(() -> true).build();
			check(at(pack(frame, List.of(long3, heat)), heat.id()).equals(place), "never so low that it leaves the crosshair" + where);
			HudSpec second = member("addon:heat2", HudStack.CROSSHAIR_LEFT, HudTier.PERSISTENT, place);
			check(at(pack(frame, List.of(heat, second)), second.id()).equals(place.at(place.x() - 2 - 51, place.y())),
					"two of them stand side by side" + where);
		}
	}

	// King Crimson's countdown and Wall Eyes' bar under the crosshair at 480x270: the empty end of the skill bar's band does not
	// push them down, and what would push them onto the action bar sends them beside it
	private static void whatStandsUnderTheCrosshairKeepsOffTheActionBar() {
		HudFrameState frame = frame(480, 270).withIndicator(AttackIndicatorStatus.CROSSHAIR);
		HudBox seconds = new HudBox(215, 163, 51, 12);
		HudSpec countdown = member("addon:countdown", HudStack.CROSSHAIR_BELOW, HudTier.TRANSIENT, seconds);
		HudSpec bar = skillBar(130);
		HudPacker.Result packed = pack(frame, List.of(bar, countdown));
		check(at(packed, bar.id()).bottom() == 180 && at(packed, countdown.id()).equals(seconds),
				"the countdown keeps its place beside the skill bar's end: " + at(packed, countdown.id()));
		HudBox strip = new HudBox(165, 151, 150, 16);
		HudSpec pairing = member("addon:pairing", HudStack.CROSSHAIR_BELOW, HudTier.TRANSIENT, strip);
		HudSpec clock = member("jojo_ripples:sunset_clock", HudStack.MESSAGES, HudTier.PERSISTENT, new HudBox(195, 175, 90, 9));
		int foot = HudRefs.crosshairIndicator(frame).bottom();
		check(at(pack(frame, List.of(pairing)), pairing.id()).equals(strip.at(165, foot + 2)), "alone it goes under the attack indicator");
		HudBox beside = at(pack(frame, List.of(pairing, clock)), pairing.id());
		check(beside.equals(strip.at(frame.ref(HudRef.CROSSHAIR).right() + 2, 151)),
				"with the sunset clock under it, beside the crosshair's foot and not on the action bar: " + beside);
		HudSpec wall = member("addon:wall", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(0, 145, 480, 30));
		check(at(pack(frame, List.of(pairing, wall)), pairing.id()).equals(strip.at(165, 175 + 2)),
				"with no place beside, where it went down to: " + at(pack(frame, List.of(pairing, wall)), pairing.id()));
		// riding under water the action bar rises onto the countdown's own place, which nothing else pushes it off
		HudFrameState riding = frame(480, 270).withStatus(49, 89);
		HudBox text = riding.ref(HudRef.ACTION_BAR);
		check(seconds.overlaps(text), "the raised action bar lies on the countdown's own place: " + text);
		HudBox aside = at(pack(riding, List.of(countdown)), countdown.id());
		check(aside.equals(seconds.at(text.right() + 2, seconds.y())), "the countdown goes beside it, the right first: " + aside);
	}

	// lines that the crosshair holds on the action bar or on a line before them go sideways to where they are clear, beside the
	// crosshair as high as its area at most: a revolver with five Pistols in one chamber, the training's lines over it
	private static void linesHeldOnSomethingGoWhereTheyAreClear() {
		HudFrameState frame = frame(480, 270).withStatus(49, 49).withIndicator(AttackIndicatorStatus.CROSSHAIR);
		HudBox area = HudPacker.crosshairArea(frame);
		int top = frame.ref(HudRef.ACTION_BAR).y();
		HudBox six = new HudBox(187, 270 - 112, 188, 48);
		HudSpec revolver = member("addon:revolver", HudStack.MESSAGES, HudTier.PERSISTENT, six);
		HudPacker.Result packed = pack(frame, List.of(revolver));
		check(at(packed, revolver.id()).equals(new HudBox(area.right() + 2, top - 2 - 48, 188, 48)),
				"the revolver goes beside the crosshair, over the action bar: " + at(packed, revolver.id()));
		HudBox high = new HudBox(187, 206 - 80, 188, 80);
		HudSpec higher = member("addon:higher", HudStack.MESSAGES, HudTier.PERSISTENT, high);
		check(top - 2 - 80 < area.y() && at(pack(frame, List.of(higher)), higher.id()).equals(high),
				"one that would rise past the crosshair stays: " + at(pack(frame, List.of(higher)), higher.id()));

		HudFrameState wide = frame(640, 360).withStatus(49, 49).withIndicator(AttackIndicatorStatus.CROSSHAIR);
		HudSpec own = member(revolver.id(), HudStack.MESSAGES, HudTier.PERSISTENT, new HudBox(267, 226, 188, 48));
		HudBox done = new HudBox(203, 252, 234, 22);
		HudSpec lines = member("jojo_ripples:hamon_exercise_done", HudStack.MESSAGES, HudTier.TRANSIENT, done);
		HudPacker.Result both = pack(wide, List.of(own, lines));
		check(at(both, own.id()).x() == 267 && at(both, lines.id()).equals(done.at(320 + 16 + 2, 226 - 2 - 22)),
				"the lines go beside the crosshair, over the revolver that leaves them no room under it: " + at(both, lines.id()));
	}

	// vanilla's bar and an add-on's row at 480x270: the row goes aside for a bar of the column that would reach the crosshair,
	// not for what comes and goes, nor for what stands right of the column; a member that ends on the action bar goes aside
	private static void onlyTheBarsThatStayTakeTheRowsAside() {
		HudFrameState frame = vanillaBars(480, 270, 1);
		HudBox area = HudPacker.crosshairArea(frame);
		HudSpec stamina = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.staminaReserved(CoreHudLayout.READOUT_ROOM, 480));
		HudBox tall = new HudBox(145, 22, 190, 87);
		HudPacker.Result reached = pack(frame, List.of(stamina, bossBarRows(tall)));
		check(109 + 1 + 13 > area.y() && at(reached, "addon:boss_bar_rows").equals(tall.at(276 + 4, 22)) && at(reached, stamina.id()).y() == 18,
				"rows that take the stamina bar's number onto the crosshair go aside: " + at(reached, "addon:boss_bar_rows"));
		HudBox row = new HudBox(126, 22, 228, 14);
		HudSpec passing = member("addon:passing", HudStack.TOP_LEFT, HudTier.TRANSIENT, new HudBox(4, 100, 160, 40));
		HudPacker.Result comes = pack(frame, List.of(stamina, bossBarRows(row), skillBar(107), passing));
		check(at(comes, passing.id()).bottom() > frame.ref(HudRef.ACTION_BAR).y() && at(comes, "addon:boss_bar_rows").equals(row),
				"the row stays for one that comes and goes under the skill bar: " + at(comes, "addon:boss_bar_rows"));
		HudBox shortRow = new HudBox(200, 22, 100, 14);
		HudSpec wall = member("addon:wall", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(251, 28, 229, 165));
		HudPacker.Result beside = pack(frame, List.of(bossBarRows(shortRow), wall));
		check(at(beside, wall.id()).bottom() > frame.ref(HudRef.ACTION_BAR).y() && at(beside, "addon:boss_bar_rows").equals(shortRow),
				"the row stays for lines right of the bars' column: " + at(beside, "addon:boss_bar_rows"));

		HudSpec lines = member("addon:lines", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(303, 12, 60, 175));
		HudSpec toggles = member("addon:toggles", HudStack.TOP_LEFT, HudTier.TRANSIENT, new HudBox(303, 12, 52, 16));
		HudPacker.Result low = pack(frame(480, 270), List.of(lines, toggles));
		check(at(low, toggles.id()).equals(new HudBox(303 - 1 - 52, 12, 52, 16)),
				"a member that would end on the action bar goes aside: " + at(low, toggles.id()));

		HudFrameState owner = frame(640, 400).withIndicator(AttackIndicatorStatus.CROSSHAIR);
		HudSpec band = member("addon:a_band", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(0, 28, 640, 140));
		HudSpec left = member("addon:b_left", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(0, 172, 260, 30));
		HudSpec right = member("addon:c_right", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(340, 172, 300, 20));
		HudSpec rows = member("addon:rows", HudStack.TOP_CENTRE, HudTier.TRANSIENT, new HudBox(251, 28, 92, 32));
		HudPacker.Result highest = pack(owner, List.of(band, left, right, rows));
		check(at(highest, rows.id()).equals(new HudBox(340, 192 + 4, 92, 32)),
				"beside the crosshair where it ends highest, not where it is nearest: " + at(highest, rows.id()));
	}

	// (7)
	private static void xpSlotGoesToTheHighestPriority() {
		HudFrameState frame = frame(640, 400);
		HudSpec exp = claimant("jojo_ripples:stand_exp", 8);
		HudSpec virus = claimant("jojo_ripples:stand_virus_xp", 7);
		HudSpec soul = claimant("jojo_ripples:soul_timer", 2);
		HudSpec downed = claimant("addon:downed_timer", 3);
		List<HudSpec> all = List.of(exp, virus, soul, downed);

		HudPacker.Result everyone = pack(frame, all);
		check(everyone.slotWinner().equals(soul.id()), "priority 2 wins");
		check(everyone.slotLosers().equals(Set.of(exp.id(), virus.id(), downed.id())), "the rest lose");
		check(everyone.hidesVanillaExperience() && !everyone.hidesJumpMeter(), "a mod winner hides vanilla's bar");
		check(!HudResolver.resolve(exp, CoreHudLayout.standExp(frame), null, everyone, frame).shown(), "a loser draws nothing");
		check(HudResolver.resolve(soul, CoreHudLayout.soulTimer(frame), null, everyone, frame).shown(), "the winner draws");

		HudPacker.Result nobody = HudPacker.pack(frame, all, spec -> false, id -> false);
		check(nobody.slotWinner().equals(HudPacker.VANILLA_EXPERIENCE) && !nobody.hidesVanillaExperience(), "vanilla keeps its slot");

		HudFrameState mounted = frame.withVehicle(true);
		HudPacker.Result jump = pack(mounted, List.of(exp));
		check(jump.slotWinner().equals(HudPacker.VANILLA_JUMP_METER) && jump.slotLosers().contains(exp.id()),
				"the jump meter (4) outranks the Stand's bar (8)");
		check(!jump.hidesVanillaExperience() && !jump.hidesJumpMeter(), "nothing of vanilla is hidden then");
		HudPacker.Result soulRiding = pack(mounted, List.of(exp, soul));
		check(soulRiding.slotWinner().equals(soul.id()) && soulRiding.hidesJumpMeter(), "the soul timer (2) outranks the jump meter");

		HudPacker.Result movedSoul = HudPacker.pack(frame, all, spec -> spec != downed, id -> id.equals(soul.id()));
		check(movedSoul.slotWinner().equals(virus.id()), "a moved claimant leaves the choice");
		check(movedSoul.slotLosers().equals(Set.of(exp.id())), "and is no loser");
		HudPacker.Result onlyMoved = HudPacker.pack(frame, all, spec -> spec == exp, id -> id.equals(exp.id()));
		check(onlyMoved.slotWinner().equals(HudPacker.VANILLA_EXPERIENCE) && onlyMoved.hidesVanillaExperience(),
				"a moved claimant still hides vanilla's bar while it shows");
		check(onlyMoved.slotLosers().isEmpty(), "and loses nothing");
		HudPacker.Result movedRiding = HudPacker.pack(mounted, all, spec -> spec == soul, id -> id.equals(soul.id()));
		check(movedRiding.hidesJumpMeter(), "a moved claimant that outranks the jump meter still hides it");
		Placement.Fixed movedPlaced = HudResolver.resolve(soul, CoreHudLayout.soulTimer(frame), new HudPlacement(0, -40, 1), movedSoul, frame);
		check(movedPlaced.shown() && movedPlaced.moved(), "a moved claimant draws at its place");

		HudSpec tieA = claimant("addon:a", 5);
		HudSpec tieB = claimant("addon:b", 5);
		check(pack(frame, List.of(tieB, tieA)).slotWinner().equals("addon:a"), "equal priorities go by id");
	}

	// (8)
	private static void statusRowsReserveOnlyWhileUnmoved() {
		check(HudPacker.statusRowReserve(10, false) == 10, "an unmoved status row takes its height");
		check(HudPacker.statusRowReserve(10, true) == 0, "a moved one leaves the column");
		List<Integer> sizes = new ArrayList<>();
		for (int row : new int[] {0, 9, 10}) {
			sizes.add(HudPacker.statusRowReserve(row, false) - HudPacker.statusRowReserve(row, true));
		}
		check(sizes.equals(List.of(0, 9, 10)), "the reserve is the row's height");
	}

	// (9) the classic look (UiLook.CLASSIC) has the official port's places: the energy bar on the stamina bar's row (under
	// it while both show, where the official drew one over the other), the range at 301, the skill bar at (4, 44) with the
	// toggles under it
	private static void classicLookPacksAsTheOfficial() {
		HudFrameState frame = frame(640, 400);
		HudBox stamina = CoreHudLayout.stamina(false, true, 640);
		HudSpec staminaSpec = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, stamina);
		for (CoreHudLayout.Energy energy : CoreHudLayout.Energy.values()) {
			HudBox onRow = CoreHudLayout.classicEnergy(energy, false);
			HudPacker.Result alone = pack(frame, List.of(member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT, onRow)));
			check(at(alone, "jojo_ripples:power_energy").equals(onRow) && onRow.equals(CoreHudLayout.energy(energy, true, 640)),
					"classic: alone the " + energy + " bar stays on the stamina bar's row");
			HudPacker.Result both = pack(frame, List.of(staminaSpec, member("jojo_ripples:power_energy", HudStack.TOP_LEFT,
					HudTier.PERSISTENT, CoreHudLayout.classicEnergy(energy, true))));
			check(at(both, "jojo_ripples:stamina").equals(stamina) && at(both, "jojo_ripples:power_energy").y() == stamina.bottom() + 1,
					"classic: the stamina bar first, the " + energy + " bar 1 px under its ink");
			HudBox mini = CoreHudLayout.stamina(true, true, 640);
			HudPacker.Result underMini = pack(frame, List.of(member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, mini),
					member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.classicEnergy(energy, true))));
			check(at(underMini, "jojo_ripples:power_energy").equals(CoreHudLayout.classicEnergy(energy, true))
							&& at(underMini, "jojo_ripples:power_energy").y() > mini.bottom(),
					"classic: under the mini bar the " + energy + " bar keeps the second row");
		}

		HudSpec skillBar = CoreHudLayout.template(CoreHudLayout.SKILL_BAR).box(f -> CoreHudLayout.skillBar(101, 22, true))
				.reserved(f -> CoreHudLayout.skillBarReserved(22, true)).visible(() -> true).build();
		HudSpec resolve = member("jojo_ripples:resolve", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.resolve(true, true));
		HudSpec energy = member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.classicEnergy(CoreHudLayout.Energy.PILLAR_MAN, true));
		HudSpec column = member("jojo_ripples:stand_range", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				new HudBox(CoreHudLayout.CLASSIC_RIGHT_COLUMN_X, 16, 100, 60));
		HudSpec late = member("addon:late", HudStack.TOP_LEFT, HudTier.TRANSIENT, new HudBox(81, 30, 20, 30));
		check(at(pack(frame, List.of(skillBar)), skillBar.id()).y() == 44, "classic: alone the skill bar stays at 44");
		check(at(pack(frame, List.of(skillBar, resolve, column)), skillBar.id()).y() == 44,
				"classic: under the Resolve bar (its multiplier is over the kanji) it stays at the official 44, the range at 301 too");
		HudPacker.Result all = pack(frame, List.of(skillBar, staminaSpec, energy, late));
		check(at(all, "jojo_ripples:power_energy").y() == 28, "classic: Pillar Man's bar goes 1 px under the stamina ink (from 23)");
		check(at(all, skillBar.id()).y() == 46, "classic: LAST goes under everything in its band that stays");
		check(at(all, "addon:late").y() == 46 + 22 + 1, "classic: a transient row goes under them all");

		// the toggles: they come and go, so they follow the skill bar down and never push it
		HudSpec under = CoreHudLayout.template(CoreHudLayout.STAND_TOGGLES)
				.box(f -> CoreHudLayout.classicStandToggles(3, CoreHudLayout.skillBar(101, 22, true).bottom())).visible(() -> true).build();
		check(under.tier() == HudTier.TRANSIENT, "the toggles pack after the skill bar");
		HudPacker.Result hanging = pack(frame, List.of(skillBar, under));
		check(at(hanging, skillBar.id()).y() == 44 && at(hanging, under.id()).equals(new HudBox(4, 67, 52, 16)),
				"classic: the toggles 1 px under the skill bar at (4, 44)");
		HudPacker.Result pushed = pack(frame, List.of(skillBar, staminaSpec, energy, under));
		check(at(pushed, skillBar.id()).y() == 46 && at(pushed, under.id()).y() == 46 + 22 + 1,
				"classic: the toggles follow the skill bar down");
		HudPacker.Result without = pack(frame, List.of(skillBar, staminaSpec, energy));
		check(at(without, skillBar.id()).equals(at(pushed, skillBar.id())), "classic: the toggles never move the skill bar");
		HudSpec corner = CoreHudLayout.template(CoreHudLayout.STAND_TOGGLES).box(f -> CoreHudLayout.standToggles(3, true))
				.visible(() -> true).build();
		check(at(pack(frame, List.of(corner)), corner.id()).equals(new HudBox(4, 4, 52, 16)), "classic: with no skill bar at (4, 4)");

		// vanilla's boss bars keep vanilla's place in this look too: the bars that reach under them go under them
		HudSpec rangeSpec = member("jojo_ripples:stand_range", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.standRange(50, false, true, 640));
		HudPacker.Result packed = pack(vanillaBars(640, 400, 1), List.of(rangeSpec, staminaSpec, resolve, skillBar));
		check(at(packed, staminaSpec.id()).equals(stamina.at(82, 18)) && at(packed, rangeSpec.id()).y() == 18
				&& at(packed, resolve.id()).equals(CoreHudLayout.resolve(true, true)) && at(packed, skillBar.id()).y() == 44,
				"classic: under one bar the stamina bar and the range at 18, the rest at its place: " + at(packed, staminaSpec.id()));
	}

	// an add-on's visibility test may ask HudLayout what shows: asking about an element that never claims the XP slot needs no
	// packing, and asking about the slot while it is being packed is refused (the asker counts as hidden) instead of packing again
	private static void visibilityTestsMayAskWhatShows() {
		HudLayout.beginFrame(frame(640, 400));
		HudSpec bar = member("jojo_ripples:test_bar", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(10, 60, 30, 10));
		HudSpec follower = HudSpec.builder("addon:test_follower", "addon").stack(HudStack.TOP_LEFT, HudTier.TRANSIENT)
				.box(frame -> new HudBox(10, 60, 30, 10)).visible(() -> HudLayout.shown(bar.id())).build();
		HudSpec claimant = claimant("addon:test_claimant", 3);
		HudSpec asker = HudSpec.builder("addon:test_asker", "addon").stack(HudStack.TOP_LEFT, HudTier.TRANSIENT)
				.box(frame -> new HudBox(10, 100, 30, 10)).visible(() -> !HudLayout.isSlotLoser(claimant.id())).build();
		for (HudSpec spec : List.of(bar, follower, claimant, asker)) {
			HudLayout.register(spec);
		}
		check(HudLayout.shown(follower.id()), "an element that shows while another shows");
		// whether an element outside the XP slot shows needs no packing, so the follower's test holds while it is packed
		check(HudLayout.packedShift(follower.id())[1] > 0,
				"an element whose test asks what shows is packed: it goes under the bar it sits on");
		check(HudLayout.hidesVanillaExperience() && !HudLayout.isSlotLoser(claimant.id()),
				"a test asking about the XP slot while it is packed does not pack again: the claimant still takes the slot");
		HudLayout.beginFrame(frame(640, 400));
		check(HudLayout.shown(follower.id()) && HudLayout.shown(claimant.id()), "and the next frame packs as well");
		HudBox box = new HudBox(10, 60, 30, 10);
		HudLayout.beginFrame(frame(640, 400), true);
		check(!HudLayout.shown(bar.id()) && !HudLayout.shown(claimant.id()) && !HudLayout.hidesVanillaExperience()
						&& !HudLayout.place(null, bar.id(), box).shown() && !HudLayout.place(null, "addon:test_unregistered", box).shown(),
				"under a screen that hides the HUD nothing of ours is drawn, and vanilla's experience bar is back");
		HudLayout.beginFrame(frame(640, 400));
		check(HudLayout.shown(bar.id()) && HudLayout.hidesVanillaExperience(), "and all is back with the frame after it");
	}

	/** A layout test of an add-on that runs on a dedicated server (GameTests), which has no client option classes. */
	public static final class ServerPack implements Runnable {
		@Override
		public void run() {
			HudFrameState frame = HudFrameState.plain(480, 270, 2, text -> 0).withOffhand(true).withEffects(8, 0)
					.withBossBars(HudBox.ofEdges(149, 3, 331, 55));
			List<HudSpec> specs = new ArrayList<>();
			for (HudStack stack : HudStack.values()) {
				for (HudTier tier : HudTier.values()) {
					specs.add(member("addon:" + (stack + "_" + tier).toLowerCase(Locale.ROOT), stack, tier, new HudBox(200, 60, 80, 40)));
				}
			}
			HudPacker.Result packed = pack(frame, specs);
			if (packed.packed().size() != specs.size()) {
				throw new AssertionError("the packer placed " + packed.packed().size() + " of " + specs.size());
			}
		}
	}

	private static void packsOnADedicatedServer() throws ReflectiveOperationException {
		ClassLoader here = HudStackSmokeTest.class.getClassLoader();
		String layout = HudPacker.class.getPackageName() + ".";
		ClassLoader server = new ClassLoader(here) {
			@Override
			protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
				if (name.equals("net.minecraft.client.AttackIndicatorStatus")) {
					throw new ClassNotFoundException(name);
				}
				if (!name.startsWith(layout)) {
					return super.loadClass(name, resolve);
				}
				Class<?> loaded = findLoadedClass(name);
				if (loaded != null) {
					return loaded;
				}
				try (InputStream in = here.getResourceAsStream(name.replace('.', '/') + ".class")) {
					byte[] bytes = in.readAllBytes();
					return defineClass(name, bytes, 0, bytes.length);
				}
				catch (IOException e) {
					throw new ClassNotFoundException(name, e);
				}
			}
		};
		Runnable pack = (Runnable) Class.forName(ServerPack.class.getName(), true, server).getConstructor().newInstance();
		String missing = null;
		try {
			pack.run();
		}
		catch (NoClassDefFoundError e) {
			missing = e.getMessage();
		}
		check(missing == null, "with no attack indicator set the packer needs no client option class: " + missing);
		for (Class<?> pure : List.of(HudPacker.class, HudPacker.Result.class, HudRefs.class, HudBox.class, HudStack.class, HudTier.class)) {
			String file = pure.getName().replace('.', '/') + ".class";
			try (InputStream in = here.getResourceAsStream(file)) {
				check(!new String(in.readAllBytes(), StandardCharsets.ISO_8859_1).contains("net/minecraft/client/"),
						"the packer names no client class: " + pure.getSimpleName());
			}
			catch (IOException e) {
				throw new AssertionError(file, e);
			}
		}
		HudFrameState plain = frame(480, 270);
		check(plain.attackIndicatorAt() == null && plain.withIndicator(AttackIndicatorStatus.OFF).attackIndicatorAt() == null
				&& plain.withIndicator(AttackIndicatorStatus.CROSSHAIR).attackIndicatorAt() == HudRef.CROSSHAIR
				&& plain.withIndicator(AttackIndicatorStatus.HOTBAR).attackIndicatorAt() == HudRef.HOTBAR, "the option's three places");
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
