package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.core.api.creature.LifeformBudget;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGene;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonSlotGrid;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.LifeformBudgetConfig;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetData;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetSync;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView.Fit;
import rotp.core.impl.stands.goldexperience.client.LifeformSlotIcon;
import rotp.core.impl.stands.goldexperience.client.LifeformTileLook;
import rotp.core.impl.stands.goldexperience.client.LifeformVariantsView;
import rotp.core.network.c2s.ClGELifeformButtonPacket;
import rotp.core.network.c2s.ClGELifeformGenePacket;
import rotp.core.network.c2s.ClGELifeformPointQueryPacket;
import rotp.core.network.c2s.ClGELifeformUiPacket;
import rotp.core.network.s2c.TrGELifeformGenesPacket;
import rotp.core.network.s2c.TrGELifeformPointDetailPacket;
import rotp.core.resource.SmallLocales;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Choose Lifeform without a game: where its parts go in the Hamon window at every size, how a kind or a gene stands
 * against the life points, the Genes tab and its two-press delete, the strip of a kind's forms, what stands for a
 * creature in its slot, the search, the words, and how the screen is wired. Pass check names to run only those (the
 * mutant run does).
 */
public final class ChooseLifeformSmokeTest {
	private static final Map<String, Runnable> CHECKS = new LinkedHashMap<>();
	private static final int CONTROL = GoldExperienceChooseLifeformLayout.CONTROL;
	private static final int GAP = GoldExperienceChooseLifeformLayout.GAP;
	private static final int PITCH = GoldExperienceChooseLifeformLayout.PITCH;
	private static final int SLOT = GoldExperienceChooseLifeformLayout.SLOT;

