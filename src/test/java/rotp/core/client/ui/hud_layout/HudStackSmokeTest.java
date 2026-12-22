package rotp.core.client.ui.hud_layout;

import java.util.ArrayList;
import java.util.List;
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

	public static void main(String[] args) {
		loneMemberStays();
		collisionsMoveByTheGapInEachDirection();
		orderIsTierThenCoreThenId();
		movedMembersLeaveTheirStack();
		skillBarGoesUnderItsBand();
		obstaclesAreKeptClear();
		laterStacksKeepOffEarlierOnes();
		bottomLeftKeepsOffTheHotbar();
		messagesStayUnderTheCrosshair();
		bossBarsMoveRightOffTheColumn();
		bossBarRowsKeepOffTheTopRight();
		columnGoesUnderBarsThatCannotClearIt();
		topMembersGoAsideAboveTheCrosshair();
		xpSlotGoesToTheHighestPriority();
		statusRowsReserveOnlyWhileUnmoved();
		classicLookPacksAsTheOfficial();
		visibilityTestsMayAskWhatShows();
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
	private static void orderIsTierThenCoreThenId() {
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
		check(at(ids, "jojo_ripples:a").equals(box) && at(ids, "jojo_ripples:b").y() == 71, "then by id");

		HudBox stamina = CoreHudLayout.stamina(false);
		HudBox energy = CoreHudLayout.energy(CoreHudLayout.Energy.VAMPIRE);
		HudPacker.Result shared = pack(frame, List.of(member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, stamina),
				member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT, energy)));
		check(at(shared, "jojo_ripples:stamina").equals(stamina) && at(shared, "jojo_ripples:power_energy").equals(energy),
				"at their places the stamina and energy bars share one socket ink row, which the gap allows: both stay");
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
		HudSpec stamina = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.stamina(false));
		HudSpec energy = member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.energy(CoreHudLayout.Energy.PILLAR_MAN));
		HudSpec column = member("jojo_ripples:stand_range", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				new HudBox(CoreHudLayout.RIGHT_COLUMN_X, 16, 100, 60));
		HudSpec late = member("addon:late", HudStack.TOP_LEFT, HudTier.TRANSIENT, new HudBox(81, 30, 20, 30));

		HudPacker.Result alone = pack(frame, List.of(skillBar));
		check(at(alone, skillBar.id()).y() == CoreHudLayout.SKILL_BAR_Y, "alone it stays at 50");
		HudPacker.Result pips = pack(frame, List.of(skillBar, resolve, column));
		check(at(pips, skillBar.id()).y() == 50, "the Resolve pips' multiplier (to 47) is clear of it, the column too");
		HudSpec lower = member("jojo_ripples:resolve", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.resolve(true).moved(0, 4));
		HudPacker.Result raised = pack(frame, List.of(skillBar, lower, column));
		check(at(raised, skillBar.id()).y() == 52, "a Resolve bar 4 px lower (to 51) moves it to 52");
		HudPacker.Result bars = pack(frame, List.of(skillBar, stamina, energy, late));
		check(at(bars, "jojo_ripples:power_energy").equals(CoreHudLayout.energy(CoreHudLayout.Energy.PILLAR_MAN)),
				"Pillar Man's bar keeps its place under the stamina socket");
		check(at(bars, "addon:late").y() == 46, "a transient row goes under the bars");
		check(at(bars, skillBar.id()).y() == 77, "LAST goes under everything in its band, transient rows too");
		HudBox drawn = HudResolver.resolve(skillBar, skillBar.box(frame), null, bars, frame).screenBox();
		check(drawn.equals(CoreHudLayout.skillBar(101, 22).at(4, 77)), "the drawn box follows the reserved band's move");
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
		check(at(pack(narrow, List.of(corner)), corner.id()).bottom() == 240 - 39 - 2,
				"at 320 wide it reaches the hotbar: it goes over the hotbar and the hearts above it");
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
		check(HudPacker.reach(HudStack.MESSAGES, crowded) == crosshair.bottom(), "the lines reach up to the crosshair's foot");
		HudFrameState indicator = crowded.withIndicator(AttackIndicatorStatus.CROSSHAIR);
		check(HudPacker.reach(HudStack.MESSAGES, indicator) == HudRefs.crosshairIndicator(indicator).bottom(),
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
		HudSpec toggles = member("rotp_x:toggles", HudStack.TOP_LEFT, HudTier.LAST, new HudBox(290, 12, 30, 16));
		check(at(pack(owner, List.of(left, toggles)), toggles.id()).y() == 182 + HudStack.TOP_LEFT.gap(),
				"the top-left column keeps to its own rule");
		HudSpec low = member("rotp_x:low", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(300, 180, 40, 9));
		check(at(pack(owner, List.of(low)), low.id()).equals(new HudBox(300, 180, 40, 9)),
				"a member whose own place lies on the area stays there");
		HudSpec shorter = member("rotp_x:short", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(251, 28, 92, 100));
		check(at(pack(owner, List.of(shorter, rows)), rows.id()).y() == 132, "one pushed short of it stays by the gap");
	}

	// the boss-bar stack moves right, never down, just clear of the top-left column where it reaches into the bars' rows
	private static void bossBarsMoveRightOffTheColumn() {
		HudBox oneBar = HudBox.ofEdges(229, 3, 411, 17);
		HudBox toggles = CoreHudLayout.standToggles(3);
		HudBox stamina = CoreHudLayout.stamina(false);
		check(HudPacker.bossBarShift(oneBar, List.of(stamina, toggles), List.of(), 640) == 355 + 4 - 229,
				"640 wide: past the toggles' right end (355) by 4");
		check(HudPacker.bossBarShift(oneBar, List.of(stamina), List.of(), 640) == 241 + 4 - 229, "past the stamina bar's end (241) by 4");
		check(HudPacker.bossBarShift(oneBar, List.of(toggles.at(251, 38)), List.of(), 640) == 0, "a column box under the bars' rows: 0");
		check(HudPacker.bossBarShift(oneBar, List.of(new HudBox(20, 3, 205, 14)), List.of(), 640) == 0
				&& HudPacker.bossBarShift(oneBar, List.of(new HudBox(20, 3, 206, 14)), List.of(), 640) == 1,
				"clear by 4 already: 0; one pixel closer: 1");
		HudBox narrowBar = HudBox.ofEdges(149, 3, 331, 17);
		check(HudPacker.bossBarShift(narrowBar, List.of(toggles), List.of(), 480) == 480 - 331,
				"480 wide: the toggles want 210, the screen's edge allows 149");
		HudBox effects = HudRefs.effects(640, 3, 2, false);
		HudBox range = CoreHudLayout.standRange(132, true);
		check(HudPacker.bossBarShift(oneBar, List.of(range), List.of(), 640) == 435 + 4 - 229, "the range's strength line: 210");
		check(HudPacker.bossBarShift(oneBar, List.of(range), List.of(effects), 640) == 565 - 4 - 411,
				"three effect icons stop it 4 short of them: 150");
		check(HudPacker.bossBarShift(oneBar, List.of(range), List.of(HudRefs.effects(640, 10, 0, false)), 640) == 0,
				"effect icons that already reach the bars keep them where they are");
		check(HudPacker.bossBarShift(oneBar, List.of(range), List.of(HudRefs.effects(640, 0, 8, false)), 640) == 210,
				"effect icons off the bars' rows do not count");
		HudBox tinyBar = HudBox.ofEdges(69, 3, 251, 17);
		check(HudPacker.bossBarShift(tinyBar, List.of(stamina, toggles), List.of(), 320) == CoreHudLayout.RIGHT_COLUMN_X - 4 - 251,
				"320 wide: the toggles leave it 48 of the 176 it wants, 4 short of them");
		check(HudPacker.bossBarShift(tinyBar, List.of(stamina, toggles.at(251, 12)), List.of(), 320) == 0,
				"toggles that start at the bars' right end: moving right would cover them");
		check(HudPacker.bossBarShift(new HudBox(229, 3, 182, 0), List.of(toggles), List.of(), 640) == 0, "no boss bars: 0");

		HudFrameState frame = frame(640, 400).withBossBars(oneBar);
		HudSpec togglesSpec = member("jojo_ripples:stand_toggles", HudStack.TOP_LEFT, HudTier.TRANSIENT, toggles);
		HudSpec staminaSpec = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, stamina);
		HudSpec notice = member("addon:notice", HudStack.TOP_CENTRE, HudTier.TRANSIENT, new HudBox(380, 5, 60, 9));
		HudPacker.Result packed = pack(frame, List.of(togglesSpec, staminaSpec, notice));
		check(packed.bossBarShift() == 130 && packed.bossBars().equals(oneBar.moved(130, 0)), "packed: 130 right, not down");
		check(at(packed, togglesSpec.id()).equals(toggles) && at(packed, staminaSpec.id()).equals(stamina), "the column stays");
		check(at(packed, notice.id()).equals(new HudBox(380, 17 + 4, 60, 9)), "the stack's other members go under the moved bars");
		HudSpec leftColumn = member("addon:column", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(100, 5, 150, 10));
		HudSpec uncovered = member("addon:eye", HudStack.TOP_CENTRE, HudTier.PERSISTENT, new HudBox(250, 4, 4, 8));
		HudPacker.Result lifted = pack(frame, List.of(leftColumn, uncovered));
		check(lifted.bossBarShift() == 250 + 4 - 229 && at(lifted, uncovered.id()).y() == 17 + 4,
				"a member the move uncovers still goes under vanilla's bottom, so a move never lifts it");
		HudPacker.Result quiet = pack(frame, List.of(member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				stamina.at(82, 40))));
		check(quiet.bossBarShift() == 0 && quiet.bossBars().equals(oneBar), "nothing of the column in the bars' rows: they stay");
		check(pack(frame(640, 400), List.of(togglesSpec)).bossBarShift() == 0, "no boss bars: no shift");

		// an add-on's boss bars with no vanilla bar: the owner's overtime bars in normal play
		HudBox twoRows = new HudBox(229, 3, 182, 2 * 19 - 5);
		HudSpec rows = HudSpec.builder("addon:overtime_bars", "addon").stack(HudStack.TOP_CENTRE, HudTier.INLINE).bossBarRows()
				.box(f -> twoRows).visible(() -> true).build();
		HudSpec under = member("addon:notice", HudStack.TOP_CENTRE, HudTier.TRANSIENT, new HudBox(290, 5, 60, 9));
		HudPacker.Result own = pack(frame(640, 400), List.of(togglesSpec, staminaSpec, rows, under));
		check(own.bossBarShift() == 130 && at(own, rows.id()).equals(twoRows.moved(130, 0)), "the rows move with the stack");
		check(HudResolver.resolve(rows, twoRows, null, own, frame(640, 400)).screenBox().equals(twoRows.moved(130, 0)),
				"and are drawn there through their placement");
		check(at(own, under.id()).y() == twoRows.bottom() + 4, "the other members go under the rows");
		HudSpec continued = HudSpec.builder("addon:overtime_bars", "addon").stack(HudStack.TOP_CENTRE, HudTier.INLINE).bossBarRows()
				.box(f -> new HudBox(229, 22, 182, 14)).visible(() -> true).build();
		HudSpec energy = member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.energy(CoreHudLayout.Energy.HAMON));
		HudPacker.Result below = pack(frame, List.of(energy, continued));
		check(below.bossBarShift() == 241 + 4 - 229 && below.bossBars().equals(HudBox.ofEdges(245, 3, 427, 36)),
				"rows under vanilla's widen the stack's rows: the energy bar at 30 now counts");
		HudSpec stale = HudSpec.builder("addon:overtime_bars", "addon").stack(HudStack.TOP_CENTRE, HudTier.INLINE).bossBarRows()
				.box(f -> new HudBox(229, 3, 182, 14)).visible(() -> true).build();
		check(at(pack(frame, List.of(stale)), stale.id()).y() == 17 + 4, "rows that start on vanilla's bars go under them");
		boolean refused = false;
		try {
			HudSpec.builder("addon:rows", "addon").stack(HudStack.TOP_LEFT, HudTier.INLINE).bossBarRows().build();
		}
		catch (IllegalArgumentException expected) {
			refused = true;
		}
		check(refused, "boss bar rows outside TOP_CENTRE are refused");
	}

	// TWOH's widest overtime title (en_us, 276 px at 6 a glyph) over its rows: at 640x400 a row whose title would reach the
	// effect icons goes under them, and the top-right stack keeps off the bars and their rows where vanilla puts them (the
	// ledger at 480x270 under vanilla's own bar too)
	private static void bossBarRowsKeepOffTheTopRight() {
		HudBox wideRow = new HudBox(182, 3, 276, 14);
		HudSpec rows = HudSpec.builder("addon:overtime_bars", "addon").stack(HudStack.TOP_CENTRE, HudTier.INLINE).bossBarRows()
				.box(f -> wideRow).visible(() -> true).build();
		HudFrameState eight = frame(640, 400).withEffects(8, 0);
		HudPacker.Result under = pack(eight, List.of(rows));
		check(at(under, rows.id()).equals(wideRow.at(182, 25 + 4)) && under.bossBars().equals(wideRow.at(182, 29)),
				"the row its title takes into the eight icons goes under them: " + at(under, rows.id()));
		check(HudResolver.resolve(rows, wideRow, null, under, eight).screenBox().equals(wideRow.at(182, 29)),
				"and is drawn there through its placement");
		check(at(pack(frame(640, 400).withEffects(6, 0), List.of(rows)), rows.id()).equals(wideRow), "six icons leave it its place");
		HudSpec ledger = member("addon:ledger", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(435, 1, 204, 9));
		HudPacker.Result first = pack(frame(640, 400), List.of(rows, ledger));
		check(at(first, rows.id()).equals(wideRow) && at(first, ledger.id()).equals(new HudBox(435, 17 + 1, 204, 9)),
				"the ledger the title reaches goes under the row: " + at(first, ledger.id()));
		HudPacker.Result both = pack(eight, List.of(rows, ledger));
		check(at(both, ledger.id()).y() == 29 + 14 + 1, "and under the row that went under the icons: " + at(both, ledger.id()));
		HudBox narrowBar = HudBox.ofEdges(149, 3, 331, 17);
		HudSpec wideLedger = member("addon:ledger", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(275, 1, 204, 9));
		HudPacker.Result narrow = pack(frame(480, 270).withBossBars(narrowBar), List.of(wideLedger));
		check(narrow.bossBarShift() == 0 && at(narrow, wideLedger.id()).equals(new HudBox(275, 17 + 1, 204, 9)),
				"480 wide: the ledger goes under vanilla's bar it reaches: " + at(narrow, wideLedger.id()));
		HudSpec badge = member("addon:badge", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(470, 6, 9, 9));
		check(at(pack(frame(480, 270).withBossBars(narrowBar), List.of(badge)), badge.id()).equals(new HudBox(470, 6, 9, 9)),
				"one beside the bars keeps its place");
	}

	// the owner's 640x400: where the effect icons or the screen's edge stop the bars short of the column, what of the column
	// they still lie on goes down under them, and they stay as far right as they went
	private static void columnGoesUnderBarsThatCannotClearIt() {
		HudBox oneBar = HudBox.ofEdges(229, 3, 411, 17);
		HudBox threeBars = HudBox.ofEdges(229, 3, 411, 55);
		HudBox stamina = CoreHudLayout.staminaReserved(CoreHudLayout.READOUT_ROOM);
		HudBox range = CoreHudLayout.standRange(132, true);
		HudSpec staminaSpec = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, stamina);
		HudSpec rangeSpec = member("jojo_ripples:stand_range", HudStack.TOP_LEFT, HudTier.PERSISTENT, range);
		HudSpec togglesSpec = member("jojo_ripples:stand_toggles", HudStack.TOP_LEFT, HudTier.LAST, CoreHudLayout.standToggles(3));
		HudSpec icon = member("jojo_ripples:power_icon", HudStack.TOP_LEFT, HudTier.PERSISTENT, CoreHudLayout.powerIcon());
		HudSpec text = member("addon:text_column", HudStack.TOP_LEFT, HudTier.PERSISTENT, new HudBox(251, 28, 222, 59));
		check(stamina.equals(HudBox.ofEdges(72, 12, 299, 28)), "the stamina bar with its number's room: " + stamina);

		HudFrameState threeTwo = frame(640, 400).withBossBars(oneBar).withEffects(3, 2);
		HudPacker.Result remote = pack(threeTwo, List.of(icon, staminaSpec, rangeSpec));
		check(remote.bossBarShift() == 565 - 4 - 411 && remote.bossBars().equals(oneBar.moved(150, 0)),
				"three effect icons stop the bars at 150, short of the range's 210, and they stay there");
		check(at(remote, rangeSpec.id()).equals(range.at(range.x(), 17 + 1)), "the range goes 1 px under the bars");
		check(at(remote, staminaSpec.id()).equals(stamina) && at(remote, icon.id()).equals(CoreHudLayout.powerIcon()),
				"the stamina bar and its number, clear of the bars, stay");
		HudPacker.Result clear = pack(frame(640, 400).withBossBars(oneBar), List.of(icon, staminaSpec, rangeSpec));
		check(clear.bossBarShift() == 210 && at(clear, rangeSpec.id()).equals(range), "with room to clear it nothing moves down");

		HudFrameState eight = frame(640, 400).withBossBars(threeBars).withEffects(8, 0);
		HudSpec energySpec = member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.energy(CoreHudLayout.Energy.HAMON));
		HudPacker.Result full = pack(eight, List.of(icon, staminaSpec, energySpec, rangeSpec, text, togglesSpec));
		check(full.bossBarShift() == 440 - 4 - 411 && full.bossBars().equals(threeBars.moved(25, 0)),
				"a full row of eight icons leaves the bars 25");
		check(at(full, staminaSpec.id()).y() == 55 + 1 && at(full, energySpec.id()).y() == at(full, staminaSpec.id()).bottom() + 1,
				"the stamina number they cannot clear takes its bar under them, the energy bar follows");
		check(at(full, icon.id()).equals(CoreHudLayout.powerIcon()), "the power icon, left of the bars, stays");
		for (String id : List.of(staminaSpec.id(), energySpec.id(), rangeSpec.id(), text.id(), togglesSpec.id())) {
			check(!at(full, id).overlaps(full.bossBars()), id + " under the bars, not on them: " + at(full, id));
		}

		HudSpec skillBar = member("jojo_ripples:skill_bar", HudStack.TOP_LEFT, HudTier.LAST, CoreHudLayout.skillBarReserved(77, false));
		HudPacker.Result roomy = pack(eight, List.of(icon, staminaSpec, energySpec, rangeSpec, togglesSpec, skillBar));
		check(at(roomy, staminaSpec.id()).y() == 56 && at(roomy, skillBar.id()).y() == at(roomy, energySpec.id()).bottom() + 1
				&& at(roomy, skillBar.id()).bottom() == 167, "the skill bar follows them down, its foot at 167");
		// TWOH's three key rows, the bar's line with its hint and two warnings under them: 143 tall
		HudBox twohBar = CoreHudLayout.skillBarReserved(3 * 22 + 8 + 22 + 11 + 4 + 2 * 16, false);
		HudSpec tallBar = member("jojo_ripples:skill_bar", HudStack.TOP_LEFT, HudTier.LAST, twohBar);
		HudPacker.Result tall = pack(eight, List.of(icon, staminaSpec, energySpec, rangeSpec, togglesSpec, tallBar));
		check(at(tall, staminaSpec.id()).y() == 56 && at(tall, tallBar.id()).y() == at(tall, energySpec.id()).bottom() + 1
				&& at(tall, tallBar.id()).bottom() > eight.ref(HudRef.CROSSHAIR).y(),
				"TWOH's skill bar goes down with the column, past the crosshair's top far left of it: " + at(tall, tallBar.id()));
		// the same over a bottom-left corner it would then reach: the column keeps its place, what starts within the bars'
		// span still goes under them
		HudBox cornerBox = new HudBox(7, 220, 109, 55);
		HudSpec corner = member("jojo_ripples:hamon_training", HudStack.BOTTOM_LEFT, HudTier.TRANSIENT, cornerBox);
		HudPacker.Result held = pack(eight, List.of(icon, staminaSpec, energySpec, rangeSpec, togglesSpec, tallBar, corner));
		check(held.bossBarShift() == 25 && at(held, staminaSpec.id()).equals(stamina)
				&& at(held, energySpec.id()).equals(CoreHudLayout.energy(CoreHudLayout.Energy.HAMON))
				&& at(held, tallBar.id()).equals(twohBar) && at(held, corner.id()).equals(cornerBox),
				"over the corner the bars' column stays where it is, under the bars' left end");
		for (String id : List.of(rangeSpec.id(), togglesSpec.id())) {
			check(!at(held, id).overlaps(held.bossBars()) && at(held, id).y() >= 55 + 1, id + " in the bars' span still goes under them");
		}

		// a top-right line the text column held under itself: once the column goes under the bars it would rise into their
		// rows, which it no longer stopped, so it keeps off them too
		HudBox twoBars = HudBox.ofEdges(229, 3, 411, 36);
		HudSpec ledger = member("addon:ledger", HudStack.TOP_RIGHT, HudTier.PERSISTENT, new HudBox(435, 1, 204, 9));
		HudPacker.Result risen = pack(frame(640, 400).withBossBars(twoBars).withEffects(1, 0), List.of(text, ledger));
		check(risen.bossBarShift() == 615 - 4 - 411 && at(risen, text.id()).y() == 36 + 1,
				"one icon lets the bars go 200, onto the text column, which goes under them");
		check(!at(risen, ledger.id()).overlaps(risen.bossBars()) && at(risen, ledger.id()).y() == at(risen, text.id()).bottom() + 1,
				"the line stays off the bars and under the column: " + at(risen, ledger.id()));

		HudFrameState narrow = frame(480, 270).withBossBars(HudBox.ofEdges(149, 3, 331, 17));
		HudPacker.Result edge = pack(narrow, List.of(togglesSpec));
		check(edge.bossBarShift() == 149 && at(edge, togglesSpec.id()).equals(CoreHudLayout.standToggles(3).at(303, 18)),
				"480 wide: the screen's edge stops the bars at 149, the toggles go under them");
		// the bars at the edge meet the stamina number's last column, its shadow's: taking the column down would take the
		// bars' band, which crosses the crosshair at 480 wide, further down onto it, so only the range goes
		HudPacker.Result small = pack(narrow, List.of(icon, staminaSpec, energySpec, rangeSpec, skillBar));
		check(small.bossBarShift() == 149 && at(small, staminaSpec.id()).equals(stamina)
				&& at(small, energySpec.id()).equals(CoreHudLayout.energy(CoreHudLayout.Energy.HAMON))
				&& at(small, skillBar.id()).equals(CoreHudLayout.skillBarReserved(77, false)),
				"480 wide: the bars' column stays: " + at(small, staminaSpec.id()) + " " + at(small, skillBar.id()));
		check(at(small, rangeSpec.id()).equals(range.at(range.x(), 18)), "and the range goes under the bars");

		// toggles that come for two seconds, which four icons leave the bars 1 px short of clearing: they alone go under them
		HudFrameState four = frame(640, 400).withBossBars(oneBar).withEffects(4, 0);
		HudPacker.Result steady = pack(four, List.of(icon, staminaSpec, text));
		HudPacker.Result flipped = pack(four, List.of(icon, staminaSpec, text, togglesSpec));
		check(steady.bossBarShift() == 299 + 4 - 229 && flipped.bossBarShift() == 540 - 4 - 411,
				"the bars stand aside for the toggles as far as the icons let them: " + flipped.bossBarShift());
		for (String id : List.of(icon.id(), staminaSpec.id(), text.id())) {
			check(at(flipped, id).equals(at(steady, id)), id + " moves when the toggles show");
		}
		check(!at(flipped, togglesSpec.id()).overlaps(flipped.bossBars())
						&& at(flipped, togglesSpec.id()).y() == at(flipped, text.id()).bottom() + 1,
				"the toggles under the bars, and so under the text column there");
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
		HudBox stamina = CoreHudLayout.stamina(false, true);
		HudSpec staminaSpec = member("jojo_ripples:stamina", HudStack.TOP_LEFT, HudTier.PERSISTENT, stamina);
		for (CoreHudLayout.Energy energy : CoreHudLayout.Energy.values()) {
			HudBox onRow = CoreHudLayout.classicEnergy(energy, false);
			HudPacker.Result alone = pack(frame, List.of(member("jojo_ripples:power_energy", HudStack.TOP_LEFT, HudTier.PERSISTENT, onRow)));
			check(at(alone, "jojo_ripples:power_energy").equals(onRow) && onRow.equals(CoreHudLayout.energy(energy, true)),
					"classic: alone the " + energy + " bar stays on the stamina bar's row");
			HudPacker.Result both = pack(frame, List.of(staminaSpec, member("jojo_ripples:power_energy", HudStack.TOP_LEFT,
					HudTier.PERSISTENT, CoreHudLayout.classicEnergy(energy, true))));
			check(at(both, "jojo_ripples:stamina").equals(stamina) && at(both, "jojo_ripples:power_energy").y() == stamina.bottom() + 1,
					"classic: the stamina bar first, the " + energy + " bar 1 px under its ink");
			HudBox mini = CoreHudLayout.stamina(true, true);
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
		check(at(all, "addon:late").y() == 46, "classic: a transient row goes under the bars");
		check(at(all, skillBar.id()).y() == 77, "classic: LAST goes under everything in its band, transient rows too");

		// the toggles: LAST too, after the skill bar, so they follow it down and never push it
		HudSpec under = CoreHudLayout.template(CoreHudLayout.STAND_TOGGLES)
				.box(f -> CoreHudLayout.classicStandToggles(3, CoreHudLayout.skillBar(101, 22, true).bottom())).visible(() -> true).build();
		check(under.tier() == HudTier.LAST, "the toggles pack after the skill bar");
		HudPacker.Result hanging = pack(frame, List.of(skillBar, under));
		check(at(hanging, skillBar.id()).y() == 44 && at(hanging, under.id()).equals(new HudBox(4, 67, 52, 16)),
				"classic: the toggles 1 px under the skill bar at (4, 44)");
		HudPacker.Result pushed = pack(frame, List.of(skillBar, staminaSpec, energy, late, under));
		check(at(pushed, skillBar.id()).y() == 77 && at(pushed, under.id()).y() == 77 + 22 + 1,
				"classic: the toggles follow the skill bar down");
		HudPacker.Result without = pack(frame, List.of(skillBar, staminaSpec, energy, late));
		check(at(without, skillBar.id()).equals(at(pushed, skillBar.id())), "classic: the toggles never move the skill bar");
		HudSpec corner = CoreHudLayout.template(CoreHudLayout.STAND_TOGGLES).box(f -> CoreHudLayout.standToggles(3, true))
				.visible(() -> true).build();
		check(at(pack(frame, List.of(corner)), corner.id()).equals(new HudBox(4, 4, 52, 16)), "classic: with no skill bar at (4, 4)");

		HudBox oneBar = HudBox.ofEdges(229, 3, 411, 17);
		check(HudPacker.bossBarShift(oneBar, List.of(stamina), List.of(), 640) == 291 + 4 - 229,
				"classic, 640 wide: past the stamina bar's end (291) by 4");
		check(HudPacker.bossBarShift(oneBar, List.of(CoreHudLayout.standRange(132, true, true)), List.of(), 640) == 433 + 4 - 229,
				"classic: the range's strength line, 208");
		check(HudPacker.bossBarShift(HudBox.ofEdges(69, 3, 251, 17), List.of(stamina), List.of(), 320) == 320 - 251,
				"classic, 320 wide: it wants 226, the screen's edge allows 69");
		HudSpec rangeSpec = member("jojo_ripples:stand_range", HudStack.TOP_LEFT, HudTier.PERSISTENT,
				CoreHudLayout.standRange(50, false, true));
		HudPacker.Result packed = pack(frame.withBossBars(oneBar), List.of(rangeSpec, staminaSpec));
		check(packed.bossBarShift() == 301 + 50 + 4 - 229 && packed.bossBars().equals(oneBar.moved(126, 0)),
				"classic, packed: 126 right, past the range, not down");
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
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
