package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.LifeformBudget;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGene;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.LifeformBudgetConfig;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetData;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetSync;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView.Fit;
import rotp.core.impl.stands.goldexperience.client.LifeformFrame;
import rotp.core.impl.stands.goldexperience.client.LifeformTileLook;
import rotp.core.network.c2s.ClGELifeformButtonPacket;
import rotp.core.network.c2s.ClGELifeformGenePacket;
import rotp.core.network.c2s.ClGELifeformPointQueryPacket;
import rotp.core.network.c2s.ClGELifeformUiPacket;
import rotp.core.network.s2c.TrGELifeformGenesPacket;
import rotp.core.network.s2c.TrGELifeformPointDetailPacket;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Choose Lifeform without a game: where its parts go at every window size, how a kind or a gene looks against the life
 * points, the Genes tab and its two-press delete, the search, the words, and that the screen is wired to the menu's shared
 * list parts. Pass check names to run only those (the mutant run does).
 */
public final class ChooseLifeformSmokeTest {
	private static final Map<String, Runnable> CHECKS = new LinkedHashMap<>();
	private static final int CONTROL = GoldExperienceChooseLifeformLayout.CONTROL;
	private static final int GAP = GoldExperienceChooseLifeformLayout.GAP;

	static {
		CHECKS.put("verifyPickerLayout", ChooseLifeformSmokeTest::verifyPickerLayout);
		CHECKS.put("verifySummary", ChooseLifeformSmokeTest::verifySummary);
		CHECKS.put("verifyTileLook", ChooseLifeformSmokeTest::verifyTileLook);
		CHECKS.put("verifyGenesTab", ChooseLifeformSmokeTest::verifyGenesTab);
		CHECKS.put("verifySearch", ChooseLifeformSmokeTest::verifySearch);
		CHECKS.put("verifyPickerText", ChooseLifeformSmokeTest::verifyPickerText);
		CHECKS.put("verifyPickerWiring", ChooseLifeformSmokeTest::verifyPickerWiring);
		CHECKS.put("verifyChoicePackets", ChooseLifeformSmokeTest::verifyChoicePackets);
		CHECKS.put("verifyPointQueries", ChooseLifeformSmokeTest::verifyPointQueries);
		CHECKS.put("verifySyncedData", ChooseLifeformSmokeTest::verifySyncedData);
		CHECKS.put("verifyUndeadSetting", ChooseLifeformSmokeTest::verifyUndeadSetting);
		CHECKS.put("verifyUndeadWording", ChooseLifeformSmokeTest::verifyUndeadWording);
		CHECKS.put("verifyHiddenGenes", ChooseLifeformSmokeTest::verifyHiddenGenes);
		CHECKS.put("verifyStagedUntilDone", ChooseLifeformSmokeTest::verifyStagedUntilDone);
		CHECKS.put("verifyReturnWords", ChooseLifeformSmokeTest::verifyReturnWords);
		CHECKS.put("verifyBirthMenu", ChooseLifeformSmokeTest::verifyBirthMenu);
	}

	private ChooseLifeformSmokeTest() {}

	public static void main(String[] args) {
		List<String> names = args.length == 0 ? List.copyOf(CHECKS.keySet()) : List.of(args);
		for (String name : names) {
			Runnable check = CHECKS.get(name);
			if (check == null) {
				throw new IllegalArgumentException("no check " + name);
			}
			check.run();
		}
		System.out.println("ChooseLifeformSmokeTest: " + names.size() + " checks passed");
	}

	// F1: the filter row's three or four buttons and the two view buttons share the row without touching, at every size;
	// the meter keeps its label only beside room for "Selected: ..."; the line under the title goes at 190 high.
	private static void verifyPickerLayout() {
		for (int width = 188; width <= 360; width += 4) {
			for (int height : new int[] {180, 190, 197, 198, 240, 300, 480}) {
				GoldExperienceChooseLifeformLayout layout = GoldExperienceChooseLifeformLayout.forScreen(width, height);
				String size = " at " + width + "x" + height;
				int grid = layout.viewButtonX(false);
				int list = layout.viewButtonX(true);
				check(list + CONTROL == layout.right() && grid + CONTROL + GAP == list, "the view buttons end the row" + size);
				for (int count : new int[] {2, 3, 4}) {
					int expected = layout.left();
					for (int i = 0; i < count; i++) {
						check(layout.filterX(i, count) == expected, "filter " + i + "/" + count + " starts where the last ended" + size);
						check(layout.filterWidth(i, count) >= 28, "filter " + i + "/" + count + " too narrow" + size);
						expected += layout.filterWidth(i, count);
					}
					check(expected + GAP == grid, "the " + count + " filters end a gap before the view buttons" + size);
				}
				int meter = 146;
				check(layout.meterLabel(meter) == (layout.summaryLine() && layout.inner() - meter - GAP >= 80),
						"the meter's label only beside room for the chosen one" + size);
			}
		}
		check(GoldExperienceChooseLifeformLayout.forScreen(640, 198).summaryLine()
				&& !GoldExperienceChooseLifeformLayout.forScreen(640, 197).summaryLine(),
				"the line under the title comes at a window 190 high, not 189");
		GoldExperienceChooseLifeformLayout normal = GoldExperienceChooseLifeformLayout.forScreen(640, 360);
		int edge = normal.inner() - GAP - GoldExperienceChooseLifeformLayout.SUMMARY_MIN;
		check(normal.meterLabel(edge) && !normal.meterLabel(edge + 1), "the label stays while exactly 80 are left");
		check(!GoldExperienceChooseLifeformLayout.forScreen(640, 180).meterLabel(10), "over the title row the meter has no label");
		// English at full width: "Selected: Horse · 12 pts  Only 9 left" beside "Life points ▮▮▮ 3 / 12" does not fit, and
		// whether the choice fits says more than the meter's name: the label goes, the status stays
		check(!normal.meterLabel(170, 49, 30, 42, 63) && normal.meterLabel(170, 49, 30, 42, 0),
				"the meter's label gives way to the chosen one's status");
		check(!GoldExperienceChooseLifeformLayout.summary(normal.inner() - 170 - GAP, 49, 30, 42, 63).status()
				&& GoldExperienceChooseLifeformLayout.summary(normal.inner() - 100 - GAP, 49, 30, 42, 63).status(),
				"without the label the status fits");
		check(normal.meterLabel(146, 27, 9, 30, 64), "Chinese keeps both: 已選：馬 · 12 點  放不下，剩 9 點 beside 生命點數");
	}

