package rotp.core.client.ui.screen.follower;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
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

	static {
		CHECKS.put("verifyStandLine", FollowerPageSmokeTest::verifyStandLine);
		CHECKS.put("verifyChoices", FollowerPageSmokeTest::verifyChoices);
		CHECKS.put("verifyPageText", FollowerPageSmokeTest::verifyPageText);
		CHECKS.put("verifyRosterLine", FollowerPageSmokeTest::verifyRosterLine);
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
		check(inForce.chosen() && !inForce.active, "the choice in force is pressed in and cannot be pressed again");
		check(inForce.isPressed() && !other.isPressed(), "the choice in force is drawn as the paper's sunken button");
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

	// The overall panel's rows: a picked one gets its frame's white ring, one away from its owner sinks into its slot;
	// under the name plain words in their colours (no flat tags), the time icon before the counting time; the line ends
	// at the first part that does not fit; the page and remove buttons are the core's paper buttons.
	private static void verifyRosterLine() {
		FollowerRosterLine.Look picked = FollowerRosterLine.look(true, true);
		check(picked.chosenRing() && !picked.faded(), "a picked follower: white ring, not faded");
		FollowerRosterLine.Look away = FollowerRosterLine.look(false, false);
		check(!away.chosenRing() && away.faded(), "a follower away from its owner: faded, no ring");
		check(FollowerRosterList.PORTRAIT == FollowerRosterList.FRAME - 6, "the portrait fills the frame's well");

		int strong = PaperKit.INK;
		int soft = PaperKit.INK_SOFT;
		FollowerRow counting = new FollowerRow(new UUID(3, 3), 42, ResourceLocation.withDefaultNamespace("cat"), null,
				GOLD_EXPERIENCE, 10F, 10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, true, true,
				FollowerMode.FIGHT, null, List.of(), List.of(), 0, false, 1200L, 6000L, false);
		List<FollowerRosterLine.Segment> line = FollowerRosterLine.segments(counting, 200L, strong, soft);
		check(line.size() == 4, "age, counting, following, mode: " + line.size());
		check(key(line.get(0).text()).equals("jojo_ripples.followers.age") && line.get(0).color() == soft, "age first, soft");
		Component counts = line.get(1).text();
		check(literal(counts).startsWith(String.valueOf(rotp.core.client.textsymbols.IconSymbols.TIME))
				&& line.get(1).color() == PaperKit.ACCENT, "the counting time: the time icon, purple words");
		TranslatableContents countsWords = translatable(counts);
		check(countsWords != null && countsWords.getKey().equals("jojo_ripples.followers.counts")
				&& "4:50".equals(countsWords.getArgs()[0]), "it counts on from the row: 6000 - 200 ticks = 4:50");
		check(key(line.get(2).text()).equals("jojo_ripples.followers.following") && line.get(2).color() == soft, "following");
		check(key(line.get(3).text()).equals(FollowerMode.FIGHT.translationKey()) && line.get(3).color() == soft, "its mode");

		FollowerRow permanent = new FollowerRow(new UUID(4, 4), -1, ResourceLocation.withDefaultNamespace("cow"), null,
				GOLD_EXPERIENCE, 10F, 10F, ResourceLocation.withDefaultNamespace("overworld"), Vec3.ZERO, false, false,
				FollowerMode.IDLE, null, List.of(), List.of(), 0, false, 9000L, -1L, true);
		List<FollowerRosterLine.Segment> still = FollowerRosterLine.segments(permanent, 0L, strong, soft);
		check(still.size() == 2 && key(still.get(1).text()).equals("jojo_ripples.followers.permanent")
				&& still.get(1).color() == PaperKit.INK_FAINT, "a permanent lifeform: its age and a faint \"permanent\"");

		check(FollowerRosterLine.fitting(new int[] {30, 40, 20}, 0, 80, 6) == 2, "30, then 6 + 40 end at 76; 20 more does not fit");
		check(FollowerRosterLine.fitting(new int[] {30, 60, 5}, 0, 80, 6) == 1,
				"the line ends at the first part that does not fit, even if a later one would");
		check(FollowerRosterLine.fitting(new int[] {30, 44}, 0, 80, 6) == 2, "a part that ends exactly at the edge fits");
		check(FollowerRosterLine.fitting(new int[] {90}, 0, 80, 6) == 0 && FollowerRosterLine.fitting(new int[0], 0, 80, 6) == 0,
				"nothing fits, nothing to fit");

		for (java.lang.reflect.Method method : FollowerRosterList.Entry.class.getDeclaredMethods()) {
			check(!method.getName().equals("pill"), "the rows draw no flat tags any more");
		}
		int paperButtons = 0;
		for (Class<?> inner : FollowerRosterList.Entry.class.getDeclaredClasses()) {
			if (inner.getSimpleName().equals("PageButton") || inner.getSimpleName().equals("ForgetButton")) {
				check(rotp.core.client.ui.screen_jojomenu.PaperButton.class.isAssignableFrom(inner),
						inner.getSimpleName() + " must be the core's paper button");
				paperButtons++;
			}
		}
		check(paperButtons == 2, "the page and remove buttons: " + paperButtons);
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
