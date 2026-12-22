package rotp.core.client.ui.screen.follower;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import org.joml.Vector2i;

import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderGroup;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.creature.OrderView;
import rotp.core.client.creature.ClientFollowerRoster;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * A follower's page without a game, on made-up rows: the Stand row (which Stand, a gene copy's time and points, another
 * Stand's Resolve) and the choices pressed in while in force. Pass check names to run only those.
 */
public final class FollowerPageSmokeTest {
	private static final Map<String, Runnable> CHECKS = new LinkedHashMap<>();
	private static final ResourceLocation MR_PRESIDENT = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "mr_president");
	private static final ResourceLocation GOLD_EXPERIENCE = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "gold_experience");
	// a theme's colours as a row is given them: its text, its soft words, its heading for the counting time
	private static final int STRONG = 0xE0E0E0;
	private static final int SOFT = 0x909090;
	private static final int ACCENT = 0xF0C040;

	static {
		CHECKS.put("verifyStandLine", FollowerPageSmokeTest::verifyStandLine);
		CHECKS.put("verifyChoices", FollowerPageSmokeTest::verifyChoices);
		CHECKS.put("verifyPageText", FollowerPageSmokeTest::verifyPageText);
		CHECKS.put("verifyRosterLine", FollowerPageSmokeTest::verifyRosterLine);
		CHECKS.put("verifyOrderModes", FollowerPageSmokeTest::verifyOrderModes);
		CHECKS.put("verifyOrderChipRefresh", FollowerPageSmokeTest::verifyOrderChipRefresh);
		CHECKS.put("verifyRosterStand", FollowerPageSmokeTest::verifyRosterStand);
		CHECKS.put("verifyRosterSearch", FollowerPageSmokeTest::verifyRosterSearch);
		CHECKS.put("verifyRowTooltip", FollowerPageSmokeTest::verifyRowTooltip);
		CHECKS.put("verifyPanelWords", FollowerPageSmokeTest::verifyPanelWords);
		CHECKS.put("verifyPaperOnScreen", FollowerPageSmokeTest::verifyPaperOnScreen);
		CHECKS.put("verifyRowTitle", FollowerPageSmokeTest::verifyRowTitle);
		CHECKS.put("verifyRosterOrderStable", FollowerPageSmokeTest::verifyRosterOrderStable);
		CHECKS.put("verifyVariantsAndStances", FollowerPageSmokeTest::verifyVariantsAndStances);
		CHECKS.put("verifyShortLayouts", FollowerPageSmokeTest::verifyShortLayouts);
		CHECKS.put("verifyWornSlots", FollowerPageSmokeTest::verifyWornSlots);
		CHECKS.put("verifyServerChoices", FollowerPageSmokeTest::verifyServerChoices);
		CHECKS.put("verifyHamonWindow", FollowerPageSmokeTest::verifyHamonWindow);
	}

	private FollowerPageSmokeTest() {}

	public static void main(String[] args) {
		List<String> names = args.length == 0 ? List.copyOf(CHECKS.keySet()) : List.of(args);
		for (String name : names) {
			Runnable check = CHECKS.get(name);
			if (check == null) {
				throw new IllegalArgumentException("no check " + name);
			}
			check.run();
		}
		System.out.println("FollowerPageSmokeTest: " + names.size() + " checks passed");
	}

	// The Stand row shows the creature's own Stand (not the bond it follows by); a gene copy's time counts on from the
	// row; another Stand-bearer shows its Stand's Resolve; a creature without a Stand has no such row.
	private static void verifyStandLine() {
		FollowerStandLine copy = FollowerStandLine.of(standRow(MR_PRESIDENT, 840, 8, 0), 40);
		check(copy != null && copy.standId().equals(MR_PRESIDENT), "the row's Stand is the creature's own, not its bond's: "
				+ (copy != null ? copy.standId() : null));
		check(copy.geneCopy() && copy.ticksLeft() == 800 && copy.points() == 8,
				"a gene copy: 840 ticks less the 40 since the row came, 8 points: " + copy);
		check(FollowerStandLine.of(standRow(MR_PRESIDENT, 840, 8, 0), 5000).ticksLeft() == 0,
				"a copy's time never goes below 0");
		check(FollowerStandLine.of(standRow(MR_PRESIDENT, 0, 8, 0), 0).geneCopy(),
				"a copy at its last tick is still a copy");
		FollowerStandLine stand = FollowerStandLine.of(standRow(MR_PRESIDENT, -1, 0, 2), 40);
		check(stand != null && !stand.geneCopy() && stand.ticksLeft() == -1 && stand.resolve() == 2,
				"a Stand-bearer that is no copy shows its Stand's Resolve: " + stand);
		check(FollowerStandLine.of(standRow(null, 840, 8, 0), 0) == null, "no Stand, no Stand row");
		FollowerRow old = row(new UUID(7, 7), FollowerMode.IDLE);
		check(FollowerStandLine.of(old, 0) == null && old.geneCopyTicksLeft() == -1 && old.lifeformPoints() == 0,
				"a row from the old constructor (an add-on's) has no Stand, no copy and no points");
		Component detail = copy.detail();
		TranslatableContents words = translatable(detail);
		check(words != null && words.getKey().equals("jojo_ripples.followers.stand.gene_copy")
				&& "0:40".equals(words.getArgs()[0]), "a copy's line says its time left as m:ss: " + (words != null ? java.util.Arrays.toString(words.getArgs()) : null));
		TranslatableContents resolve = translatable(stand.detail());
		check(resolve != null && resolve.getKey().equals("jojo_ripples.followers.stand.resolve")
				&& Integer.valueOf(2).equals(resolve.getArgs()[0]), "a Stand's line says its Resolve");
	}

	// A mode is pressed in when every follower picked is on it; with some on another, it can still be given to all.
	private static void verifyChoices() {
		FollowerRow fighter = row(new UUID(1, 1), FollowerMode.FIGHT);
		FollowerRow gatherer = row(new UUID(2, 2), FollowerMode.PICKUP);
		check(FollowerControls.chosen(List.of(fighter), r -> r.mode() == FollowerMode.FIGHT), "one fighter: Fight is in force");
		check(!FollowerControls.chosen(List.of(fighter, gatherer), r -> r.mode() == FollowerMode.FIGHT),
				"a fighter and a gatherer: Fight may still be given to both");
		check(!FollowerControls.chosen(List.of(fighter), r -> r.mode() == FollowerMode.IDLE), "Idle is not in force");
		check(!FollowerControls.chosen(List.of(), r -> true), "with nobody picked nothing is in force");
		int[] presses = {0};
		FollowerChoiceButton inForce = new FollowerChoiceButton(40, Component.literal("Fight"), true, () -> presses[0]++);
		FollowerChoiceButton other = new FollowerChoiceButton(40, Component.literal("Idle"), false, () -> presses[0]++);
		check(inForce.chosen() && !inForce.active, "the choice in force is greyed and cannot be pressed again");
		check(!PaperKit.Action.class.isAssignableFrom(FollowerChoiceButton.class) && inForce.getHeight() == FollowerControls.HEIGHT,
				"a choice is vanilla's button, as high as the others");
		check(FollowerControls.HEIGHT == rotp.core.client.ui.hamonkit.HamonSearchField.HEIGHT,
				"the buttons as high as vanilla's and the search box: " + FollowerControls.HEIGHT);
		check(!other.chosen() && other.active, "another choice can be pressed");
		inForce.mouseClicked(inForce.getX() + 2, inForce.getY() + 2, 0);
		check(presses[0] == 0, "clicking the choice in force gives nothing");
	}

	// The page's words: in English and both Chinese, with the numbers they are given.
	private static void verifyPageText() {
		List<Component> texts = List.of(FollowerStandLine.of(standRow(MR_PRESIDENT, 840, 8, 0), 0).detail(),
				FollowerStandLine.of(standRow(MR_PRESIDENT, -1, 0, 2), 0).detail(),
				FollowerStandLine.of(standRow(MR_PRESIDENT, 840, 1, 0), 0).detail(),
				Component.translatable("jojo_ripples.order.president_room"),
				Component.translatable("jojo_ripples.order.president_room.desc"));
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (Component text : texts) {
				for (TranslatableContents contents : all(text)) {
					check(lang.has(contents.getKey()), locale + " misses " + contents.getKey());
					int placeholders = lang.get(contents.getKey()).getAsString().split("%s", -1).length - 1;
					check(placeholders == contents.getArgs().length, locale + " " + contents.getKey() + " takes "
							+ placeholders + " values, given " + contents.getArgs().length);
				}
			}
		}
	}

	// The overall panel's rows, as Choose Lifeform's: each in a Hamon slot, gold while picked, closed for one that takes
	// no orders (away from its owner, or permanent); under the name plain words in the theme's colours (no flat tags),
	// the time icon before the counting time; the line ends at the first part that does not fit; the page and remove
	// buttons are vanilla's.
	private static void verifyRosterLine() {
		check(FollowerRosterLine.slot(true, true) == HamonWindow.Slot.CHOSEN, "a picked follower: its slot in gold");
		check(FollowerRosterLine.slot(false, true) == HamonWindow.Slot.OPEN, "one that may be picked: an open slot");
		check(FollowerRosterLine.slot(false, false) == HamonWindow.Slot.CLOSED, "one away or permanent: a closed slot");
		check(FollowerRosterLine.slot(true, false) == HamonWindow.Slot.CLOSED, "one picked that went away: closed, not gold");
		check(FollowerRosterList.ROW_HEIGHT == rotp.core.client.ui.hamonkit.HamonLayout.SLOT_PITCH,
				"the rows a slot's pitch apart, as Choose Lifeform's");

		FollowerRow counting = new FollowerRow(new UUID(3, 3), 42, ResourceLocation.withDefaultNamespace("cat"), null,
				GOLD_EXPERIENCE, 10F, 10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, true,
				FollowerMode.FIGHT, null, List.of(), List.of(), 0, false, 1200L, 6000L, false);
		List<FollowerRosterLine.Segment> line = FollowerRosterLine.segments(counting, 200L, STRONG, SOFT, ACCENT);
		check(line.size() == 4, "age, counting, following, mode: " + line.size());
		check(key(line.get(0).text()).equals("jojo_ripples.followers.age") && line.get(0).color() == SOFT, "age first, soft");
		Component counts = line.get(1).text();
		check(literal(counts).startsWith(String.valueOf(rotp.core.client.textsymbols.IconSymbols.TIME))
				&& line.get(1).color() == ACCENT, "the counting time: the time icon, in the accent");
		TranslatableContents countsWords = translatable(counts);
		check(countsWords != null && countsWords.getKey().equals("jojo_ripples.followers.counts")
				&& "4:50".equals(countsWords.getArgs()[0]), "it counts on from the row: 6000 - 200 ticks = 4:50");
		check(key(line.get(2).text()).equals("jojo_ripples.followers.following") && line.get(2).color() == SOFT, "following");
		check(key(line.get(3).text()).equals(FollowerMode.FIGHT.translationKey()) && line.get(3).color() == SOFT, "its mode");

		FollowerRow permanent = new FollowerRow(new UUID(4, 4), -1, ResourceLocation.withDefaultNamespace("cow"), null,
				GOLD_EXPERIENCE, 10F, 10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, false, false,
				FollowerMode.IDLE, null, List.of(), List.of(), 0, false, 9000L, -1L, true);
		List<FollowerRosterLine.Segment> still = FollowerRosterLine.segments(permanent, 0L, STRONG, SOFT, ACCENT);
		check(still.size() == 2 && key(still.get(1).text()).equals("jojo_ripples.followers.permanent")
				&& still.get(1).color() == SOFT, "a permanent lifeform: its age and a soft \"permanent\"");

		check(FollowerRosterLine.fitting(new int[] {30, 40, 20}, 0, 80, 6) == 2, "30, then 6 + 40 end at 76; 20 more does not fit");
		check(FollowerRosterLine.fitting(new int[] {30, 60, 5}, 0, 80, 6) == 1,
				"the line ends at the first part that does not fit, even if a later one would");
		check(FollowerRosterLine.fitting(new int[] {30, 44}, 0, 80, 6) == 2, "a part that ends exactly at the edge fits");
		check(FollowerRosterLine.fitting(new int[] {90}, 0, 80, 6) == 0 && FollowerRosterLine.fitting(new int[0], 0, 80, 6) == 0,
				"nothing fits, nothing to fit");

		for (java.lang.reflect.Method method : FollowerRosterList.Entry.class.getDeclaredMethods()) {
			check(!method.getName().equals("pill"), "the rows draw no flat tags any more");
		}
		int sideButtons = 0;
		for (Class<?> inner : FollowerRosterList.Entry.class.getDeclaredClasses()) {
			if (inner.getSimpleName().equals("PageButton") || inner.getSimpleName().equals("ForgetButton")) {
				check(net.minecraft.client.gui.components.Button.class.isAssignableFrom(inner)
						&& !rotp.core.client.ui.screen_jojomenu.PaperButton.class.isAssignableFrom(inner),
						inner.getSimpleName() + " must be vanilla's button");
				sideButtons++;
			}
		}
		check(sideButtons == 2, "the page and remove buttons: " + sideButtons);
	}

	// An order given in a named mode shows the mode after its name, with or without its countdown; a mode an add-on wrote
	// no name for shows its id; the first mode's tooltip says it is the default, the others only their description.
	private static void verifyOrderModes() {
		String order = "scary_monsters.order.pose_as_source";
		Component mode = FollowerControls.modeName(order, "on_use");
		TranslatableContents modeWords = translatable(mode);
		check(modeWords != null && modeWords.getKey().equals(order + ".mode.on_use") && "on_use".equals(modeWords.getFallback()),
				"a mode's name: <order key>.mode.<mode>, its id when no string was written: " + modeWords);

		Component name = Component.literal("Pose as source");
		Component plain = FollowerControls.orderText(name, null, true, 0, 0L);
		check(plain == name, "an order without a mode and without a time is its name alone");
		Component named = FollowerControls.orderText(name, mode, true, 0, 0L);
		TranslatableContents namedWords = translatable(named);
		check(namedWords != null && namedWords.getKey().equals("jojo_ripples.followers.order_mode")
				&& namedWords.getArgs()[0] == name && namedWords.getArgs()[1] == mode,
				"an order in a mode: its name, then the mode: " + namedWords);
		Component timed = FollowerControls.orderText(name, mode, false, 45, 5L);
		TranslatableContents timedWords = translatable(timed);
		check(timedWords != null && timedWords.getKey().equals("jojo_ripples.followers.order_left")
				&& Long.valueOf(2L).equals(timedWords.getArgs()[1]), "a timed order counts on: 45 - 5 ticks is 2 s: " + timedWords);
		check(timedWords.getArgs()[0] instanceof Component inner && key(inner).equals("jojo_ripples.followers.order_mode"),
				"the countdown keeps the mode: " + timedWords);
		check(Long.valueOf(3L).equals(translatable(FollowerControls.orderText(name, null, false, 41, 0L)).getArgs()[1]),
				"the seconds left are rounded up: 41 ticks is 3 s");

		Component description = Component.translatable(order + ".mode.on_use.desc");
		Component first = FollowerControls.modeTooltip(description, true);
		List<String> firstKeys = all(first).stream().map(TranslatableContents::getKey).toList();
		check(firstKeys.equals(List.of(order + ".mode.on_use.desc", "jojo_ripples.followers.mode_default")),
				"the first mode's tooltip: its description, then that it is the default: " + firstKeys);
		check(FollowerControls.modeTooltip(description, false) == description, "another mode's tooltip: its description only");
		check(key(FollowerControls.modeTooltip(null, true)).equals("jojo_ripples.followers.mode_default"),
				"a default mode without a description still says it is the default");
		check(FollowerControls.modeTooltip(null, false) == null, "no description, not the default: no tooltip");
	}

	private static void verifyOrderChipRefresh() {
		UUID creature = new UUID(5, 6);
		FollowerControls controls = new FollowerControls(() -> {}, () -> {});
		try {
			ClientFollowerRoster.receive(false, List.of(poseRow(creature, "on_approach")), null, false);
			String displayedKey = controls.key(List.of(ClientFollowerRoster.row(creature)));
			ClientFollowerRoster.receive(false, List.of(poseRow(creature, "on_order")), OrderResult.ordered(1).message(), false);
			String acknowledgedKey = controls.key(List.of(ClientFollowerRoster.row(creature)));
			check(!displayedKey.equals(acknowledgedKey),
					"the acknowledged on_order mode must invalidate the open follower page's on_approach chip");
		}
		finally {
			ClientFollowerRoster.clear();
		}
	}

	private static FollowerRow poseRow(UUID id, String mode) {
		ResourceLocation pose = ResourceLocation.fromNamespaceAndPath("scary_monsters", "pose_as_source");
		OrderView order = new OrderView(pose, OrderGroup.MOVEMENT, new UUID(5, 7), pose.withPath("dinosaurs"),
				200, 200, OrderParam.mode(mode), false, false, 1L);
		return new FollowerRow(id, 42, pose.withPath("dinosaur"), null, null, 40F, 40F,
				ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, false, FollowerMode.IDLE, null,
				List.of(order), List.of(pose), 0);
	}

	// The overall panel's rows show a follower's Stand: the gene copy's time and points as the lifeform menu says them, a
	// Stand-bearer's Resolve, and a counting lifeform's points; the Stand's head and name share line one with the title.
	private static void verifyRosterStand() {
		int strong = STRONG;
		int soft = SOFT;
		FollowerRow copy = standRow(MR_PRESIDENT, 840, 8, 1);
		List<FollowerRosterLine.Segment> copyLine = FollowerRosterLine.segments(copy, 40L, strong, soft, ACCENT);
		Component copyTime = copyLine.get(1).text();
		TranslatableContents copyWords = translatable(copyTime);
		check(copyWords != null && copyWords.getKey().equals("jojo_ripples.lifeform_points.menu.copy")
				&& "0:40".equals(copyWords.getArgs()[0]) && copyLine.get(1).color() == ACCENT,
				"a gene copy: the lifeform menu's \"gene · 0:40 left\", 840 - 40 ticks, in the accent: " + copyWords);
		check(all(copyTime).stream().anyMatch(words -> words.getKey().equals("jojo_ripples.lifeform_points.points")
				&& Integer.valueOf(8).equals(words.getArgs()[0])), "a gene copy's line holds its 8 points");
		check(copyLine.stream().noneMatch(segment -> key(segment.text()).equals("jojo_ripples.followers.stand.resolve")),
				"a gene copy's line has no Resolve (its tooltip has it)");

		FollowerRow bearer = standRow(MR_PRESIDENT, -1, 0, 2);
		List<FollowerRosterLine.Segment> bearerLine = FollowerRosterLine.segments(bearer, 0L, strong, soft, ACCENT);
		check(bearerLine.size() == 3, "age, Resolve, following: " + bearerLine.size());
		TranslatableContents resolve = translatable(bearerLine.get(1).text());
		check(resolve != null && resolve.getKey().equals("jojo_ripples.followers.stand.resolve")
				&& Integer.valueOf(2).equals(resolve.getArgs()[0]) && bearerLine.get(1).color() == soft,
				"a Stand-bearer that is no copy: its Stand's Resolve 2, soft: " + resolve);
		check(FollowerRosterLine.segments(row(new UUID(9, 9), FollowerMode.IDLE), 0L, strong, soft, ACCENT).stream()
				.noneMatch(segment -> key(segment.text()).equals("jojo_ripples.followers.stand.resolve")),
				"no Stand, no Resolve");

		FollowerRow counting = new FollowerRow(new UUID(5, 5), 42, ResourceLocation.withDefaultNamespace("cat"), null,
				GOLD_EXPERIENCE, 10F, 10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, false,
				FollowerMode.IDLE, null, List.of(), List.of(), 0, false, 100L, 6000L, false, null, 0, -1, 2);
		Component countingTime = FollowerRosterLine.timeText(counting, 0L);
		check(key(countingTime).equals("jojo_ripples.followers.counts") && all(countingTime).stream().anyMatch(
				words -> words.getKey().equals("jojo_ripples.lifeform_points.points") && Integer.valueOf(2).equals(words.getArgs()[0])),
				"a counting lifeform: counts 5:00 and its 2 points");
		FollowerRow noPoints = new FollowerRow(new UUID(6, 6), 42, ResourceLocation.withDefaultNamespace("cat"), null,
				GOLD_EXPERIENCE, 10F, 10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, false,
				FollowerMode.IDLE, null, List.of(), List.of(), 0, false, 100L, 6000L, false);
		check(all(FollowerRosterLine.timeText(noPoints, 0L)).stream()
				.noneMatch(words -> words.getKey().startsWith("jojo_ripples.lifeform_points.points")),
				"no points held, no points shown");
		check(FollowerRosterLine.timeText(row(new UUID(9, 9), FollowerMode.IDLE), 0L) == null, "a bond without an end: no time");

		int head = FollowerRosterList.STAND_HEAD + 2;
		check(FollowerRosterList.standRoom(200, 60, 50) == head + 50, "room for both: the Stand whole");
		check(FollowerRosterList.standRoom(200, 30, 400) == 200 - FollowerRosterList.STAND_GAP - 30,
				"a short title leaves the Stand all the rest: " + FollowerRosterList.standRoom(200, 30, 400));
		check(FollowerRosterList.standRoom(200, 400, 400) == (200 - FollowerRosterList.STAND_GAP) / 2,
				"both long: the Stand keeps half: " + FollowerRosterList.standRoom(200, 400, 400));
		check(FollowerRosterList.standRoom(40, 400, 50) == 0, "too narrow for its head and a few letters: the title keeps it");
		check(FollowerRosterList.STAND_HEAD * 2 == 16, "the head at half its 16 texels: whole texels at even GUI scales");
	}

	// The search keeps a follower by its name, its kind's name or id, its Stand's name, and mod: by its kind's mod; Pick all
	// takes what the search keeps that may be ordered, after the picked, up to the most one order names.
	private static void verifyRosterSearch() {
		FollowerRow named = new FollowerRow(new UUID(11, 11), 42, ResourceLocation.fromNamespaceAndPath("scary_monsters", "raptor"),
				Component.literal("Blue"), null, 10F, 10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true,
				false, FollowerMode.IDLE, null, List.of(), List.of(), 0);
		FollowerRow turtle = standRow(MR_PRESIDENT, -1, 0, 0);
		FollowerRow permanent = new FollowerRow(new UUID(12, 12), -1, ResourceLocation.withDefaultNamespace("cow"), null,
				GOLD_EXPERIENCE, 10F, 10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, false,
				FollowerMode.IDLE, null, List.of(), List.of(), 0, false, 9000L, -1L, true);
		java.util.function.Function<FollowerRow, String> kind = row -> row == named ? "Velociraptor" : row == turtle
				? "Coco Jumbo" : "Cow";
		java.util.function.Function<FollowerRow, String> stand = row -> row == turtle ? "Mr. President" : null;
		List<FollowerRow> rows = List.of(named, turtle, permanent);
		check(FollowerRosterFilter.shown(rows, SearchQuery.EMPTY, kind, stand) == rows, "an empty search keeps every row");
		check(FollowerRosterFilter.shown(rows, SearchQuery.parse("blue"), kind, stand).equals(List.of(named)), "by its name");
		check(FollowerRosterFilter.shown(rows, SearchQuery.parse("velo"), kind, stand).equals(List.of(named)), "by its kind's name");
		check(FollowerRosterFilter.shown(rows, SearchQuery.parse("raptor"), kind, stand).equals(List.of(named)), "by its kind's id");
		check(FollowerRosterFilter.shown(rows, SearchQuery.parse("president"), kind, stand).equals(List.of(turtle)),
				"by its Stand's name");
		check(FollowerRosterFilter.shown(rows, SearchQuery.parse("mod:scary"), kind, stand).equals(List.of(named)),
				"mod: by its kind's mod");
		check(FollowerRosterFilter.shown(rows, SearchQuery.parse("co"), kind, stand).equals(List.of(turtle, permanent)),
				"in the server's order");
		check(FollowerRosterFilter.shown(rows, SearchQuery.parse("nobody"), kind, stand).isEmpty(), "nothing matches");

		java.util.Set<UUID> none = java.util.Set.of();
		check(FollowerRosterFilter.pickAll(List.of(named, turtle, permanent), none, 8)
				.equals(new java.util.LinkedHashSet<>(List.of(named.id(), turtle.id()))), "a permanent row is never picked");
		java.util.Set<UUID> before = new java.util.LinkedHashSet<>(List.of(new UUID(99, 99)));
		java.util.Set<UUID> after = FollowerRosterFilter.pickAll(List.of(turtle), before, 8);
		check(after.equals(new java.util.LinkedHashSet<>(List.of(new UUID(99, 99), turtle.id()))) && before.size() == 1,
				"those picked stay picked (hidden by the search or not), the shown are added: " + after);
		check(FollowerRosterFilter.pickAll(List.of(named, turtle), before, 2).size() == 2, "no more than one order names");
		FollowerRow away = new FollowerRow(new UUID(13, 13), -1, ResourceLocation.withDefaultNamespace("cat"), null, null, 10F,
				10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, false, false, FollowerMode.IDLE, null,
				List.of(), List.of(), 0);
		check(FollowerRosterFilter.pickAll(List.of(away), none, 8).isEmpty(), "a follower that is not loaded is never picked");
	}

	// A row's tooltip says what the line cannot fit: its Stand and Resolve, the points it holds, its health, where it is,
	// its settings, and last what limits it; it no longer tells what a click does.
	private static void verifyRowTooltip() {
		Component title = Component.literal("Coco Jumbo");
		Component place = Component.literal("Overworld, at 1 2 3");
		java.util.function.Function<ResourceLocation, Component> standName = id -> Component.literal("Mr. President");
		List<Component> copy = FollowerTooltips.row(standRow(MR_PRESIDENT, 840, 8, 1), 40L, title, standName, place);
		check(copy.get(0) == title, "the title first");
		TranslatableContents stand = translatable(copy.get(1));
		check(stand != null && stand.getKey().equals("jojo_ripples.followers.tooltip.stand")
				&& literal((Component) stand.getArgs()[0]).equals("Mr. President") && Integer.valueOf(1).equals(stand.getArgs()[1]),
				"its Stand and Resolve: " + stand);
		TranslatableContents holds = translatable(copy.get(2));
		check(holds != null && holds.getKey().equals("jojo_ripples.lifeforms.tooltip.holds_copy")
				&& "0:40".equals(holds.getArgs()[1]), "a gene copy holds its points until it turns back, 0:40: " + holds);
		check(key(copy.get(3)).equals("jojo_ripples.followers.tooltip.health"), "its health");
		check(copy.contains(place), "where it is");
		check(copy.get(copy.size() - 2) == place, "its settings right after where it is");
		check(key(copy.get(copy.size() - 1)).equals("jojo_ripples.followers.following"), "last: that it follows, no click hint");
		check(FollowerTooltips.limit(standRow(MR_PRESIDENT, -1, 0, 0)) == null, "one near and not permanent: no limit line");

		FollowerRow dinosaur = new FollowerRow(new UUID(14, 14), 42, ResourceLocation.fromNamespaceAndPath("scary_monsters", "raptor"),
				null, null, 0F, 0F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, false, FollowerMode.IDLE,
				null, List.of(), List.of(), 0);
		List<Component> plain = FollowerTooltips.row(dinosaur, 0L, title, standName, place);
		check(plain.size() == 2 && plain.get(1) == place, "no Stand, no points, no health known: title, place: " + plain.size());

		FollowerRow permanent = new FollowerRow(new UUID(4, 4), -1, ResourceLocation.withDefaultNamespace("cow"), null,
				GOLD_EXPERIENCE, 10F, 10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, false,
				FollowerMode.IDLE, null, List.of(), List.of(), 0, false, 9000L, -1L, true);
		List<Component> still = FollowerTooltips.row(permanent, 0L, title, standName, place);
		check(still.stream().anyMatch(line -> key(line).equals("jojo_ripples.lifeforms.tooltip.holds_none")),
				"a permanent lifeform holds no points any more");
		check(key(still.get(still.size() - 1)).equals("jojo_ripples.followers.forget.tooltip"),
				"a permanent lifeform: view only, it may only be taken off");
		FollowerRow away = new FollowerRow(new UUID(13, 13), -1, ResourceLocation.withDefaultNamespace("cat"), null, null, 10F,
				10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, false, false, FollowerMode.IDLE, null,
				List.of(), List.of(), 0);
		check(key(FollowerTooltips.limit(away)).equals("jojo_ripples.followers.tooltip.away"),
				"one away: it takes no orders until loaded");

		List<Component> colored = FollowerTooltips.colored(copy);
		int white = net.minecraft.ChatFormatting.WHITE.getColor();
		int gray = net.minecraft.ChatFormatting.GRAY.getColor();
		check(colored.get(0).getStyle().getColor().getValue() == white
				&& colored.get(1).getStyle().getColor().getValue() == gray
				&& colored.get(colored.size() - 1).getStyle().getColor().getValue() == gray,
				"vanilla's tooltip, as the lifeform menu's: the title white, the rest grey");
	}

	// R773 G5-D10: a gene copy carries its kind's name as its own name, and its row read "狼  狼". A row shows its own
	// name and, when it differs, its kind's after it; the same name once (also made from the kind's own words, also with
	// spaces around it); a blank name is no name. Literals except where the words are the point: a translatable needs
	// the game's language files to be read here.
	private static void verifyRowTitle() {
		Component wolf = Component.literal("狼");
		FollowerRosterList.Title copy = FollowerRosterList.title(Component.literal("狼"), () -> wolf);
		check(copy.kind() == null && copy.name().getString().equals("狼"),
				"a gene copy named after its kind shows the name once: \"" + copy.line(0).getString() + "\"");
		FollowerRosterList.Title auto = FollowerRosterList.title(Component.translatable("entity.minecraft.wolf"),
				() -> Component.translatable("entity.minecraft.wolf"));
		check(auto.kind() == null, "a name made from the kind's own words is the kind's name, shown once");
		FollowerRosterList.Title spaced = FollowerRosterList.title(Component.literal(" 狼 "), () -> wolf);
		check(spaced.kind() == null, "spaces around a name do not make it another name");
		FollowerRosterList.Title named = FollowerRosterList.title(Component.literal("Rex"), () -> wolf);
		check(named.name().getString().equals("Rex") && named.kind() != null && named.kind().getString().equals("狼"),
				"a name that differs from the kind's shows both: \"" + named.line(0).getString() + "\"");
		check(named.line(FollowerTooltips.KIND).getString().equals("Rex  狼"), "the tooltip reads both on one line");
		FollowerRosterList.Title unnamed = FollowerRosterList.title(null, () -> wolf);
		check(unnamed.kind() == null && unnamed.name().getString().equals("狼"), "a follower without a name shows its kind");
		FollowerRosterList.Title blank = FollowerRosterList.title(Component.literal(" "), () -> wolf);
		check(blank.kind() == null && blank.name().getString().equals("狼"), "a blank name is no name");
	}

	// A paper tooltip keeps its whole frame (4 px around the text) on the screen: moved in from the right and the bottom,
	// and from the left and the top, which win when it is larger than the screen; one that fits stays where it was put.
	private static void verifyPaperOnScreen() {
		checkAt(TooltipParams.onScreen(100, 80, 120, 40, 640, 400), 100, 80, "a tooltip that fits stays put");
		checkAt(TooltipParams.onScreen(516, 80, 120, 40, 640, 400), 516, 80, "a frame that just touches the right edge stays");
		checkAt(TooltipParams.onScreen(517, 80, 120, 40, 640, 400), 516, 80, "a frame 1 px past the right edge moves in");
		checkAt(TooltipParams.onScreen(600, 80, 120, 40, 640, 400), 516, 80, "past the right edge: moved in");
		checkAt(TooltipParams.onScreen(100, 370, 120, 40, 640, 400), 100, 356, "past the bottom: moved up");
		checkAt(TooltipParams.onScreen(100, -30, 120, 40, 640, 400), 100, 4, "past the top (above a widget): moved down");
		checkAt(TooltipParams.onScreen(-10, 80, 120, 40, 640, 400), 4, 80, "past the left: moved in");
		checkAt(TooltipParams.onScreen(300, 300, 700, 450, 640, 400), 4, 4, "larger than the screen: the top left wins");
	}

	private static void checkAt(Vector2i at, int x, int y, String message) {
		check(at.x == x && at.y == y, message + ": " + at.x + ", " + at.y + " (expected " + x + ", " + y + ")");
	}

	// The panel's new words and the Arrow's in English and both Chinese, with as many values as they are given; zh_tw has
	// every Arrow line zh_cn has.
	private static void verifyPanelWords() {
		List<String> keys = List.of("search", "order_mode", "mode_default", "tooltip.stand", "tooltip.health",
				"tooltip.place", "tooltip.away");
		com.google.gson.JsonObject en = langFile("en_us");
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (String key : keys) {
				String full = "jojo_ripples.followers." + key;
				check(lang.has(full), locale + " misses " + full);
				check(placeholders(lang.get(full).getAsString()) == placeholders(en.get(full).getAsString()),
						locale + " " + full + " takes another number of values than en_us");
			}
		}
		com.google.gson.JsonObject tw = langFile("zh_tw");
		com.google.gson.JsonObject cn = langFile("zh_cn");
		for (String key : en.keySet()) {
			if (key.startsWith("jojo.arrow.") || key.contains("stand_arrow")) {
				check(!cn.has(key) || tw.has(key), "zh_tw misses " + key);
				if (tw.has(key)) {
					check(placeholders(tw.get(key).getAsString()) == placeholders(en.get(key).getAsString()),
							"zh_tw " + key + " takes another number of values than en_us");
				}
			}
		}
		check("可覺醒的替身：%s 種".equals(tw.get("jojo.arrow.stand_pool_count").getAsString()),
				"the Arrow's count in Taiwan wording: " + tw.get("jojo.arrow.stand_pool_count"));
	}

	// P-FOL-05: the variant in force and the stance in force are the pressed-in choice, and an entry whose parent the
	// panel does not offer says it is set before birth
	private static void verifyVariantsAndStances() {
		ResourceLocation parent = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "timed_return");
		ResourceLocation touch = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "touch_return");
		ResourceLocation other = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "touch_return_far");
		check(FollowerControls.parentAtBirth(new rotp.core.api.creature.OrderVariants.Entry(parent, List.of(touch, other))),
				"an entry offering only the touch variants does not say its parent is set before birth");
		check(!FollowerControls.parentAtBirth(new rotp.core.api.creature.OrderVariants.Entry(parent, List.of(parent, touch))),
				"an entry that offers its parent says it is set before birth");
		check(!FollowerControls.parentAtBirth(new rotp.core.api.creature.OrderVariants.Entry(parent, List.of(parent))),
				"a single order says it is set before birth");
		String source = followerSource("src/main/java/rotp/core/client/ui/screen/follower/FollowerControls.java").replaceAll("\\s+", "");
		check(source.contains("AbstractWidgetchoice=choice(font,variantName(variant),variant==type,")
				&& !source.contains("ChatFormatting.UNDERLINE"), "the variant in force is underlined, not pressed in");
		check(source.contains("widgets.add(choice(font,Component.translatable(stance.translationKey()),"
				+ "chosen(picked,row->stance.id().equals(modeOf(row,typeId))),"), "the stance in force is not pressed in");
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			check(lang.has("jojo_ripples.followers.variants.parent_at_birth")
					&& placeholders(lang.get("jojo_ripples.followers.variants.parent_at_birth").getAsString()) == 1,
					locale + " misses the before-birth line");
			check(lang.get("jojo_ripples.order.ordered").getAsString().matches(".*%s\\s*(followers|個隨從|个随从).*"),
					locale + " says what the order went to: " + lang.get("jojo_ripples.order.ordered"));
		}
	}

	// P-FOL-04: a short roster keeps rows for its list and scrolls the orders; a narrow page drops the preview and narrows,
	// a tall one stops at the screen's foot and scrolls; a timed order's cancel counts down in place
	// what the creature wears is in its own window's inside (9 in from its sides, 18 from its top, 9 from its foot), clear of
	// the container, for every number of slots a panel may show
	private static void verifyWornSlots() {
		int slot = 20;
		for (boolean preview : new boolean[] {true, false}) {
			int window = preview ? 56 : 38;
			for (int rows : new int[] {0, 2}) {
				int height = 18 + rows * 18 + 14 + 76 + 6;
				for (int count = 1; count <= rotp.core.api.creature.CreatureWornSlots.MAX_SHOWN; count++) {
					java.util.Set<List<Integer>> places = new java.util.HashSet<>();
					for (int i = 0; i < count; i++) {
						int[] box = FollowerPanelScreen.wornBox(i, count, preview, height);
						places.add(List.of(box[0], box[1]));
						check(box[0] >= -4 - window + 9 && box[0] + slot <= -4 - 9 && box[1] >= 18 && box[1] + slot <= height - 9,
								"worn slot " + i + " of " + count + (preview ? "" : " in the strip") + " leaves its window: " + java.util.Arrays.toString(box));
					}
					check(places.size() == count, count + " worn slots lie on each other: " + places);
				}
			}
		}
		int[] one = FollowerPanelScreen.wornBox(0, 1, true, 114);
		check(one[0] - (-60 + 9) == -13 - (one[0] + slot), "a single worn slot is not in the middle under the creature: " + one[0]);
	}

	private static void verifyShortLayouts() {
		int control = FollowerControls.HEIGHT;
		int keep = FollowerRosterScreen.MIN_LIST_ROWS * FollowerRosterList.ROW_HEIGHT;
		check(FollowerRosterScreen.ordersRoom(50, 300, 40) == 40, "orders that fit get all they need");
		check(FollowerRosterScreen.ordersRoom(50, 300, 0) == 0, "no orders, no room");
		int room = FollowerRosterScreen.ordersRoom(50, 200, 400);
		check(room < 400 && 200 - 3 - room - 4 - 50 >= keep, "many orders squeeze the list under its least: " + room);
		check(FollowerRosterScreen.ordersRoom(50, 120, 400) == control, "a tiny window still shows one row of orders");
		check(FollowerScrollArea.maxScroll(400, room) == 400 - room && FollowerScrollArea.maxScroll(40, 60) == 0,
				"the orders scroll by what does not fit");
		check(FollowerScrollArea.inside(10, control, 10, 10 + control) && !FollowerScrollArea.inside(9, control, 10, 40)
				&& !FollowerScrollArea.inside(30, control, 10, 40), "a button half out of the window is shown");
		int[] wide = FollowerPanelScreen.across(500, 176, false);
		check(wide[0] == 1 && wide[1] == 156, "a wide screen shows the whole page");
		int[] mid = FollowerPanelScreen.across(320, 176, false);
		check(mid[0] == 0 && 176 + 4 + mid[1] <= 312, "a narrow screen drops the preview and fits the right page: " + mid[1]);
		int[] tight = FollowerPanelScreen.across(200, 176, false);
		check(tight[0] == 0 && tight[1] >= 100, "the right page narrows past its least");
		int[] worn = FollowerPanelScreen.across(320, 176, true);
		check(worn[0] == 0 && 38 + 4 + 176 + 4 + worn[1] <= 312, "the worn slots' strip does not fit a narrow screen: " + worn[1]);
		check(FollowerPanelScreen.across(480, 176, true)[0] == 1, "at 480 the creature is hidden");
		check(FollowerPanelScreen.sideRoom(240, 20, 150) == 216 && FollowerPanelScreen.sideRoom(100, 20, 150) == 150,
				"the right page grows past the screen's foot");
		String panel = followerSource("src/main/java/rotp/core/client/ui/screen/follower/FollowerPanelScreen.java").replaceAll("\\s+", "");
		check(!panel.contains("orderText(order,0)") && panel.contains("refreshTimedCancels();}")
				&& panel.contains("button.setMessage(cancelText(order,ticks-rowTicks));"),
				"a timed order's cancel keeps the seconds it was built with");
		String roster = followerSource("src/main/java/rotp/core/client/ui/screen/follower/FollowerRosterScreen.java").replaceAll("\\s+", "");
		check(roster.contains("intordersRoom=ordersRoom(listY,footerY,ordersHeight);")
				&& roster.contains("ordersArea.place(left,ordersY,ordersRight,ordersY+ordersRoom,ordersHeight);"),
				"the roster's orders take what they need, over the list");
	}

	// P-FOL-01..03: targets and places come from the server for the picked and the aim each panel opened with (no list of
	// every player online, no player's feet taken for Go to); Here and the aimed block are choices; Disguise is offered;
	// the roster empties the world squad
	private static void verifyServerChoices() {
		for (rotp.core.api.creature.OrderParamKind kind : rotp.core.api.creature.OrderParamKind.values()) {
			boolean offered = switch (kind) {
				case ENTITY, OPTIONAL_ENTITY, POSITION, OPTIONAL_POSITION, HIDING_PLACE -> true;
				default -> false;
			};
			check(FollowerControls.needsChoices(kind) == offered, kind + " takes its choices from the wrong place");
		}
		check("without_target".equals(FollowerControls.defaultKey(rotp.core.api.creature.OrderParamKind.OPTIONAL_ENTITY))
				&& "here".equals(FollowerControls.defaultKey(rotp.core.api.creature.OrderParamKind.POSITION)),
				"the default choice's words");
		ResourceLocation guard = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "guard");
		UUID one = new UUID(1, 1);
		UUID two = new UUID(2, 2);
		rotp.core.network.s2c.TrFollowerRosterPacket.Choices choices = new rotp.core.network.s2c.TrFollowerRosterPacket.Choices(
				guard, List.of(one, two), List.of(), null, true);
		check(FollowerControls.matches(choices, guard, List.of(two, one)), "the choices of the picked, in another order");
		check(!FollowerControls.matches(choices, guard, List.of(one)), "choices for other followers are used");
		check(!FollowerControls.matches(choices, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "attack"), List.of(one, two)),
				"choices for another order are used");
		check(!FollowerControls.matches(null, guard, List.of(one)), "no choices yet");
		String controls = followerSource("src/main/java/rotp/core/client/ui/screen/follower/FollowerControls.java").replaceAll("\\s+", "");
		check(!controls.contains("getOnlinePlayers()") && !controls.contains("player.position()"),
				"the panel still offers every player online or the player's feet");
		check(controls.contains("send(ClFollowerPanelPacket.pickOrder(ids,type.id(),param,aimedBlock));")
				&& controls.contains("OrderVariants.panelCanFill(type,maxTicks(type,minecraft),true)"),
				"a choice is not sent for the server to check, or Disguise is not offered");
		String roster = followerSource("src/main/java/rotp/core/client/ui/screen/follower/FollowerRosterScreen.java").replaceAll("\\s+", "");
		String panel = followerSource("src/main/java/rotp/core/client/ui/screen/follower/FollowerPanelScreen.java").replaceAll("\\s+", "");
		check(roster.contains("controls.browse(true,FollowerControls.ids(pickedRows()))")
				&& panel.contains("controls.browse(false,List.of(menu.creatureUuid()))"), "a panel's poll asks for no choices");
		check(roster.contains("controls.open(minecraft.player);") && panel.contains("controls.open(minecraft.player);")
				&& roster.contains("controls.close();") && panel.contains("controls.close();"),
				"a panel does not keep its own aim, or keeps another panel's choices");
		check(roster.contains("PacketDistributor.sendToServer(ClFollowerPanelPacket.clearSquad())")
				&& roster.contains("squadShown=!ClientCreatureSquad.isEmpty();"), "the roster cannot empty the squad");
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (String key : List.of("checking", "no_place", "no_targets", "no_hiding_place", "here", "clear_squad",
					"without_target", "aimed")) {
				check(lang.has("jojo_ripples.followers." + key), locale + " misses " + key);
			}
			check(placeholders(lang.get("jojo_ripples.followers.aimed_destination").getAsString()) == 3,
					locale + " aimed_destination");
			check(lang.get("jojo_ripples.skill.command_lifeform.desc").getAsString().split("\n").length == 2,
					locale + " Order does not say Sneak + Order opens the panel");
		}
	}

	// R775 B2/B3: both panels in the Hamon window as Choose Lifeform's: its inside, frame, tabs and title, its search box,
	// slots for the rows, its scroll bar, vanilla's buttons, slider and tooltips; the follower page keeps vanilla's chest
	// panel under its item slots, the inventory part where the menu puts the inventory
	private static void verifyHamonWindow() {
		String root = "src/main/java/rotp/core/client/ui/screen/follower/";
		String roster = followerSource(root + "FollowerRosterScreen.java").replaceAll("\\s+", "");
		check(roster.contains("HamonWindow.inside(graphics,theme,window.inside());")
				&& roster.contains("HamonWindow.frame(graphics,theme,window);") && roster.contains("renderTabs(graphics,this,theme);")
				&& roster.contains("HamonWindow.title(graphics,font,title,window);")
				&& roster.contains("renderTabTooltip(graphics,this,mouseX,mouseY,false);"),
				"the roster is not drawn in the Hamon window with its tabs and vanilla's tab tooltips");
		check(roster.contains("newHamonSearchField(font,Component.translatable(TEXT+\"search\"))")
				&& roster.contains("HoverTip.vanilla()"), "the roster's search or hover box is not the Hamon window's");
		String list = followerSource(root + "FollowerRosterList.java").replaceAll("\\s+", "");
		check(list.contains("extendsHamonList<FollowerRosterList.Entry>")
				&& list.contains("HamonWindow.slot(graphics,theme,left,slotY,FollowerRosterLine.slot(screen.isPicked(row),row.orderable()));")
				&& list.contains("LifeformSlotIcon.render(graphics,subtype(row),screen.liveEntity(row),left,slotY);"),
				"the roster's rows are not creatures in Hamon slots");
		String panel = followerSource(root + "FollowerPanelScreen.java").replaceAll("\\s+", "");
		check(panel.contains("HamonWindow.frame(graphics,theme,page);") && panel.contains("HamonWindow.frame(graphics,theme,preview);")
				&& panel.contains("HoverTip.vanilla()"), "the follower page and its creature are not in Hamon windows");
		String area = followerSource(root + "FollowerScrollArea.java").replaceAll("\\s+", "");
		check(area.contains("grip.renderHamon(graphics,theme);"), "the orders do not scroll by the Hamon window's bar");
		String controls = followerSource(root + "FollowerControls.java").replaceAll("\\s+", "");
		check(controls.contains("returnButton.builder(label,pressed->press.run()).bounds(0,0,font.width(label)+12,HEIGHT).build();"),
				"the panels' buttons are not vanilla's");
		check(!followerSource(root + "FollowerTimeSlider.java").contains("renderWidget("), "the time slider is not vanilla's");
		for (String file : List.of("FollowerRosterScreen.java", "FollowerRosterList.java", "FollowerPanelScreen.java",
				"FollowerScrollArea.java", "FollowerControls.java", "FollowerChoiceButton.java", "FollowerTimeSlider.java",
				"FollowerTooltips.java", "FollowerRosterLine.java")) {
			String source = followerSource(root + file);
			for (String paper : List.of("PaperKit.WINDOW", "PaperKit.INK", "PaperKit.ACCENT", "PaperKit.Action", "PaperKit.Field",
					"PaperKit.CONTROL_HEIGHT", "PaperKit.scroll", "TooltipParams", "LifeformClearButton", "LifeformFrame",
					"HoverTip.onPaper")) {
				check(!source.contains(paper), file + " still draws on paper: " + paper);
			}
		}
		for (int rows = 0; rows <= 3; rows++) {
			int firstSlot = 18 + rows * 18 + 14;
			check(FollowerPanelScreen.inventoryPanelY(rows) + 13 == firstSlot - 1,
					rows + " rows: the chest panel's inventory holes are not under the menu's inventory slots");
			check(FollowerPanelScreen.inventoryPanelY(rows) + FollowerPanelScreen.CHEST_INVENTORY == firstSlot + 76 + 6,
					rows + " rows: the chest panel does not end at the page's foot");
		}
	}

	private static String followerSource(String path) {
		try {
			return java.nio.file.Files.readString(java.nio.file.Path.of(System.getProperty("rotp.follower.root", "."), path));
		}
		catch (java.io.IOException e) {
			throw new AssertionError(e);
		}
	}

	private static int placeholders(String text) {
		return text.split("%(\\d\\$)?s", -1).length - 1;
	}

	// the literal words of a text without asking the game's language, which the core's smoke test tasks do not load
	private static String literal(Component text) {
		StringBuilder words = new StringBuilder();
		if (text.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents plain) {
			words.append(plain.text());
		}
		text.getSiblings().forEach(sibling -> words.append(literal(sibling)));
		return words.toString();
	}

	private static String key(Component text) {
		TranslatableContents contents = translatable(text);
		return contents != null ? contents.getKey() : "";
	}

	// a made-up Coco Jumbo turtle with the four fields the server fills in for a Stand-bearer
	private static FollowerRow standRow(@Nullable ResourceLocation stand, int copyTicks, int points, int resolve) {
		return new FollowerRow(new UUID(7, 7), 42, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "coco_jumbo_turtle"),
				null, GOLD_EXPERIENCE, 30F, 60F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, true,
				FollowerMode.IDLE, null, List.of(), List.of(), 0, true, 100L, -1L, false, stand, resolve, copyTicks, points);
	}

	// G5-D11: the server sorts the rows by distance on every answer; the open panel keeps the order it shows, so a click
	// lands on the row that was under the cursor
	private static void verifyRosterOrderStable() {
		UUID a = new UUID(9, 1);
		UUID b = new UUID(9, 2);
		UUID c = new UUID(9, 3);
		UUID d = new UUID(9, 4);
		List<FollowerRow> shown = rotp.core.client.creature.ClientFollowerRoster.keepOrder(List.of(), List.of(row(a, FollowerMode.IDLE), row(b, FollowerMode.IDLE), row(c, FollowerMode.IDLE)));
		check(ids(shown).equals(List.of(a, b, c)), "the first answer is the server's order: " + ids(shown));
		// b walked nearer: the server now puts it first
		List<FollowerRow> next = rotp.core.client.creature.ClientFollowerRoster.keepOrder(shown, List.of(row(b, FollowerMode.FIGHT), row(a, FollowerMode.IDLE), row(c, FollowerMode.IDLE)));
		check(ids(next).equals(List.of(a, b, c)), "an answer in another order does not move the rows: " + ids(next));
		check(next.get(1).mode() == FollowerMode.FIGHT, "a row keeps its place with its new state");
		// one came, one left
		List<FollowerRow> changed = rotp.core.client.creature.ClientFollowerRoster.keepOrder(next, List.of(row(d, FollowerMode.IDLE), row(c, FollowerMode.IDLE), row(b, FollowerMode.FIGHT)));
		check(ids(changed).equals(List.of(b, c, d)), "a new follower is added at the end and one that left is dropped: " + ids(changed));
		check(rotp.core.client.creature.ClientFollowerRoster.keepOrder(changed, List.of()).isEmpty(), "no followers left: no rows");
		String source;
		try {
			source = java.nio.file.Files.readString(java.nio.file.Path.of(System.getProperty("rotp.follower.root", "."),
					"src/main/java/rotp/core/client/creature/ClientFollowerRoster.java"));
		}
		catch (java.io.IOException e) {
			throw new AssertionError(e);
		}
		check(source.contains("rows = keepOrder(rows, answered);") && !source.contains("rows = List.copyOf(answered);"),
				"a full answer is merged into the order on screen, not put in place of it");
	}

	private static List<UUID> ids(List<FollowerRow> rows) {
		return rows.stream().map(FollowerRow::id).toList();
	}

	// a made-up follower of Gold Experience: no real player, no world
	private static FollowerRow row(UUID id, FollowerMode mode) {
		return new FollowerRow(id, 42, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "coco_jumbo_turtle"), null,
				GOLD_EXPERIENCE, 30F, 60F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, true, mode,
				null, List.of(), List.of(), 0);
	}

	@Nullable
	private static TranslatableContents translatable(Component text) {
		List<TranslatableContents> found = all(text);
		return found.isEmpty() ? null : found.get(0);
	}

	private static List<TranslatableContents> all(Component text) {
		List<TranslatableContents> found = new java.util.ArrayList<>();
		if (text.getContents() instanceof TranslatableContents contents) {
			found.add(contents);
			for (Object arg : contents.getArgs()) {
				if (arg instanceof Component inner) {
					found.addAll(all(inner));
				}
			}
		}
		for (Component sibling : text.getSiblings()) {
			found.addAll(all(sibling));
		}
		return found;
	}

	// the stage's lang fragments while the work is staged; the core's own lang files once ported
	private static com.google.gson.JsonObject langFile(String locale) {
		try {
			String stage = System.getProperty("lifeform.stage");
			java.io.Reader reader = stage != null
					? java.nio.file.Files.newBufferedReader(java.nio.file.Path.of(stage, "lang", locale + ".json"))
					: new java.io.InputStreamReader(FollowerPageSmokeTest.class.getClassLoader()
							.getResourceAsStream("assets/jojo_ripples/lang/" + locale + ".json"), java.nio.charset.StandardCharsets.UTF_8);
			try (reader) {
				return com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
			}
		}
		catch (java.io.IOException exception) {
			throw new java.io.UncheckedIOException(exception);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