	// F1: "Selected: name · points  status" ends before the meter: the name gives way first, down to 24 pixels; then the
	// status goes, then the points.
	private static void verifySummary() {
		GoldExperienceChooseLifeformLayout.Summary all = GoldExperienceChooseLifeformLayout.summary(200, 30, 40, 30, 50);
		check(all.nameWidth() == 40 && all.points() && all.status(), "everything fits: " + all);
		GoldExperienceChooseLifeformLayout.Summary shorter = GoldExperienceChooseLifeformLayout.summary(150, 30, 80, 30, 50);
		check(shorter.nameWidth() == 40 && shorter.points() && shorter.status(), "the name gives way first: " + shorter);
		GoldExperienceChooseLifeformLayout.Summary noStatus = GoldExperienceChooseLifeformLayout.summary(110, 30, 80, 30, 50);
		check(noStatus.nameWidth() == 50 && noStatus.points() && !noStatus.status(),
				"below 24 pixels of name the status goes: " + noStatus);
		GoldExperienceChooseLifeformLayout.Summary bare = GoldExperienceChooseLifeformLayout.summary(70, 30, 80, 30, 50);
		check(bare.nameWidth() == 40 && !bare.points() && !bare.status(), "then the points: " + bare);
		for (int room = 30; room <= 260; room += 7) {
			for (int name = 0; name <= 160; name += 9) {
				for (int status : new int[] {0, 44, 90}) {
					GoldExperienceChooseLifeformLayout.Summary fit = GoldExperienceChooseLifeformLayout.summary(room, 30, name, 26,
							status);
					int used = 30 + fit.nameWidth() + (fit.points() ? 26 : 0) + (fit.status() ? status : 0);
					check(used <= room, "the line runs into the meter: " + used + " > " + room + " " + fit);
					check(fit.nameWidth() <= name, "the name never grows: " + fit);
					check(!fit.status() || fit.points(), "the status is never kept over the points: " + fit);
					check(fit.nameWidth() == name || !fit.status() || fit.nameWidth() >= GoldExperienceChooseLifeformLayout.NAME_MIN,
							"the status stays only while the name keeps 24 pixels: " + fit);
				}
			}
		}
	}

	// F2/F3: a kind against the life points: its count as an item stack's (white, gold while it waits, grey out of
	// reach); out of reach sunk with a lock; a humanoid under Gold Experience says "Requiem only" and shows no count;
	// the chosen one's white ring and purple name, the cursor's gold ring, a new one's teal frame.
	private static void verifyTileLook() {
		LifeformBudgetView budget = new LifeformBudgetView(3, 12, List.of(), 0);
		check(LifeformTileLook.fit(budget, 3, false, false) == Fit.FITS, "3 of 9 left fits");
		check(LifeformTileLook.fit(budget, 12, false, false) == Fit.WAITS, "12 waits with 9 left");
		check(LifeformTileLook.fit(budget, 24, false, false) == Fit.TOO_BIG, "24 is more than the cap");
		check(LifeformTileLook.fit(new LifeformBudgetView(14, 12, List.of(), 0), 1, false, false) == Fit.OVER,
				"over the cap nothing fits");
		check(LifeformTileLook.fit(budget, 3, true, false) == Fit.HUMANOID, "Gold Experience cannot make a humanoid");
		check(LifeformTileLook.fit(budget, 3, true, true) == Fit.FITS, "Requiem makes the humanoid by its points");
		check(LifeformTileLook.fit(LifeformBudgetView.NONE, 30, false, false) == Fit.FITS
				&& LifeformTileLook.fit(LifeformBudgetView.NONE, 30, true, false) == Fit.HUMANOID,
				"without a budget anything fits but a humanoid Gold Experience cannot make");

		LifeformTileLook fits = LifeformTileLook.of(Fit.FITS, 3, false, false, false);
		check("3".equals(fits.count()) && fits.countColor() == 0xFFFFFFFF && !fits.faded() && !fits.lock()
				&& !fits.humanoidWords() && fits.nameColor() == PaperKit.INK, "a kind that fits: " + fits);
		LifeformTileLook waits = LifeformTileLook.of(Fit.WAITS, 12, false, false, false);
		check("12".equals(waits.count()) && waits.countColor() == 0xFFFFAA00 && !waits.faded() && !waits.lock(), "waits: " + waits);
		LifeformTileLook tooBig = LifeformTileLook.of(Fit.TOO_BIG, 24, false, false, false);
		check("24".equals(tooBig.count()) && tooBig.countColor() == 0xFFAAAAAA && tooBig.faded() && tooBig.lock()
				&& tooBig.nameColor() == PaperKit.INK_SOFT, "too big: " + tooBig);
		LifeformTileLook humanoid = LifeformTileLook.of(Fit.HUMANOID, 3, false, false, false);
		check(humanoid.count() == null && humanoid.humanoidWords() && humanoid.faded() && !humanoid.lock(), "humanoid: " + humanoid);
		LifeformTileLook chosen = LifeformTileLook.of(Fit.TOO_BIG, 24, true, true, true);
		check(chosen.chosenRing() && chosen.cursorRing() && chosen.frameNew() && chosen.nameColor() == PaperKit.ACCENT,
				"chosen under the cursor, new: " + chosen);
		check(LifeformTileLook.of(Fit.FITS, 0, false, false, false).count() == null, "no count while the points are not known");

		// the count sits right of the lock in the well, for every count a kind can have (digits are 6 pixels)
		int frame = GoldExperienceChooseLifeformLayout.TILE_FRAME_WIDTH;
		for (int points = 1; points <= 36; points++) {
			int width = 6 * Integer.toString(points).length();
			int countX = LifeformFrame.countX(0, frame, width);
			check(countX >= LifeformFrame.RIM + 9 + 1, points + " runs into the lock");
			check(countX + width <= frame - LifeformFrame.RIM, points + " runs over the rim");
		}
		int room = frame - 2 * LifeformFrame.RIM;
		check(LifeformTileLook.scaleToFit(36, room) == 1F && LifeformTileLook.scaleToFit(38, room) == 1F,
				"words that fit the well stay their size");
		float scale = LifeformTileLook.scaleToFit(57, room);
		check(scale < 1F && 57 * scale <= room + 0.001F, "longer words shrink to the well: " + scale);
		// a line of the font is 8 rows (7 and a descender) from where it is drawn
		check(GoldExperienceChooseLifeformLayout.TILE_PORTRAIT <= GoldExperienceChooseLifeformLayout.TILE_FRAME_HEIGHT
				- 2 * LifeformFrame.RIM && GoldExperienceChooseLifeformLayout.TILE_NAME_Y + 8
				<= GoldExperienceChooseLifeformLayout.TILE_HEIGHT - 4, "portrait in the well, name in the tile");
		check(GoldExperienceChooseLifeformLayout.TILE_NAME_Y + 10 + 8 <= GoldExperienceChooseLifeformLayout.GENE_TILE_HEIGHT - 4,
				"a gene's time under its name, in its tile");
	}