	static {
		CHECKS.put("verifyPickerLayout", ChooseLifeformSmokeTest::verifyPickerLayout);
		CHECKS.put("verifyVariantStrip", ChooseLifeformSmokeTest::verifyVariantStrip);
		CHECKS.put("verifySlotIcons", ChooseLifeformSmokeTest::verifySlotIcons);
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
		CHECKS.put("verifySavedAtOnce", ChooseLifeformSmokeTest::verifySavedAtOnce);
		CHECKS.put("verifyReturnWords", ChooseLifeformSmokeTest::verifyReturnWords);
		CHECKS.put("verifyBirthMenu", ChooseLifeformSmokeTest::verifyBirthMenu);
		CHECKS.put("verifyCursorKeys", ChooseLifeformSmokeTest::verifyCursorKeys);
		CHECKS.put("verifyHeldChoice", ChooseLifeformSmokeTest::verifyHeldChoice);
		CHECKS.put("verifyPickerKeys", ChooseLifeformSmokeTest::verifyPickerKeys);
		CHECKS.put("verifyScancodeHold", ChooseLifeformSmokeTest::verifyScancodeHold);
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

	// The Hamon window at every screen the game makes (its own GUI scale keeps 320 x 240 or more): the points line over
	// the long bar, the grid under it with its scroll bar, the bottom row of search, view buttons and birth slots ending
	// where the bar ends; at least three columns (the strip's toggle and a form) and five rows.
	private static void verifyPickerLayout() {
		for (int width = 320; width <= 800; width += 6) {
			for (int height : new int[] {240, 250, 270, 290, 306, 360, 480}) {
				for (int slots = 0; slots <= 2; slots++) {
					GoldExperienceChooseLifeformLayout layout = GoldExperienceChooseLifeformLayout.forScreen(width, height, slots);
					String size = " at " + width + "x" + height + " with " + slots + " birth slots";
					HamonLayout.Box window = layout.window();
					HamonLayout.Box inside = layout.inside();
					check(window.x() - HamonLayout.TAB_LENGTH + 4 >= 0 && window.right() <= width && window.y() >= 0
							&& window.bottom() <= height, "the window or its tabs leave the screen" + size);
					check(layout.barX() >= inside.x() + 8 && layout.barRight() <= inside.right() - 8, "the bar touches the frame" + size);
					check(layout.textY() + 9 <= layout.barY() && layout.barY() + HamonLayout.BAR_HEIGHT + 4 <= layout.gridTop(),
							"the points line, the bar and the grid overlap" + size);
					check(layout.gridLeft() >= inside.x() + 4 && layout.scrollX() == layout.gridLeft() + layout.gridWidth() + GAP
							&& layout.scrollX() + HamonLayout.SCROLL_BAR_WIDTH <= inside.right() - 4, "the grid and its bar" + size);
					check(layout.columns() >= GoldExperienceChooseLifeformLayout.TOGGLE_CELLS + 1,
							"no room for the strip's toggle and a form" + size);
					check(layout.viewport() >= 5 * PITCH - 2, "fewer than five rows" + size);
					check(layout.gridBottom() + GAP == layout.bottomY() && layout.bottomY() + CONTROL <= inside.bottom() - 4,
							"the bottom row" + size);
					check(layout.searchWidth() >= 54 && layout.viewX() == layout.barX() + layout.searchWidth() + GAP,
							"the search before the view buttons" + size);
					int rowEnd = layout.viewX() + GoldExperienceChooseLifeformLayout.VIEW_BUTTONS;
					if (slots == 0) {
						check(rowEnd == layout.barRight() && layout.birthWidth() == 0, "the view buttons end the row" + size);
						continue;
					}
					check(layout.birthX() == rowEnd + GAP && layout.birthX() + layout.birthWidth() == layout.barRight(),
							"the birth slots end the row where the bar ends" + size);
					int x = layout.birthX();
					for (int i = 0; i < slots; i++) {
						check(layout.birthSlotX(i, slots) >= x && layout.birthSlotWidth(i, slots)
								>= GoldExperienceChooseLifeformLayout.BIRTH_SLOT_NARROW, "birth slot " + i + size);
						x = layout.birthSlotX(i, slots) + layout.birthSlotWidth(i, slots);
					}
					check(x == layout.barRight(), "the last birth slot ends the row" + size);
				}
			}
		}
		GoldExperienceChooseLifeformLayout owner = GoldExperienceChooseLifeformLayout.forScreen(768, 480, 1);
		check(owner.window().width() == HamonLayout.WIDTH && owner.window().height() == HamonLayout.HEIGHT && owner.columns() == 10
				&& owner.barUnits() == 5 && owner.birthWidth() == GoldExperienceChooseLifeformLayout.BIRTH_WIDE,
				"4K at scale 5: the whole window, ten columns, five bar units, the wide birth button");
		check(GoldExperienceChooseLifeformLayout.forScreen(320, 240, 1).birthWidth() == GoldExperienceChooseLifeformLayout.BIRTH_NARROW,
				"beside a short bar the narrow birth button");
		check(GoldExperienceChooseLifeformLayout.slotSaysBirth(1) && !GoldExperienceChooseLifeformLayout.slotSaysBirth(2),
				"a slot alone says Birth:, two half slots do not");
	}

	// The forms of a kind (owner, 2026-12-13): with neither appearances nor a baby form one click chooses it; otherwise
	// the click opens one strip of them under its row, the Adult / Baby toggle first only with a baby form. A cat's eleven
	// coats wrap in the owner's window, a cow shows the toggle and its own slot. The forms are the user's lifeform state's
	// (the GE variants backend); a click on one sends it with the kind and closes.
	private static void verifyVariantStrip() {
		LifeformVariantsView none = LifeformVariantsView.NONE;
		check(!none.expands("minecraft:cat") && none.variants("minecraft:cat").isEmpty()
				&& none.creature("minecraft:cat", null, false) == null, "no forms without the user's state");
		LifeformVariantsView forms = new LifeformVariantsView() {
			@Override
			public List<Variant> variants(String kindId) {
				return kindId.equals("minecraft:frog") ? List.of(new Variant("minecraft:warm", Component.literal("Warm")))
						: List.of();
			}

			@Override
			public boolean hasBaby(String kindId) {
				return kindId.equals("minecraft:cow");
			}
		};
		check(forms.expands("minecraft:cow") && forms.expands("minecraft:frog") && !forms.expands("minecraft:pig"),
				"a kind opens a strip with a baby form or with appearances; a pig with neither is chosen at once");

		int columns = GoldExperienceChooseLifeformLayout.forScreen(768, 480, 1).columns();
		int lead = GoldExperienceChooseLifeformLayout.TOGGLE_CELLS;
		int[] kinds = {14};
		HamonSlotGrid cat = HamonSlotGrid.of(kinds, GoldExperienceChooseLifeformLayout.HEADING, columns, PITCH, PITCH, SLOT,
				new HamonSlotGrid.Strip(2, 11, lead), columns);
		check(cat.stripBottom() - cat.stripTop() == 2 * PITCH + 2 * HamonSlotGrid.STRIP_PAD,
				"the toggle and eleven coats take two rows of ten");
		HamonSlotGrid cow = HamonSlotGrid.of(kinds, GoldExperienceChooseLifeformLayout.HEADING, columns, PITCH, PITCH, SLOT,
				new HamonSlotGrid.Strip(2, 1, lead), columns);
		int toggle = cow.cell(HamonSlotGrid.Kind.LEAD, 0);
		check(cow.stripBottom() - cow.stripTop() == PITCH + 2 * HamonSlotGrid.STRIP_PAD && cow.width(toggle) == PITCH + SLOT
				&& cow.x(cow.cell(HamonSlotGrid.Kind.STRIP, 0)) == lead * PITCH, "a cow: the two-slot toggle, then its own slot");
		for (int cell = 0; cell < cat.cells(); cell++) {
			check(cat.x(cell) + cat.width(cell) <= columns * PITCH - 2, "a strip cell leaves the grid: " + cell);
		}

		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(between(screen, "privatevoidactivate(", "privatevoidtoggleStrip(")
				.contains("if(choice.gene()==null&&variants.expands(choice.id())){toggleStrip(choice.id());}else{choose(choice);}"),
				"a kind with forms opens its strip, any other is chosen at once");
		check(between(screen, "privatevoidtoggleStrip(", "privatevoidchooseForm(").contains("openKind=opening?kindId:null;"),
				"one strip at a time, folded by a second click");
		check(screen.contains("if(keyCode==GLFW.GLFW_KEY_ESCAPE&&openKind!=null){toggleStrip(openKind);returntrue;}"),
				"Escape folds the strip before it closes the window");
		check(screen.contains("variants=LifeformVariantsView.of(lifeforms,minecraft.level);"),
				"the screen asks the user's lifeform state for the forms");
		check(between(screen, "privatevoidchooseForm(", "onClose();").contains(
				"GoldExperienceLifeformSelection.form(owner.id(),listed(owner.id()),variantId,asBaby,playerState(),"
						+ "PacketDistributor::sendToServer);"), "a form's click sends the form, its age as the toggle says");
		String view = compact(source("impl/stands/goldexperience/client/LifeformVariantsView.java"));
		check(view.contains("returnstate.variants(id);") && view.contains("GoldExperienceLifeformPreview.create(kindId,level,variantId,baby)"),
				"the forms and their creatures come from the backend");
	}

	// What stands for a creature in its slot (owner, 2026-12-13), vanilla and modded alike: its model as the lifeform menu
	// draws it; its mod's entity_icon only where the model cannot be drawn; then its spawn egg; then the silhouette. Only
	// the rows in sight are drawn.
	private static void verifySlotIcons() {
		check(LifeformSlotIcon.source(true, true, true) == LifeformSlotIcon.Source.MODEL, "the model first, with an icon too");
		check(LifeformSlotIcon.source(false, true, true) == LifeformSlotIcon.Source.ICON, "the icon where no model");
		check(LifeformSlotIcon.source(false, false, true) == LifeformSlotIcon.Source.EGG, "the egg where neither");
		check(LifeformSlotIcon.source(false, false, false) == LifeformSlotIcon.Source.SILHOUETTE, "the silhouette last");
		try {
			java.awt.image.BufferedImage silhouette = javax.imageio.ImageIO.read(new java.io.File(
					"src/main/resources/assets/jojo_ripples/textures/gui/hamon_kit/silhouette.png"));
			check(silhouette != null && silhouette.getWidth() == 16 && silhouette.getHeight() == 16
					&& silhouette.getRGB(0, 0) >>> 24 == 0 && silhouette.getRGB(8, 8) >>> 24 > 0x80,
					"the silhouette: 16 square, its shape on a clear ground");
		}
		catch (java.io.IOException exception) {
			throw new java.io.UncheckedIOException(exception);
		}
		String icon = compact(source("impl/stands/goldexperience/client/LifeformSlotIcon.java"));
		check(icon.contains("booleanmodel=creature!=null?LifeformPortrait.renderModel(graphics,creature,x,y,WELL)"
				+ ":kind!=null&&LifeformPortrait.renderModel(graphics,kind,x,y,WELL);"), "every creature tries its model first");
		check(icon.contains("ResourceLocationicon=!model&&kind!=null?EntityTypeIcon.icon(kind):null;"),
				"the mod's icon only where the model failed");
		String portrait = compact(source("impl/stands/goldexperience/client/LifeformPortrait.java"));
		String model = between(portrait, "publicstaticbooleanrenderModel(GuiGraphicsgraphics,@NullableEntityentity",
				"graphics.enableScissor(");
		check(model.contains("entity.isInvisible()") && model.contains("instanceofNoopRenderer"),
				"an invisible creature or one drawn by nothing falls to its icon");
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(between(screen, "privatevoidrenderGrid(", "privatevoidrenderHeading(").contains(
				"for(introw=grid.firstRowBelow(scroll-4);row<grid.rows();row++){if(grid.rowY(row)-scroll>viewport+4){break;}"),
				"only the rows in sight are drawn");
		check(screen.contains("LifeformSlotIcon.render(graphics,choice.kind(),null,x,y);"),
				"each slot draws its creature in that order");
	}

	// F2/F3: a kind against the life points, as the slots, the bar and the follower roster's tiles show it: its count as
	// an item stack's (white, gold while it waits, grey out of reach); out of reach sunk with a lock; a humanoid under
	// Gold Experience says "Requiem only" and shows no count; the chosen one's ring, the cursor's, a new one's frame.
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
				Component.translatable(points + "genes.delete"),
				Component.translatable(points + "genes.delete.confirm"), Component.translatable(points + "genes.delete.question"),
				Component.translatable(points + "genes.count", 8, 16),
				Component.translatable(points + "undead"), Component.translatable(points + "gene.delete_hint")));
		texts.addAll(LifeformBudgetSync.traits(LifeformPoints.FLYING | LifeformPoints.RANGED | LifeformPoints.EXPLOSIVE));
		for (String locale : List.of("en_us", "zh_tw", "zh_cn")) {
			com.google.gson.JsonObject lang = langFile(locale);
			for (String strip : List.of("hint", "hint.variants", "adult", "baby")) {
				String key = "jojo_ripples.choose_lifeform." + strip;
				check(lang.has(key) && !lang.get(key).getAsString().contains("%"), locale + " misses " + key);
			}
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

	// R775 UI review 2, 01: the cursor is found again by what it was on; a kind whose id looks like a form's place ("strip:7", or a
	// mod named strip) is still that kind, and each cell's key finds that cell
	private static void verifyCursorKeys() {
		int columns = GoldExperienceChooseLifeformLayout.forScreen(768, 480, 1).columns();
		HamonSlotGrid grid = HamonSlotGrid.of(new int[] {4}, GoldExperienceChooseLifeformLayout.HEADING, columns, PITCH, PITCH, SLOT,
				new HamonSlotGrid.Strip(1, 3, GoldExperienceChooseLifeformLayout.TOGGLE_CELLS), columns);
		List<String> ids = List.of("strip:fox", "strip:0", "lead:", "minecraft:wolf");
		for (int cell = 0; cell < grid.cells(); cell++) {
			HamonSlotGrid.Kind kind = grid.kind(cell);
			int index = grid.index(cell);
			String key = GoldExperienceChooseLifeformScreen.cellKey(kind, index, kind == HamonSlotGrid.Kind.ITEM ? ids.get(index) : null);
			check(key != null && GoldExperienceChooseLifeformScreen.cellOf(grid, key, ids::indexOf) == cell,
					"cell " + cell + " (" + kind + " " + index + ") is not found again by its key " + key);
		}
		check(GoldExperienceChooseLifeformScreen.cellOf(grid, "item:minecraft:cow", ids::indexOf) == -1,
				"a kind no longer shown is found");
		check(GoldExperienceChooseLifeformScreen.cellKey(HamonSlotGrid.Kind.ITEM, 9, null) == null, "a slot past the choices has a key");
	}

	// R775 UI review 2, 02: held for the choice, the cursor is what is under the pointer each frame, none over empty space, and
	// letting go with the birth menu open chooses nothing; without the hold the cursor stays where the pointer left it
	private static void verifyHeldChoice() {
		check(GoldExperienceChooseLifeformScreen.pointerCursor(5, 7, false) == 7
				&& GoldExperienceChooseLifeformScreen.pointerCursor(5, 7, true) == 7, "the cursor does not follow the pointer");
		check(GoldExperienceChooseLifeformScreen.pointerCursor(5, -1, false) == 5, "the cursor leaves with the pointer");
		check(GoldExperienceChooseLifeformScreen.pointerCursor(5, -1, true) == -1,
				"held for the choice, the cursor stays on a slot the pointer has left");
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(between(screen, "publicvoidrender(GuiGraphicsgui,", "super.render(gui,mouseX,mouseY,partialTick);")
				.contains("if(!birthMenu.isOpen()&&!keysMoved&&(moved||holdMode)){cursor=pointerCursor(cursor,cellAt(mouseX,mouseY),holdMode);}"),
				"the cursor is not the pointer's each frame of the hold");
		check(between(screen, "privatevoidchooseCursorAndClose(){", "onClose();")
				.startsWith("privatevoidchooseCursorAndClose(){if(birthMenu.isOpen()){holdMode=false;return;}"),
				"letting go with the birth menu open chooses");
	}

	// R775 UI review 2, N5: a key GLFW knows only by its scancode (a JIS conversion key) holds the window for the choice like any
	// other: down while the input handler holds its press, let go when its release comes to the window
	private static void verifyScancodeHold() {
		ClientKey conversion = ClientKey.make(InputConstants.Type.SCANCODE, 121);
		check(GoldExperienceChooseLifeformScreen.releasesHeldScancode(conversion, GLFW.GLFW_KEY_UNKNOWN, 121),
				"the held key's release does not let go of it");
		check(!GoldExperienceChooseLifeformScreen.releasesHeldScancode(conversion, GLFW.GLFW_KEY_UNKNOWN, 123),
				"another key's release lets go of it");
		check(!GoldExperienceChooseLifeformScreen.releasesHeldScancode(ClientKey.make(InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G),
				GLFW.GLFW_KEY_G, 34) && !GoldExperienceChooseLifeformScreen.releasesHeldScancode(null, GLFW.GLFW_KEY_UNKNOWN, 121),
				"a key with a key code, or none, is let go by a scancode's release");
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		// the window opens inside the press (Ability.onKeyPress -> onClick), before the handler keeps it: asked at a tick
		check(screen.contains("caseSCANCODE->!scancodeLetGo&&minecraft.isWindowActive()&&InputHandler.getInstance().isHeld(keyHeld,null);"),
				"a scancode key is not held while the handler holds its press");
		check(!between(screen, "privateGoldExperienceChooseLifeformScreen(@NullableClientKeykeyHeld){", "publicstaticvoidopenWindowOnClick(")
				.contains("isHeld("), "the window asks whether the key is held before the handler keeps the press");
		check(screen.contains("publicbooleankeyReleased(intkeyCode,intscanCode,intmodifiers){if(releasesHeldScancode(keyHeld,"
				+ "keyCode,scanCode)){scancodeLetGo=true;}returnsuper.keyReleased(keyCode,scanCode,modifiers);}"),
				"the window misses the release");
	}

	// R775 UI review 2, 03/04/08/11/16: Enter presses the control Tab went to; the left tabs are controls Tab reaches; a click on
	// the grid or a tab takes the keys from the search; the keys' cursor shows its tooltip with the pointer on a tab; the
	// search's whole frame clicks into it
	private static void verifyPickerKeys() {
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		String keys = between(screen, "publicbooleankeyPressed(", "returnsuper.keyPressed(keyCode,scanCode,modifiers);");
		int widget = keys.indexOf("if(enter&&!typing&&getFocused()!=null&&minecraft.getLastInputType()==InputType.KEYBOARD_TAB"
				+ "&&super.keyPressed(keyCode,scanCode,modifiers)){returntrue;}");
		check(widget >= 0 && widget < keys.indexOf("if(enter&&cursor>=0){activate(cursor,Double.NaN);returntrue;}"),
				"Enter takes the cursor from the control Tab went to");
		check(between(screen, "protectedvoidinit(){", "privatevoidaddBirthSlots(").contains("for(inti=0;i<tabs.size();i++){inttabX=HamonWindow.leftTabX(window);"
				+ "addRenderableWidget(newFilterTab(tabX,HamonWindow.leftTabY(window,i),window.x()-tabX,tabs.get(i)));}"),
				"the left tabs are not controls");
		check(screen.contains("privatefinalclassFilterTabextendsAbstractButton") && screen.contains("publicvoidonPress(){setFilterMode(mode);}")
				&& screen.contains("super(x,y,width,HamonLayout.TAB_HEIGHT,mode.label());"), "a tab's key does not switch to it");
		String click = between(screen, "publicbooleanmouseClicked(", "privatevoidplayClick(");
		check(click.contains("playClick();setFocused(null);setFilterMode(tabs.get(i));")
				&& click.contains("if(cell>=0){cursor=cell;//thearrowkeysgotothegridagain,nottothesearchsetFocused(null);"),
				"a click on the grid or a tab leaves the keys in the search");
		check(click.contains("if(searchBox!=null&&button==GLFW.GLFW_MOUSE_BUTTON_LEFT&&overSearchField(mouseX,mouseY)){"
				+ "searchBox.mouseClicked(Mth.clamp(mouseX,searchBox.getX(),searchBox.getRight()-1),"
				+ "Mth.clamp(mouseY,searchBox.getY(),searchBox.getBottom()-1),button);setFocused(searchBox);returntrue;}")
				&& click.indexOf("overClear(mouseX,mouseY)") < click.indexOf("overSearchField(mouseX,mouseY)"),
				"the search's frame does not click into it, or takes the clear cross's click");
		check(between(screen, "privatevoidrenderTooltips(", "privatebooleanoverGeneHeading(").contains("if(!keysMoved&&tab>=0){"),
				"a tab under a resting pointer hides the keys' cursor's tooltip");
	}

	// The Hamon window on the menu's shared parts: the paging keys turn the grid even from the search, the shared search
	// words, the kit's frame, tabs and slots, vanilla's buttons and tooltips; no paper list, no Done or Cancel.
	private static void verifyPickerWiring() {
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		String keys = between(screen, "publicbooleankeyPressed(", "returnsuper.keyPressed(keyCode,scanCode,modifiers);");
		check(keys.contains("if(grip.pageKey(keyCode,!typing)){returntrue;}"), "Page Up / Page Down reach the grid from the search");
		check(keys.indexOf("closeOnSecondClick(") < keys.indexOf("grip.pageKey("), "the opening key still closes first");
		check(keys.contains("booleantyping=getFocused()instanceofEditBox;") && keys.contains("if(!typing&&closeOnSecondClick("),
				"a letter typed into the search never closes the window");
		check(keys.contains("caseGLFW.GLFW_KEY_LEFT->typing?null:HamonSlotGrid.Move.LEFT;"),
				"left and right stay the search field's while it has the keys");
		check(screen.contains("query=SearchQuery.parse(value);") && !screen.contains("searchMatches("),
				"the search is the menu's shared search words");
		check(!screen.contains("unlockAll") && !screen.contains("unlock_all"), "Unlock all is gone");
		check(screen.contains("HamonWindow.inside(graphics,theme,layout.inside());") && screen.contains("HamonWindow.frame(graphics,theme,window);")
				&& screen.contains("HamonWindow.leftTab(graphics,theme,window,i,tabs.get(i)==savedFilterMode);"),
				"the kit's window and its left tabs");
		check(!screen.contains("PaperListBase") && !screen.contains("PaperKit.Action") && !screen.contains("PaperKit.ACCENT")
				&& !screen.contains("PaperKit.INK"), "no paper list, buttons or ink");
		check(!screen.contains("GUI_DONE") && !screen.contains("GUI_CANCEL") && !screen.contains("privatevoiddone("),
				"no Done or Cancel: a click chooses");
		check(screen.contains("privatefinalclassViewButtonextendsAbstractButton") && screen.contains("active=savedViewMode!=view;"),
				"vanilla's buttons, the view in force greyed");
		check(screen.contains("LifeformTooltip.renderVanilla(") && !screen.contains("TooltipParams"), "vanilla's tooltips");
	}

	// What the window tells the server of the choice (the backend's protocol): OPEN as it opens; a click in the kinds' tab
	// sends the kind, also while a gene is chosen (the server's taking it clears the gene), and no gene packet for "no
	// gene"; a click in the Genes tab sends the gene's UUID; CLOSE comes last. Closing without a click, a tab switch or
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
		check(!GoldExperienceLifeformSelection.form("minecraft:cat", false, "minecraft:black", true, null, sent::add)
				&& !GoldExperienceLifeformSelection.form("minecraft:cat", true, null, false, null, sent::add) && sent.isEmpty(),
				"no form goes for a kind the window does not list, or without the user's state: " + sent);

		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(between(screen, "publicvoidadded(){", "}").contains("GoldExperienceLifeformSelection.open(PacketDistributor::sendToServer);"),
				"OPEN goes as the window opens");
		check(between(screen, "publicvoidremoved(){", "super.removed();").contains("GoldExperienceLifeformSelection.close(PacketDistributor::sendToServer);"),
				"CLOSE goes as the window goes, whatever closes it");
		String choose = between(screen, "privatevoidchoose(Choicechoice){", "onClose();");
		check(choose.contains("GoldExperienceLifeformSelection.done(false,choice.id(),listed(choice.id()),null,false,playerState(),"
				+ "PacketDistributor::sendToServer);") && choose.contains("GoldExperienceLifeformSelection.done(true,null,false,choice.id(),"),
				"a click sends its choice before the window closes");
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

	// The undead option (LifeformBudgetConfig, off by default): a name, a one-line tooltip and a hover under the config's own
	// key in English and both Chinese, and the name and tooltip in English in the other locales that name the lifeform
	// settings; the hover's three lines say that the ones met are still recorded and show on Choose Lifeform once it is on,
	// that their genes follow, and that Requiem takes the option too; the file keeps its own longer comment. The kinds tab
	// lists only the synced roster (the server leaves undead out while it is off, and the client's copy drops them by the
	// synced option), row by row with no empty place; an undead kind or gene listed says so in its tooltip, only while the
	// option is on.
	private static void verifyUndeadSetting() {
		var option = LifeformBudgetConfig.get().lifeformAllowUndead;
		String key = option.getSpec().getTranslationKey();
		check("jojo.config.goldExperience.lifeformAllowUndead".equals(key) && Boolean.FALSE.equals(option.getDefault()),
				"the option's key and its default, off: " + key + " " + option.getDefault());
		// the name's word, then a phrase of each of the hover's three lines
		Map<String, List<String>> says = Map.of(
				"en_us", List.of("undead", "still recorded", "Choose Lifeform", "genes", "Requiem"),
				"zh_tw", List.of("不死生物", "仍會記錄", "「選擇生命體」", "基因", "鎮魂曲"),
				"zh_cn", List.of("亡灵生物", "仍会被记录", "“选择生命体”", "基因", "镇魂曲"));
		for (Map.Entry<String, List<String>> locale : says.entrySet()) {
			com.google.gson.JsonObject lang = langFile(locale.getKey());
			List<String> words = locale.getValue();
			check(lang.has(key) && lang.has(key + ".tooltip") && lang.has(key + ".hover"), locale.getKey() + " names the option");
			check(lang.get(key).getAsString().contains(words.get(0)), locale.getKey() + " name: " + lang.get(key));
			String tooltip = lang.get(key + ".tooltip").getAsString();
			check(!tooltip.contains("\n") && tooltip.contains(words.get(0)), locale.getKey() + " tooltip in one line: " + tooltip);
			String[] lines = lang.get(key + ".hover").getAsString().split("\n");
			check(lines.length == 3, locale.getKey() + " hover in three lines: " + List.of(lines));
			check(lines[0].contains(words.get(1)) && lines[0].contains(words.get(2)), locale.getKey() + " hover line 1: " + lines[0]);
			check(lines[1].contains(words.get(3)), locale.getKey() + " hover line 2: " + lines[1]);
			check(lines[2].contains(words.get(4)), locale.getKey() + " hover line 3: " + lines[2]);
		}
		String comment = option.getSpec().getComment();
		check(comment != null && comment.contains(String.join("\n", LifeformBudgetConfig.UNDEAD_COMMENT)),
				"the file keeps its own comment: " + comment);
		// these are not kept complete: the option may be missing there and shows in English, but never empty
		for (String other : SmallLocales.NAMES) {
			com.google.gson.JsonObject lang = langFile(other);
			for (String part : List.of(key, key + ".tooltip")) {
				check(!lang.has(part) || !lang.get(part).getAsString().isBlank(), other + " leaves " + part + " empty");
			}
		}
		// the languages translated in R775 name it in their own words
		for (String other : List.of("de_de", "es_es", "fr_fr", "ja_jp", "ko_kr", "ru_ru", "uk_ua")) {
			com.google.gson.JsonObject lang = langFile(other);
			check(lang.has(key) && !lang.get(key).getAsString().isBlank() && lang.has(key + ".tooltip")
					&& !lang.get(key + ".tooltip").getAsString().isBlank(), other + " names the option");
		}

		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(screen.contains("List<EntitySubtype<?>>listed=state.visibleLifeforms(minecraft.level);refreshListed(state,listed);")
				&& screen.contains("groups=ModGroups.byMod(shown,Choice::namespace,ModGroups::modName);"),
				"the kinds tab shows the synced roster, nothing else");
		String state = compact(source("impl/stands/goldexperience/GoldExperienceLifeformState.java"));
		check(between(state, "publicList<EntitySubtype<?>>visibleLifeforms(Levellevel){if(level.isClientSide()){", "}")
				.contains(".filter(kind->allowsUndeadKind(kind,lifeformAllowUndeadFromSync))"),
				"the client's roster drops undead kinds by the synced option");
		check(screen.contains("int[]sizes=groups.stream().mapToInt(group->group.items().size()).toArray();"),
				"the slots fill the rows in order, with no place kept for a kind gone");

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
		check(between(screen, "privateList<Component>kindTooltip(", "returnlines;").contains("addUndeadNote(lines,data.allowedUndead(choice.id()));")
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
	// tab's count says how many, its tooltip why, and with nothing else to show the tab says so; with none hidden it is blank.
	private static void verifyHiddenGenes() {
		Component count = GoldExperienceChooseLifeformScreen.geneCountLine(8, 16, 0);
		check(key(count).equals("jojo_ripples.lifeform_points.genes.count") && List.of(args(count)).equals(List.of(8, 16)),
				"no hidden gene: the plain count " + count);
		Component hidden = GoldExperienceChooseLifeformScreen.geneCountLine(8, 16, 2);
		check(key(hidden).equals("jojo_ripples.lifeform_points.genes.count.hidden")
				&& List.of(args(hidden)).equals(List.of(8, 16, 2)), "two hidden: the count says so " + hidden);
		check(GoldExperienceChooseLifeformScreen.emptyGenesLine(0) == null, "an empty library leaves the tab blank");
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
		check(between(screen, "privatevoidrenderHeading(", "@NullableprivateStringarmedGene(")
				.contains("text=geneCountLine(data.genes().size(),data.geneCap(),data.hiddenGenes());"),
				"the Genes heading counts the hidden genes");
		check(between(screen, "privatevoidrenderEmptyMessage(", "privatevoidrenderSearchField(")
				.contains("Componenttext=genesTab()&&data.genes().isEmpty()?emptyGenesLine(data.hiddenGenes()):null;"),
				"the empty tab tells of hidden genes, and only of them");
		check(between(screen, "privatevoidrenderTooltips(", "privatebooleanoverGeneHeading(").contains(
				"elseif(genesTab()&&data.hiddenGenes()>0&&overGeneHeading(mouseX,mouseY)){lines=List.of(Component.translatable("
				+ "POINTS+\"genes.hidden.tooltip\",data.hiddenGenes()));}"), "the heading's tooltip says why genes are hidden");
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

	// No Done (owner, 2026-12-13): a click chooses and closes; a birth order goes to the server as it changes; New goes
	// as the window closes. The time of a birth order steps from the keyboard as from the wheel.
	private static void verifySavedAtOnce() {
		String slot = compact(source("client/ui/screen_jojomenu/BirthOrderSlot.java"));
		check(slot.contains("privatevoidchanged(){refresh();onChange.run();}"), "a birth slot tells the screen of each change");
		check(between(slot, "staticbooleansave(", "returntrue;").contains("PacketDistributor.sendToServer(newClBirthPresetPacket(profileId,orders));"),
				"saving sends the birth orders");
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(screen.contains("birthMenu,()->BirthOrderSlot.save(profileId,BirthOrderSlot.orders(birthSlots)));"),
				"each change of a birth slot is saved at once");
		check(!screen.contains("stagedBirth") && !screen.contains("selected.pending"), "nothing waits for a Done");
		check(!screen.contains("publicvoidonClose(){") && screen.contains("PacketDistributor.sendToServer(ClGELifeformUiPacket.clearUnseen());")
				&& screen.split(java.util.regex.Pattern.quote("ClGELifeformUiPacket.clearUnseen()"), -1).length == 2,
				"closing clears New, whatever closes the window");
		check(BirthOrderSlot.steppedTicks(600, 1, 1200) == 700 && BirthOrderSlot.steppedTicks(600, -1, 1200) == 500
				&& BirthOrderSlot.steppedTicks(1200, 1, 1200) == 1200 && BirthOrderSlot.steppedTicks(100, -1, 1200) == 100,
				"a birth order's time steps out of its range");
		check(slot.contains("if(isFocused()&&(keyCode==GLFW.GLFW_KEY_RIGHT||keyCode==GLFW.GLFW_KEY_LEFT)){returnstepTime("),
				"the time has no keyboard control");
		// P-GE-03: headings and tooltips name the kind's mod, never its registry id
		String tooltip = between(screen, "privateList<Component>kindTooltip(", "returnlines;");
		check(tooltip.contains("lines.add(Component.literal(ModGroups.modName(choice.namespace())).withStyle(ChatFormatting.BLUE,ChatFormatting.ITALIC));")
				&& !tooltip.contains("Component.literal(choice.id())"), "the tooltip names the mod in blue italics, never the id");
		check(between(screen, "privatevoidrenderHeading(", "@NullableprivateStringarmedGene(").contains("text=Component.literal(group.name());"),
				"a group's heading is its mod's name");
		String head = compact(source("impl/stands/goldexperience/client/LifeformStandHead.java"));
		check(head.contains("returntype!=null?type.name.get():fallbackName(standId);")
				&& head.contains("returnComponent.literal(ModGroups.title(standId.getPath()));")
				&& "Star Light".equals(rotp.core.client.ui.hamonkit.ModGroups.title("star_light")),
				"a gene's Stand that the game no longer has is named by its words, never its raw id");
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
		check(slot.contains("publicvoidonPress(){slot.openVariants();}") && !slot.contains("stepVariant(1)"),
				"a click on the chevron does not list the variants");
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		check(screen.contains("if(birthMenu.mouseClicked(mouseX,mouseY,button)){returntrue;}")
				&& screen.contains("if(birthMenu.keyPressed(keyCode)){returntrue;}")
				&& screen.contains("if(birthMenu.mouseScrolled(scrollY)){returntrue;}")
				&& screen.contains("birthMenu.render(gui,font,theme,mouseX,mouseY);")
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