	// F3: the Genes tab only while genes may be used, the filter falling back to All; a gene is deleted only by a second
	// press on the same gene within four seconds.
	private static void verifyGenesTab() {
		GoldExperienceChooseLifeformScreen.FilterMode all = GoldExperienceChooseLifeformScreen.FilterMode.ALL;
		GoldExperienceChooseLifeformScreen.FilterMode favorites = GoldExperienceChooseLifeformScreen.FilterMode.FAVORITES;
		GoldExperienceChooseLifeformScreen.FilterMode fresh = GoldExperienceChooseLifeformScreen.FilterMode.NEW;
		GoldExperienceChooseLifeformScreen.FilterMode genes = GoldExperienceChooseLifeformScreen.FilterMode.GENES;
		check(GoldExperienceChooseLifeformScreen.FilterMode.shown(false, true).equals(List.of(all, favorites, fresh)),
				"no Genes tab below the highest Resolve");
		check(GoldExperienceChooseLifeformScreen.FilterMode.shown(true, true).equals(List.of(all, favorites, fresh, genes)),
				"Genes is the fourth");
		check(GoldExperienceChooseLifeformScreen.FilterMode.shown(true, false).equals(List.of(all, favorites, genes))
				&& GoldExperienceChooseLifeformScreen.FilterMode.shown(false, false).equals(List.of(all, favorites)),
				"the creative list marks nothing new: no New filter");
		check(GoldExperienceChooseLifeformScreen.FilterMode.inForce(genes, false, true) == all,
				"Genes falls back to All once they may not be used");
		check(GoldExperienceChooseLifeformScreen.FilterMode.inForce(fresh, true, false) == all,
				"New falls back to All in the creative list");
		check(GoldExperienceChooseLifeformScreen.FilterMode.inForce(genes, true, false) == genes
				&& GoldExperienceChooseLifeformScreen.FilterMode.inForce(fresh, false, true) == fresh
				&& GoldExperienceChooseLifeformScreen.FilterMode.inForce(favorites, false, false) == favorites,
				"the other filters stay");

		TwoPress press = new TwoPress();
		check(!press.press("a", 1000) && press.armed("a", 1000), "the first press asks");
		check(!press.armed("b", 1000), "it asks about that gene only");
		check(press.press("a", 1000 + TwoPress.WINDOW_MILLIS) && !press.armed("a", 1000 + TwoPress.WINDOW_MILLIS),
				"a second press within four seconds deletes");
		check(!press.press("a", 2000) && !press.press("a", 2001 + TwoPress.WINDOW_MILLIS), "a second press too late asks again");
		press.reset();
		check(!press.armed("a", 2002 + TwoPress.WINDOW_MILLIS) && !press.press("a", 3000), "a reset asks again");
		check(!press.press("b", 3001), "pressing on another gene asks about that one");
		check(!press.armed("a", 3002) && press.armed("b", 3002), "and no longer about the first");

		check("50%".equals(GoldExperienceChooseLifeformScreen.percent(0.5F))
				&& "60%".equals(GoldExperienceChooseLifeformScreen.percent(0.6F)), "the weakening in percent");
		Object[] seconds = args(GoldExperienceChooseLifeformScreen.seconds(420));
		check(seconds.length == 1 && Long.valueOf(21).equals(seconds[0]), "420 ticks are 21 seconds");
		check(Long.valueOf(0).equals(args(GoldExperienceChooseLifeformScreen.seconds(-5))[0]), "a time past is 0 seconds");
	}

	// F6: the menu's search words on kinds and genes: a name, an id, mod:, and a gene's Stand.
	private static void verifySearch() {
		check(GoldExperienceChooseLifeformScreen.kindMatches(SearchQuery.parse("hor"), "Horse", "minecraft:horse"), "a name");
		check(GoldExperienceChooseLifeformScreen.kindMatches(SearchQuery.parse("minecraft:ho"), "Horse", "minecraft:horse"), "an id");
		check(GoldExperienceChooseLifeformScreen.kindMatches(SearchQuery.parse("mod:mine"), "Horse", "minecraft:horse")
				&& !GoldExperienceChooseLifeformScreen.kindMatches(SearchQuery.parse("mod:rotp"), "Horse", "minecraft:horse"),
				"mod: keeps one mod's kinds");
		check(GoldExperienceChooseLifeformScreen.kindMatches(SearchQuery.parse("hor mo"), "Horse", "minecraft:horse"),
				"\"mo\" while typing mod: is no name yet");
		check(!GoldExperienceChooseLifeformScreen.kindMatches(SearchQuery.parse("pig"), "Horse", "minecraft:horse"), "no match");
		String turtle = "jojo_ripples:coco_jumbo";
		check(GoldExperienceChooseLifeformScreen.geneMatches(SearchQuery.parse("president"), "Coco Jumbo", "Coco Jumbo Turtle",
				turtle, "Mr. President"), "a gene by its Stand's name");
		check(!GoldExperienceChooseLifeformScreen.geneMatches(SearchQuery.parse("president"), "Coco Jumbo", "Coco Jumbo Turtle",
				turtle, null), "not a gene without that Stand");
		check(GoldExperienceChooseLifeformScreen.geneMatches(SearchQuery.parse("turtle mod:jojo"), "Coco Jumbo",
				"Coco Jumbo Turtle", turtle, null), "a gene by its kind's name, in its mod");
		check(GoldExperienceChooseLifeformScreen.geneMatches(SearchQuery.parse("Bubbles"), "Bubbles", "Wolf", "minecraft:wolf", null)
				&& !GoldExperienceChooseLifeformScreen.geneMatches(SearchQuery.parse("mod:jojo"), "Bubbles", "Wolf",
						"minecraft:wolf", null), "a gene by its creature's own name; mod: by its kind");
	}

	// The picker's words, in English and both Chinese, with as many numbers as given.
	private static void verifyPickerText() {
		LifeformBudgetData.Gene gene = new LifeformBudgetData.Gene("1", "jojo_ripples:coco_jumbo", Component.literal("Coco Jumbo"),
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "mr_president"), 0, 8, 3, 420, false, null,
				new LifeformBudgetData.Weakening(0.5F, 0.5F, 0.6F));
		String points = "jojo_ripples.lifeform_points.";
		List<Component> texts = new ArrayList<>(List.of(GoldExperienceChooseLifeformScreen.FilterMode.GENES.label(),
				GoldExperienceChooseLifeformScreen.geneName(gene), GoldExperienceChooseLifeformScreen.seconds(420),
				Component.translatable(points + "humanoid.line1"), Component.translatable(points + "humanoid.line2"),
				Component.translatable(points + "humanoid.requiem"), Component.translatable(points + "creative"),
				Component.translatable(points + "kind.points", 12),
				Component.translatable(points + "traits", "x"), Component.translatable(points + "traits.separator"),
				Component.translatable(points + "gene.stand", "x", 0), Component.translatable(points + "gene.points", 8, 5, 3),
				Component.translatable(points + "gene.time", 21), Component.translatable(points + "gene.weakened", "50%", "50%", "60%"),
				Component.translatable(points + "gene.hint"), Component.translatable(points + "genes.delete"),
				Component.translatable(points + "genes.delete.confirm"), Component.translatable(points + "genes.delete.question"),
				Component.translatable(points + "genes.count", 8, 16), Component.translatable(points + "genes.empty"),
				Component.translatable(points + "undead")));
		texts.addAll(LifeformBudgetSync.traits(LifeformPoints.FLYING | LifeformPoints.RANGED | LifeformPoints.EXPLOSIVE));
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (Component text : texts) {
				for (TranslatableContents contents : all(text)) {
					if (!contents.getKey().startsWith(points)) {
						continue;
					}
					check(lang.has(contents.getKey()), locale + " misses " + contents.getKey());
					int placeholders = lang.get(contents.getKey()).getAsString().split("%s", -1).length - 1;
					check(placeholders == contents.getArgs().length, locale + " " + contents.getKey() + " takes "
							+ placeholders + " values, given " + contents.getArgs().length);
				}
			}
		}
	}

	// The screen on the menu's shared parts: the paging keys handed to the list even from the search, the shared search
	// words, paper buttons sunken for the filter and view in force, 1.16's frames; no Unlock all, no flat purple boxes,
	// no star drawn pixel by pixel.
	private static void verifyPickerWiring() {
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		String keys = between(screen, "publicbooleankeyPressed(", "returnsuper.keyPressed(keyCode,scanCode,modifiers);");
		check(keys.contains("if(list!=null&&list.pageKey(keyCode,getFocused())){returntrue;}"),
				"Page Up / Page Down reach the list from the search field");
		check(keys.indexOf("closeOnSecondClick(") < keys.indexOf("list.pageKey("), "the opening key still closes first");
		check(keys.contains("if(!(getFocused()instanceofEditBox)&&closeOnSecondClick("),
				"a letter typed into the search never closes the window");
		check(screen.contains("query=SearchQuery.parse(value);") && !screen.contains("searchMatches("),
				"the search is the menu's shared search words");
		check(!screen.contains("unlockAll") && !screen.contains("unlock_all"), "Unlock all is gone");
		check(screen.contains("privatefinalclassFilterButtonextendsPaperKit.Action")
				&& screen.contains("button.setPressed(on);button.active=!on;"), "the filter and view in force are sunken");
		check(!screen.contains("PaperKit.ACCENT_FILL") && !screen.contains("graphics.fill(getX(),getY(),getRight(),getBottom(),PaperKit.ACCENT)"),
				"no flat purple filter");
		String list = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformList.java"));
		check(list.contains("extendsPaperKit.PaperListBase<GoldExperienceChooseLifeformList.Entry>"), "the list is the paper list");
		check(list.contains("LifeformFrame.frame(") && list.contains("LifeformFrame.rings(") && !list.contains("STAR")
				&& !list.contains("PORTRAIT_BACK") && !list.contains("PaperKit.ACCENT_FILL);"),
				"tiles and rows are 1.16's frames, not flat boxes");
	}

	// What the window tells the server of the choice (the backend's protocol): OPEN as it opens; Done in the kinds' tab
	// sends the kind, also the kind chosen before while a gene is chosen (the server's taking it clears the gene), and no
	// gene packet for "no gene"; Done in the Genes tab sends the gene's UUID; CLOSE comes last. Cancel, a tab switch or
	// looking around send no choice, and nothing goes for a choice the window does not list.
	private static void verifyChoicePackets() {
		List<CustomPacketPayload> sent = new ArrayList<>();
		UUID gene = new UUID(5, 6);
		ClGELifeformUiPacket open = new ClGELifeformUiPacket(ClGELifeformUiPacket.Action.OPEN, "");
		ClGELifeformUiPacket close = new ClGELifeformUiPacket(ClGELifeformUiPacket.Action.CLOSE, "");
		GoldExperienceLifeformSelection.open(sent::add);
		check(GoldExperienceLifeformSelection.done(false, "minecraft:wolf", true, gene.toString(), true, null, sent::add),
				"Done in the kinds' tab sends the kind");
		GoldExperienceLifeformSelection.close(sent::add);
		check(sent.equals(List.of(open, new ClGELifeformButtonPacket("minecraft:wolf"), close)),
				"the kinds' tab: OPEN, the kind (a gene chosen before or not), CLOSE: " + sent);
		sent.clear();
		GoldExperienceLifeformSelection.open(sent::add);
		check(GoldExperienceLifeformSelection.done(true, "minecraft:wolf", true, gene.toString(), true, null, sent::add),
				"Done in the Genes tab sends the gene");
		GoldExperienceLifeformSelection.close(sent::add);
		check(sent.equals(List.of(open, new ClGELifeformGenePacket(ClGELifeformGenePacket.Action.SELECT, gene), close)),
				"the Genes tab: OPEN, the gene by its UUID, CLOSE: " + sent);
		sent.clear();
		GoldExperienceLifeformSelection.open(sent::add);
		GoldExperienceLifeformSelection.close(sent::add);
		check(sent.equals(List.of(open, close)), "cancel sends no choice: " + sent);
		sent.clear();
		check(!GoldExperienceLifeformSelection.done(false, "minecraft:wolf", false, null, false, null, sent::add)
				&& !GoldExperienceLifeformSelection.done(false, null, true, null, false, null, sent::add)
				&& !GoldExperienceLifeformSelection.done(true, "minecraft:wolf", true, null, false, null, sent::add)
				&& !GoldExperienceLifeformSelection.done(true, "minecraft:wolf", true, "not a gene", true, null, sent::add)
				&& !GoldExperienceLifeformSelection.done(true, "minecraft:wolf", true, gene.toString(), false, null, sent::add)
				&& sent.isEmpty(), "nothing goes for a choice the window does not list: " + sent);

		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(between(screen, "publicvoidadded(){", "}").contains("GoldExperienceLifeformSelection.open(PacketDistributor::sendToServer);"),
				"OPEN goes as the window opens");
		check(between(screen, "publicvoidremoved(){", "}").contains("GoldExperienceLifeformSelection.close(PacketDistributor::sendToServer);"),
				"CLOSE goes as the window goes, whatever closes it");
		check(between(screen, "privatevoiddone(){", "onClose();").contains("GoldExperienceLifeformSelection.done(genesTab(),"
				+ "selectedLifeformId,listed(selectedLifeformId),selectedGeneId,geneListed,playerState(),PacketDistributor::sendToServer)"),
				"Done sends its choice before the window closes");
		check(!screen.contains("chooseGene") && !screen.contains("ClGELifeformButtonPacket") && !screen.contains("ClGELifeformGenePacket"),
				"no other way a choice goes");
		check(!screen.contains("hasMetLifeform"), "the list in force decides what may be chosen, not the survival list alone");
		String selection = compact(source("client/ui/screen_jojomenu/GoldExperienceLifeformSelection.java"));
		check(selection.contains("sender.accept(newClGELifeformButtonPacket(kindId));if(state!=null){state.setSelectedFromSync(kindId);}"),
				"the kind sent is the client's choice at once: a Create before the server's answer makes it");
	}

	// The point detail: one question on its way at a time, each kind or gene asked once with a number never used before,
	// only the answer to the question asked kept; an answer that has not come in a second frees the way and is not asked
	// again; a gene is asked by its UUID and its answer is the gene's, not its kind's.
	private static void verifyPointQueries() {
		List<CustomPacketPayload> sent = new ArrayList<>();
		long[] now = {1000};
		LifeformBudgetSync.PointQueries queries = new LifeformBudgetSync.PointQueries(sent::add, () -> now[0]);
		queries.ask("minecraft:horse", null);
		queries.ask("minecraft:cow", null);
		check(sent.size() == 1 && sent.get(0) instanceof ClGELifeformPointQueryPacket first
				&& first.subtypeId().equals("minecraft:horse") && first.geneId() == null, "one question on its way at a time: " + sent);
		int horse = ((ClGELifeformPointQueryPacket) sent.get(0)).requestId();
		queries.heard(detail(horse + 1, "minecraft:horse", null, 12, 12));
		check(queries.answer("minecraft:horse", null) == null, "the answer to another question is not this one's");
		queries.heard(detail(horse, "minecraft:horse", null, 12, 12));
		check(queries.answer("minecraft:horse", null) != null && queries.answer("minecraft:horse", null).effectivePoints() == 12,
				"the answer is kept");
		queries.ask("minecraft:horse", null);
		check(sent.size() == 1, "a kind told is not asked again");
		queries.ask("minecraft:cow", null);
		check(sent.size() == 2 && ((ClGELifeformPointQueryPacket) sent.get(1)).requestId() > horse,
				"the next question goes with a new number");
		now[0] += LifeformBudgetSync.PointQueries.ANSWER_MILLIS - 1;
		queries.ask("minecraft:pig", null);
		check(sent.size() == 2, "the way stays taken for a second");
		now[0] += 1;
		queries.ask("minecraft:pig", null);
		check(sent.size() == 3 && ((ClGELifeformPointQueryPacket) sent.get(2)).subtypeId().equals("minecraft:pig"),
				"after a second without an answer the next question goes");
		now[0] += LifeformBudgetSync.PointQueries.ANSWER_MILLIS;
		queries.ask("minecraft:cow", null);
		check(sent.size() == 3, "a kind left unanswered is not asked again");
		UUID gene = new UUID(9, 9);
		queries.ask("jojo_ripples:coco_jumbo", gene);
		check(sent.size() == 4 && gene.equals(((ClGELifeformPointQueryPacket) sent.get(3)).geneId()), "a gene is asked by its UUID");
		queries.heard(detail(((ClGELifeformPointQueryPacket) sent.get(3)).requestId(), "jojo_ripples:coco_jumbo", gene, 6, 9));
		check(queries.answer("jojo_ripples:coco_jumbo", gene) != null && queries.answer("jojo_ripples:coco_jumbo", null) == null,
				"a gene's answer is the gene's, not its kind's");
	}

	// The synced data as the screens show it: the budget's records by name with their ticks from when they were heard; a
	// detail's facts and its traits by name; a gene's points with its Stand's share once its detail is known (a copy's
	// points less the kind's), its time and humanoid flag, and how a copy is weakened only when it is.
	private static void verifySyncedData() {
		LifeformBudgets.Held cat = new LifeformBudgets.Held(new UUID(1, 1), null, Component.literal("Cat"), 2, 7200, false);
		LifeformBudgets.Held copy = new LifeformBudgets.Held(new UUID(2, 2), null, null, 9, 420, true);
		LifeformBudgetView view = LifeformBudgetSync.view(new LifeformBudget(11, 12), List.of(cat, copy), 300L,
				held -> held.name() != null ? held.name().getString() : "Turtle");
		check(view.used() == 11 && view.cap() == 12 && view.heardAt() == 300L, "the synced budget, heard at 300: " + view);
		check(view.held().equals(List.of(new LifeformBudgetView.Held("Cat", 2, 7200, false),
				new LifeformBudgetView.Held("Turtle", 9, 420, true))), "the records by name, points, ticks and copy: " + view.held());

		List<String> traits = LifeformBudgetSync.traits(LifeformPoints.FLYING | LifeformPoints.RANGED | LifeformPoints.EXPLOSIVE)
				.stream().map(name -> ((TranslatableContents) name.getContents()).getKey()).toList();
		check(traits.equals(List.of("jojo_ripples.lifeform_points.trait.flying", "jojo_ripples.lifeform_points.trait.ranged",
				"jojo_ripples.lifeform_points.trait.explosive")), "all three traits, in order: " + traits);
		check(LifeformBudgetSync.traits(LifeformPoints.RANGED).size() == 1
				&& ((TranslatableContents) LifeformBudgetSync.traits(LifeformPoints.RANGED).get(0).getContents()).getKey().endsWith("ranged")
				&& LifeformBudgetSync.traits(0).isEmpty(), "only the traits whose bits are set");
		LifeformBudgetData.KindFacts facts = LifeformBudgetSync.facts(detail(1, "minecraft:horse", null, 12, 12).breakdown());
		check(facts.width() == 1.4F && facts.height() == 1.6F && facts.health() == 30F && facts.attack() == 0F
				&& facts.traits().size() == 1, "the detail's size, health, attack and traits: " + facts);

		UUID id = new UUID(3, 3);
		ResourceLocation president = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "mr_president");
		TrGELifeformGenesPacket.GeneRow turtle = geneRow(id, president, 9, new LifeformCopies.Weakening(0.5, 0.5, 0.6, true));
		LifeformBudgetData.KindFacts fallback = new LifeformBudgetData.KindFacts(1F, 1F, 20F, 2F, List.of());
		LifeformBudgetData.Gene unknown = LifeformBudgetSync.gene(turtle, null, fallback);
		check(unknown.id().equals(id.toString()) && unknown.points() == 9 && unknown.standPoints() == 0 && unknown.facts() == fallback
				&& unknown.standId().equals(president) && unknown.standResolve() == 2 && unknown.timeLimitTicks() == 420
				&& !unknown.humanoid(), "a gene before its detail: its points whole, the client's facts: " + unknown);
		check(unknown.weakening().equals(new LifeformBudgetData.Weakening(0.5F, 0.5F, 0.6F)), "a weakened copy keeps half: "
				+ unknown.weakening());
		LifeformBudgetData.Gene told = LifeformBudgetSync.gene(turtle, detail(2, "jojo_ripples:coco_jumbo", id, 6, 9), fallback);
		check(told.standPoints() == 3 && told.facts() != fallback && told.facts().health() == 30F,
				"once told: 9 points, 3 of them its Stand's; the server's facts: " + told);
		// a boss's copy (Requiem) takes the whole budget: more than its kind's points, and none of it a Stand's
		LifeformBudgetData.Gene boss = LifeformBudgetSync.gene(geneRow(id, null, 90, new LifeformCopies.Weakening(1, 1, 1, false)),
				detail(3, "jojo_ripples:coco_jumbo", id, 27, 90), fallback);
		check(boss.points() == 90 && boss.standPoints() == 0 && boss.weakening() == LifeformBudgetData.Weakening.NONE,
				"a gene without a Stand has no Stand share; a copy not weakened keeps all: " + boss);
	}

	// The undead option (LifeformBudgetConfig, off by default): a name and a tooltip under the config's own key in English
	// and both Chinese, and in English in the other locales that name the lifeform settings; the tooltip's four lines say
	// that none is made by default, that the ones met are still recorded, that they show on Choose Lifeform once it is on,
	// and that their genes follow; the file's comment is the English tooltip. The kinds tab lists only the synced roster
	// (the server leaves undead out while it is off, and the client's copy drops them by the synced option), row by row
	// with no empty place; an undead kind or gene listed says so in its tooltip, only while the option is on.
	private static void verifyUndeadSetting() {
		var option = LifeformBudgetConfig.get().lifeformAllowUndead;
		String key = option.getSpec().getTranslationKey();
		check("jojo.config.goldExperience.lifeformAllowUndead".equals(key) && Boolean.FALSE.equals(option.getDefault()),
				"the option's key and its default, off: " + key + " " + option.getDefault());
		Map<String, List<String>> says = Map.of(
				"en_us", List.of("undead", "Off by default", "still recorded", "Choose Lifeform", "genes"),
				"zh_tw", List.of("不死生物", "預設關閉", "仍會記錄", "「選擇生命體」", "基因"),
				"zh_cn", List.of("亡灵生物", "默认关闭", "仍会被记录", "“选择生命体”", "基因"));
		for (Map.Entry<String, List<String>> locale : says.entrySet()) {
			com.google.gson.JsonObject lang = langFile(locale.getKey());
			check(lang.has(key) && lang.has(key + ".tooltip"), locale.getKey() + " names the option");
			check(lang.get(key).getAsString().contains(locale.getValue().get(0)), locale.getKey() + " name: " + lang.get(key));
			String[] lines = lang.get(key + ".tooltip").getAsString().split("\n");
			check(lines.length == 4, locale.getKey() + " tooltip in four lines: " + List.of(lines));
			for (int i = 0; i < 4; i++) {
				check(lines[i].contains(locale.getValue().get(i + 1)), locale.getKey() + " tooltip line " + (i + 1) + ": " + lines[i]);
			}
		}
		com.google.gson.JsonObject english = langFile("en_us");
		String comment = option.getSpec().getComment();
		check(english.get(key + ".tooltip").getAsString().equals(String.join("\n", LifeformBudgetConfig.UNDEAD_COMMENT))
				&& comment != null && comment.contains(String.join("\n", LifeformBudgetConfig.UNDEAD_COMMENT)),
				"the file's comment is the English tooltip: " + comment);
		for (String other : List.of("es_es", "es_ve", "it_it", "ja_jp", "lzh", "pt_br", "ru_ru", "uk_ua")) {
			com.google.gson.JsonObject lang = langFile(other);
			check(lang.has("jojo.config.goldExperience.maxWidth") && english.get(key).equals(lang.get(key))
					&& english.get(key + ".tooltip").equals(lang.get(key + ".tooltip")), other + " names the option in English");
		}

		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(screen.contains("List<EntitySubtype<?>>listed=state.visibleLifeforms(Minecraft.getInstance().level);"
				+ "refreshListed(state,listed);visibleChoices=filterChoices(listed,state);") && screen.contains("list.show(visibleChoices);"),
				"the kinds tab shows the synced roster, nothing else");
		String state = compact(source("impl/stands/goldexperience/GoldExperienceLifeformState.java"));
		check(between(state, "publicList<EntitySubtype<?>>visibleLifeforms(Levellevel){if(level.isClientSide()){", "}")
				.contains(".filter(kind->allowsUndeadKind(kind,lifeformAllowUndeadFromSync))"),
				"the client's roster drops undead kinds by the synced option");
		String list = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformList.java"));
		check(list.contains("for(inti=0;i<cells.size();i+=columns){entries.add(newEntry(cells.subList(i,Math.min(i+columns,cells.size()))));}"),
				"the cells fill the rows in order, with no place kept for a kind gone");

		List<Component> on = new ArrayList<>();
		GoldExperienceChooseLifeformScreen.addUndeadNote(on, true);
		List<Component> off = new ArrayList<>();
		GoldExperienceChooseLifeformScreen.addUndeadNote(off, false);
		check(off.isEmpty() && on.size() == 1 && all(on.get(0)).size() == 1
				&& all(on.get(0)).get(0).getKey().equals("jojo_ripples.lifeform_points.undead"), "the note only for an allowed undead: " + on);
		java.util.function.Predicate<String> undead = "minecraft:zombie"::equals;
		check(LifeformBudgetSync.allowedUndead(true, "minecraft:zombie", undead), "on: a zombie is an allowed undead");
		check(!LifeformBudgetSync.allowedUndead(false, "minecraft:zombie", undead), "off: no note (the server lists none)");
		check(!LifeformBudgetSync.allowedUndead(true, "minecraft:pig", undead), "on: a pig is no undead");
		check(between(screen, "privateList<Component>kindTooltip(", "returnlines;").contains("addUndeadNote(lines,data.allowedUndead(cell.id));")
				&& between(screen, "privateList<Component>geneTooltip(", "returnlines;").contains("addUndeadNote(lines,data.allowedUndead(gene.kindId()));"),
				"both tooltips, a kind's and a gene's, note an allowed undead");
		String sync = compact(source("impl/stands/goldexperience/client/LifeformBudgetSync.java"));
		check(sync.contains("returnallowedUndead(state!=null&&state.lifeformAllowUndeadFromSync(),lifeformId,LifeformBudgetSync::undead);")
				&& sync.contains(".filter(kind->kind.vanillaType.is(EntityTypeTags.UNDEAD))"), "the note follows the synced option and the undead tag");
	}

	// Undead the official way in every lifeform text: zh_tw 不死生物 (no 亡靈 left in the file), zh_cn 亡灵生物; the older keys
	// (a gene refused, the exception list's reason and its two refusals) as the option and the picker's note.
	private static void verifyUndeadWording() {
		List<String> keys = List.of("jojo.message.action_condition.ge_gene_undead", "jojo.config.lifeformExceptions.undead",
				"jojo.config.lifeformExceptions.undead.include", "jojo.config.lifeformExceptions.undead.exclude",
				"jojo.config.goldExperience.lifeformAllowUndead", "jojo.config.goldExperience.lifeformAllowUndead.tooltip",
				"jojo_ripples.lifeform_points.undead");
		for (Map.Entry<String, String> locale : Map.of("zh_tw", "不死生物", "zh_cn", "亡灵生物").entrySet()) {
			com.google.gson.JsonObject lang = langFile(locale.getKey());
			for (String key : keys) {
				check(lang.has(key) && lang.get(key).getAsString().contains(locale.getValue()),
						locale.getKey() + " " + key + " names undead " + locale.getValue() + ": " + lang.get(key));
			}
		}
		com.google.gson.JsonObject taiwan = langFile("zh_tw");
		List<String> old = taiwan.keySet().stream().filter(key -> taiwan.get(key).getAsString().contains("亡靈")).toList();
		check(old.isEmpty(), "zh_tw still says 亡靈 in " + old);
	}

	// Undead genes the library keeps but hides while the server refuses undead lifeforms (they take no slot): the Genes
	// tab's count says how many, its tooltip why, and with nothing else to show the tab says so instead of "no genes yet".
	private static void verifyHiddenGenes() {
		Component count = GoldExperienceChooseLifeformScreen.geneCountLine(8, 16, 0);
		check(key(count).equals("jojo_ripples.lifeform_points.genes.count") && List.of(args(count)).equals(List.of(8, 16)),
				"no hidden gene: the plain count " + count);
		Component hidden = GoldExperienceChooseLifeformScreen.geneCountLine(8, 16, 2);
		check(key(hidden).equals("jojo_ripples.lifeform_points.genes.count.hidden")
				&& List.of(args(hidden)).equals(List.of(8, 16, 2)), "two hidden: the count says so " + hidden);
		check(key(GoldExperienceChooseLifeformScreen.emptyGenesLine(0)).equals("jojo_ripples.lifeform_points.genes.empty"),
				"an empty library says how to get a gene");
		Component emptyHidden = GoldExperienceChooseLifeformScreen.emptyGenesLine(3);
		check(key(emptyHidden).equals("jojo_ripples.lifeform_points.genes.empty.hidden")
				&& List.of(args(emptyHidden)).equals(List.of(3)), "only hidden genes: the tab says they are hidden " + emptyHidden);
		Map<String, Integer> slots = Map.of("jojo_ripples.lifeform_points.genes.count.hidden", 3,
				"jojo_ripples.lifeform_points.genes.empty.hidden", 1, "jojo_ripples.lifeform_points.genes.hidden.tooltip", 1);
		for (String locale : List.of("en_us", "zh_cn", "zh_tw")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (Map.Entry<String, Integer> key : slots.entrySet()) {
				String text = lang.has(key.getKey()) ? lang.get(key.getKey()).getAsString() : "";
				check(text.split("%s", -1).length - 1 == key.getValue(), locale + " " + key.getKey() + ": " + text);
			}
		}
		check(langFile("zh_cn").get("jojo_ripples.lifeform_points.genes.hidden.tooltip").getAsString().contains("亡灵生物")
				&& langFile("zh_tw").get("jojo_ripples.lifeform_points.genes.hidden.tooltip").getAsString().contains("不死生物"),
				"undead the official way, as the undead option");
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		String footer = between(screen, "privatevoidrenderFooterText(", "staticComponentgeneCountLine(");
		check(footer.startsWith("privatevoidrenderFooterText(GuiGraphicsgraphics){geneCountBox=null;")
				&& footer.contains(":geneCountLine(count,data.geneCap(),hidden);")
				&& footer.contains("if(!armed&&hidden>0){geneCountBox=newScreenRectangle("),
				"the count line shows the hidden genes and its box takes the tooltip");
		check(between(screen, "privatevoidrenderEmptyMessage(", "privatevoidrenderFooterText(")
				.contains("text=data.genes().isEmpty()?emptyGenesLine(data.hiddenGenes()):"), "the empty tab tells of hidden genes");
		String tooltips = between(screen, "privatevoidrenderTooltips(", "privateList<Component>meterTooltip(");
		check(tooltips.contains("elseif(hovered==geneCountBox){text=List.of(LifeformTooltip.ink(Component.translatable(POINTS+\"genes.hidden.tooltip\",data.hiddenGenes())));")
				&& tooltips.contains("if(!Objects.equals(hovered,hoverTarget)){"),
				"the count's tooltip, and a box made anew each frame keeps its hover time (the meter's too)");
		check(compact(source("impl/stands/goldexperience/client/LifeformBudgetSync.java"))
				.contains("returnstate!=null?state.hiddenGeneCountFromSync():0;"), "the hidden count is the server's");
	}

	private static String key(Component text) {
		return text.getContents() instanceof TranslatableContents translatable ? translatable.getKey() : String.valueOf(text);
	}

	private static TrGELifeformPointDetailPacket detail(int requestId, String kind, @Nullable UUID gene, int basePoints,
			int points) {
		return new TrGELifeformPointDetailPacket(0, requestId, kind, gene,
				new LifeformPoints.Breakdown(1.4, 1.6, 30, 0, 2, LifeformPoints.RANGED, 7.5, basePoints, false), points,
				gene != null ? 420 : -1, false);
	}

	private static TrGELifeformGenesPacket.GeneRow geneRow(UUID id, @Nullable ResourceLocation stand, int points,
			LifeformCopies.Weakening weakening) {
		LifeformGene gene = new LifeformGene(id, "jojo_ripples:coco_jumbo", Component.literal("Coco Jumbo"), stand, 2,
				new net.minecraft.nbt.CompoundTag(), 0L);
		return new TrGELifeformGenesPacket.GeneRow(gene, points, 420, false, false, weakening);
	}

	private static Object[] args(Component text) {
		return ((TranslatableContents) text.getContents()).getArgs();
	}

	private static List<TranslatableContents> all(Component text) {
		List<TranslatableContents> found = new ArrayList<>();
		if (text.getContents() instanceof TranslatableContents contents) {
			found.add(contents);
			for (Object arg : contents.getArgs()) {
				if (arg instanceof Component inner) {
					found.addAll(all(inner));
				}
			}
		}
		text.getSiblings().forEach(sibling -> found.addAll(all(sibling)));
		return found;
	}

	// the stage's copies while the work is staged; the core's own files once ported (Gradle runs from the project)
	private static String source(String relative) {
		String stage = System.getProperty("lifeform.stage");
		java.nio.file.Path path = java.nio.file.Path.of(stage != null ? stage : ".", "src", "main", "java", "rotp", "core")
				.resolve(relative);
		try {
			return java.nio.file.Files.readString(path);
		}
		catch (java.io.IOException exception) {
			throw new java.io.UncheckedIOException(exception);
		}
	}

	// P-GE-01: Done saves and Cancel drops all of the window, the birth orders too; a choice Done would save says so; New
	// stays until Clear New. The time of a birth order steps from the keyboard as from the wheel.
	private static void verifyStagedUntilDone() {
		String slot = compact(source("client/ui/screen_jojomenu/BirthOrderSlot.java"));
		check(slot.contains("privatevoidchanged(){refresh();onChange.run();}"), "a birth slot sends its order before Done");
		check(between(slot, "staticbooleansave(", "returntrue;").contains("PacketDistributor.sendToServer(newClBirthPresetPacket(profileId,orders));"),
				"Done does not send the birth orders");
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(between(screen, "privatevoiddone(){", "onClose();").contains("BirthOrderSlot.save(birthProfileId,stagedBirth);"),
				"Done leaves the birth orders unsaved");
		check(!screen.contains("publicvoidonClose(){") && screen.contains("PacketDistributor.sendToServer(ClGELifeformUiPacket.clearUnseen());")
				&& screen.split(java.util.regex.Pattern.quote("ClGELifeformUiPacket.clearUnseen()"), -1).length == 2,
				"closing clears New, or Clear New no longer does");
		check(GoldExperienceChooseLifeformScreen.selectedKey(true).equals("jojo_ripples.lifeform.selected.pending")
				&& GoldExperienceChooseLifeformScreen.selectedKey(false).equals("jojo_ripples.lifeform.selected"),
				"a choice Done would save looks like a saved one");
		check(screen.contains("PaperKit.text(graphics,font,selected,x,y,pending?PaperKit.PENDING:PaperKit.INK_SOFT);"),
				"the unsaved choice is not marked");
		check(BirthOrderSlot.steppedTicks(600, 1, 1200) == 700 && BirthOrderSlot.steppedTicks(600, -1, 1200) == 500
				&& BirthOrderSlot.steppedTicks(1200, 1, 1200) == 1200 && BirthOrderSlot.steppedTicks(100, -1, 1200) == 100,
				"a birth order's time steps out of its range");
		check(slot.contains("if(isFocused()&&(keyCode==GLFW.GLFW_KEY_RIGHT||keyCode==GLFW.GLFW_KEY_LEFT)){returnstepTime("),
				"the time has no keyboard control");
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			check(lang.has("jojo_ripples.lifeform.selected.pending"), locale + " misses the not-saved words");
		}
		// P-GE-03: rows and tooltips name the kind's mod, never its registry id
		String list = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformList.java"));
		check(!list.contains("PaperKit.oneLine(font,cell.id,room)") && list.contains("SearchQuery.modName(SearchQuery.namespace(cell.id))"),
				"a list row shows the registry id");
		check(!between(screen, "privateList<Component>kindTooltip(", "returnlines;").contains("Component.literal(cell.id)"),
				"the tooltip shows the registry id");
		com.google.gson.JsonObject tw = langFile("zh_tw");
		for (String key : tw.keySet()) {
			check(!tw.get(key).getAsString().contains("黃鎮"), "zh_tw shorthand for Requiem in " + key);
		}
	}

	// P-GE-03: a click on a birth slot or its chevron opens their choices to pick one directly; the menu takes the window's
	// clicks, keys and wheel while open and goes away on a rebuild
	private static void verifyBirthMenu() {
		check(BirthOrderMenu.nextAvailable(List.of(true, false, true), 0, 1) == 2
				&& BirthOrderMenu.nextAvailable(List.of(true, false, true), 0, -1) == 2
				&& BirthOrderMenu.nextAvailable(List.of(false, true, false), 1, 1) == 1,
				"the menu's cursor lands on a choice another slot holds");
		check(BirthOrderMenu.rowsFitting(10 + 3 * BirthOrderMenu.ROW) == 3 && BirthOrderMenu.rowsFitting(5) == 0,
				"the menu's rows do not fit the room");
		String slot = compact(source("client/ui/screen_jojomenu/BirthOrderSlot.java"));
		check(between(slot, "publicvoidonPress(){", "openMenu(items,getX(),fullWidth);").contains(
				"items.add(newBirthOrderMenu.Item(label(option,false),i==index,!inAnotherSlot(option),()->{index=at;changed();}));"),
				"a click on a birth slot does not list its choices");
		check(slot.contains("super(x,y,size,size,Component.empty(),slot::openVariants);") && !slot.contains("stepVariant(1)"),
				"a click on the chevron does not list the variants");
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(screen.contains("if(birthMenu.mouseClicked(mouseX,mouseY,button)){returntrue;}")
				&& screen.contains("if(birthMenu.keyPressed(keyCode)){returntrue;}")
				&& screen.contains("returnbirthMenu.mouseScrolled(scrollY)||super.mouseScrolled(")
				&& screen.contains("birthMenu.render(gui,font,mouseX,mouseY);")
				&& screen.contains("birthSlots.clear();birthMenu.close();"),
				"the birth menu is not wired into Choose Lifeform");
	}

	// P-GE-04: the Revert skill says a manual revert uses no item; the targeted touch returns warn of the ender pearl
	private static void verifyReturnWords() {
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (String key : List.of("jojo_ripples.skill.revert_lifeform.desc", "jojo_ripples.order.touch_return_target.desc",
					"jojo_ripples.order.touch_return_entity.desc")) {
				check(lang.get(key).getAsString().split("\n").length == 2, locale + " " + key + " lacks its second line");
			}
		}
	}

	private static String compact(String source) {
		return source.replaceAll("\\s+", "");
	}

	private static String between(String text, String from, String to) {
		int start = text.indexOf(from);
		int end = start < 0 ? -1 : text.indexOf(to, start);
		check(start >= 0 && end > start, "no " + from + " ... " + to);
		return text.substring(start, end);
	}

	// the stage's lang fragments while the work is staged; the core's own lang files once ported
	private static com.google.gson.JsonObject langFile(String locale) {
		try {
			String stage = System.getProperty("lifeform.stage");
			java.io.Reader reader = stage != null
					? java.nio.file.Files.newBufferedReader(java.nio.file.Path.of(stage, "lang", locale + ".json"))
					: new java.io.InputStreamReader(ChooseLifeformSmokeTest.class.getClassLoader()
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
