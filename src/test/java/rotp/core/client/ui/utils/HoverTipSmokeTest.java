package rotp.core.client.ui.utils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.api.client.StandInfoBlocks;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * R773 text rules (ui-text/TEXT-RULES.md): an item's hover box shows after the pointer rests 1.5 s on its small text, at
 * (8, 8) beside the pointer and turned back at the screen's edges, see-through at 0xC0-0xCC on the page's colour with a
 * one-pixel edge, padding 4, at most 160 wide; a click, a scroll or a drag takes it away. Checks the rules and that the
 * settings rows, the follower panels and the birth order slots use them.
 */
public final class HoverTipSmokeTest {
	private HoverTipSmokeTest() {}

	public static void main(String[] args) {
		verifySpec();
		verifyTiming();
		verifyCancel();
		verifyPlacement();
		verifyDrawing();
		verifySettingsRows();
		verifyFollowerButtons();
		verifyBirthSlots();
		verifyButtonSettings();
		verifyStandInfoBlocks();
		verifyText();
		verifyHelperText();
		System.out.println("Hover tip smoke test passed");
	}

	// R775 screen helper text (agy core.tsv): an empty list, a missing power, how to click, and a hover that repeats its
	// button say nothing; a limit once always on the page waits in its item's hover
	private static void verifyHelperText() {
		Map<String, List<String>> gone = new LinkedHashMap<>();
		gone.put("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java",
				List.of("\"clear_search\"", "\"no_match\"", "\"jojo_ripples.lifeform.none\"", "\"gene.hint\"", "\"genes.empty\""));
		gone.put("impl/stands/goldexperience/client/GoldExperienceLifeformsScreen.java",
				List.of("clear_search", "no_match", "\"empty\""));
		gone.put("client/ui/screen/follower/FollowerRosterScreen.java",
				List.of("clear_search", "\"no_match\"", "\"empty\"", "\"hint_pick\"", "\"hint_order\""));
		gone.put("client/ui/screen/follower/FollowerTooltips.java", List.of("\"tooltip.pick\"", "\"tooltip.unpick\""));
		gone.put("impl/stands/goldexperience/client/LifeformPointsMeter.java", List.of("\"tooltip.none\""));
		gone.put("client/ui/screen_jojomenu/BirthOrderSlot.java", List.of("\"none.desc\""));
		gone.put("impl/powers/hamon/client/HamonStatsScreen.java",
				List.of("stats.unavailable", "\"hamon.breathing_stat.desc.gap\"", "\"hamon.breathing_stat.desc2\"", "desc2.mask"));
		gone.put("impl/powers/hamon/client/HamonSkillsScreen.java", List.of("stats.unavailable", "creative_hint", "creative_unlock",
				"technique_slot.free", "\"hamon.unspent_points\"", "view.titleKey+\".desc\",onlyOne"));
		gone.put("powersystem/playerpower/client_screens/PlayerPowerSkillsScreen.java", List.of("stats.unavailable",
				"ability_overview", "creative_hint", "creative_unlock", "\"jojo_ripples.player_power.skills.none\"", "not_selected"));
		gone.put("powersystem/standpower/client_screens/StandTogglesScreen.java", List.of("key_hint"));
		gone.put("impl/powers/vampirism/client/VampirismStatsScreen.java", List.of("stats.unavailable"));
		for (Map.Entry<String, List<String>> file : gone.entrySet()) {
			String text = compact(source(file.getKey()));
			for (String part : file.getValue()) {
				require(!text.contains(part), file.getKey() + " still says " + part);
			}
		}
		String stats = compact(source("impl/powers/hamon/client/HamonStatsScreen.java"));
		String limits = between(stats, "privatestaticList<Component>breathingLimits(", "privatebooleanrenderStatTooltip(");
		require(limits.contains("if(data.breathingCanGoDown(player)){lines.add(Component.translatable(\"hamon.breathing_stat.desc3\"));}")
				&& limits.contains("if(gap>=0){lines.add(Component.translatable(\"hamon.breathing_stat.desc4\",gap));}")
				&& count(stats, "breathing_stat.desc3") == 1 && count(stats, "breathing_stat.desc4") == 1,
				"Breathing's decay and cap are not in its hover box alone");
		require(stats.contains("hoverTip.offer(\"breathing\",windowX+CONTENT_X,breathingStatContentY,CONTENT_WIDTH,"
				+ "breathingEndContentY-breathingStatContentY,mouseX,contentY,()->breathingLimits(data,player));"),
				"Breathing's name and line do not offer its hover box");
		require(count(stats, "hoverTip.render(gui,font,mouseX,mouseY);") == 3 && count(stats, "hoverTip.cancel();") == 3,
				"the stats page does not draw its hover box on each way out, or keeps it on a click, scroll or drag");
		require(count(stats, "training.average.desc") == 1 && between(stats, "privatevoidrenderExercisesAverageTooltip(",
				"privatevoidrenderCompletedExerciseTooltip(").contains("\"jojo_ripples.hamon.training.average.desc\""),
				"the training bar's rule is not in the bar's own tooltip");
		String skills = compact(source("impl/powers/hamon/client/HamonSkillsScreen.java"));
		require(count(skills, "techniques.tab.desc.only_one") == 1 && between(skills, "privateComponentpickTechniqueTooltip(",
				"returntooltip;}").contains("if(!HamonData.mixHamonTechniques()){lines.add(Component.translatable("
				+ "\"hamon.techniques.tab.desc.only_one\")"), "the one-technique rule is not in the pick button's tooltip");
		require(skills.contains("elseif(view!=View.TECHNIQUE){renderTabDescription(gui);}"), "the techniques' tab still says its description");
	}

	// the Stand toggles and two Stand display settings are rows of the settings too: their own screens' buttons show the
	// row's small text and hover text in one tooltip
	private static void verifyButtonSettings() {
		String tip = compact(source("client/ui/utils/HoverTip.java"));
		require(between(tip, "publicstaticComponentsmallTextAndHover(StringlabelKey){", "publicvoidoffer(")
				.contains("returnhover.isBlank()?text:text.append(\"\\n\").append(hover);"), "the hover text follows the small text when there is one");
		require(compact(source("powersystem/standpower/client_screens/StandTogglesScreen.java"))
				.contains("hoverTip.offer(button,mouseX,mouseY,()->lines(HoverTip.smallTextAndHover(toggle.langKey()))))"),
				"each Stand toggle's button says both, in the paper hover box");
		String display = compact(source("powersystem/standpower/client_screens/StandDisplaySettingsScreen.java"));
		require(display.contains("HoverTip.smallTextAndHover(\"jojo_ripples.stand_display.attack_target_lock\")")
				&& display.contains("HoverTip.smallTextAndHover(\"jojo_ripples.stand_display.aim_assist\")"), "the barrage lock and aim assist buttons say both");
	}

	// the add-ons' blocks about the player on the Stand info page: right of the model, above the description, one under
	// another; a block the server's add-on does not back, or one that fails, does not show; their hover texts in the box
	private static void verifyStandInfoBlocks() {
		StandInfoBlocks.Block shown = block(true);
		StandInfoBlocks.register(block(false));
		StandInfoBlocks.register(shown);
		StandInfoBlocks.register(new StandInfoBlocks.Block() {
			@Override public boolean visible() { throw new IllegalStateException("an add-on's fault"); }
			@Override public int height(int width) { return 10; }
			@Override public void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY) {}
			@Override public List<Component> hover(int mouseX, int mouseY) { return List.of(); }
		});
		require(StandInfoBlocks.visible().equals(List.of(shown)), "a hidden or failing block shows, or a visible one does not");
		// an add-on built against an older core sends a block that only has the methods, by IMC
		StandInfoBlocks.Block adapted = StandInfoBlocks.adapt((java.util.function.Supplier<Object>) DuckBlock::new);
		require(adapted.visible() && adapted.height(98) == 98 + 1 && adapted.hover(3, 4).equals(List.of(Component.literal("3,4")))
				&& adapted.hover(0, 0).isEmpty(), "a block sent by IMC does not answer as its own methods do");
		boolean refused = false;
		try {
			StandInfoBlocks.adapt(new Object());
		}
		catch (IllegalArgumentException expected) {
			refused = true;
		}
		require(refused, "an object without the block's methods was taken as a block");
		require(java.util.Arrays.equals(StandInfoBlocks.tops(new int[] {64, 20, 5}), new int[] {0, 68, 92}),
				"blocks do not follow one another 4 apart");
		require(StandInfoBlocks.X >= 120 && StandInfoBlocks.X + StandInfoBlocks.WIDTH <= 226
				&& StandInfoBlocks.Y >= 64 && StandInfoBlocks.Y + StandInfoBlocks.HEIGHT <= 160,
				"the blocks' area runs into the stats, the model's half or the description");
		String page = compact(source("powersystem/standpower/client_screens/StandInfoScreen.java"));
		require(page.contains("renderBlocks(guiGraphics,x,y,mouseX,mouseY);ejectButton.render(guiGraphics,mouseX,mouseY,p_283123_);"
				+ "renderTabs(guiGraphics,this);"
				+ "renderTabTooltip(guiGraphics,this,mouseX,mouseY);hoverTip.render(guiGraphics,font,mouseX,mouseY);}"),
				"the page does not draw the blocks, or the hover box is not last");
		// the area ends above the Eject Stand Disc button while that shows
		require(page.contains("intareaHeight=StandEjectButton.blocksHeight(ejectButton.visible);"
						+ "guiGraphics.enableScissor(left,top,left+StandInfoBlocks.WIDTH,top+areaHeight);")
						&& rotp.core.powersystem.standpower.client_screens.StandEjectButton.blocksHeight(false) == StandInfoBlocks.HEIGHT
						&& rotp.core.powersystem.standpower.client_screens.StandEjectButton.blocksHeight(true) < StandInfoBlocks.HEIGHT,
				"a block can draw outside its area");
		// R775: with a block showing the Stand's model keeps the page's left part; with none it takes the page's middle
		require(StandInfoBlocks.modelLeft(100, 230, true) == 100, "a block on the page moved the Stand's model");
		require(StandInfoBlocks.modelLeft(100, 230, false) + StandInfoBlocks.MODEL_MIDDLE == 100 + 230 / 2,
				"with no block showing, the Stand's model is off the page's middle");
		require(page.contains("StandInfoBlocks.modelLeft(x,width,ClassicLook.on()||!shownBlocks.isEmpty()||ejectButton.visible),y,35);")
				&& page.contains("shownBlocks=StandInfoBlocks.visible();") && page.contains("List<StandInfoBlocks.Block>blocks=shownBlocks;"),
				"the page does not place the model by the blocks it draws this frame");
		String skins = compact(source("client/standskin/StandSkinsScreen.java"));
		require(skins.contains("renderStandModel(gui,windowX+45,") && skins.contains("renderStandModel(gui,windowX+60,")
				&& skins.contains("renderSkinIcon(gui,skin,windowX+52,"),
				"the model's figures or its icon left the middle StandInfoBlocks.MODEL_MIDDLE names");
		// L1: Hey Ya! is no EntityStandType and its info page showed nothing where the model goes
		String bare = compact(source("client/standskin/StandSkinsScreen.java").replaceAll("(?m)//.*$", ""));
		String info = bare.substring(bare.indexOf("publicvoidrenderInStandInfo("), bare.indexOf("publicvoidrenderAdditional("));
		require(info.contains("if(drawn){") && info.contains("infoFront);return;}}")
				&& info.endsWith("}renderSkinIcon(gui,skin,windowX+52,windowY+100,48);}@ApiStatus.NonExtendable"),
				"a Stand the page cannot draw as a model, an entity-less one too, does not show its icon there");
		for (String handler : List.of("mouseClicked(doublemouseX,doublemouseY,intbutton){hoverTip.cancel();",
				"mouseDragged(doublemouseX,doublemouseY,intbutton,doubledragX,doubledragY){hoverTip.cancel();",
				"mouseScrolled(doublemouseX,doublemouseY,doublescrollX,doublescrollY){hoverTip.cancel();")) {
			require(page.contains(handler), "the page's hover box does not go on " + handler.substring(0, handler.indexOf('(')));
		}
	}

	public static final class DuckBlock {
		public boolean visible() { return true; }
		public int height(int width) { return width + 1; }
		public void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY) {}
		public List<Component> hover(int mouseX, int mouseY) {
			return mouseX == 0 ? null : List.of(Component.literal(mouseX + "," + mouseY));
		}
	}

	private static StandInfoBlocks.Block block(boolean visible) {
		return new StandInfoBlocks.Block() {
			@Override public boolean visible() { return visible; }
			@Override public int height(int width) { return 10; }
			@Override public void render(GuiGraphics graphics, Font font, int x, int y, int width, int mouseX, int mouseY) {}
			@Override public List<Component> hover(int mouseX, int mouseY) { return List.of(); }
		};
	}

	// R773 text rules: a setting's small text is one line and its hover box text is in all three languages; the other
	// languages keep their own long text, so their hover is empty, except the languages translated in R775, which carry the
	// hover text of en_us in their own words; none of the rules' banned words in this text
	private static void verifyText() {
		Map<String, JsonObject> langs = new LinkedHashMap<>();
		for (String locale : List.of("en_us", "zh_cn", "zh_tw", "en_pt", "es_es", "es_ve", "it_it", "ja_jp", "lzh", "pt_br",
				"ru_ru", "uk_ua", "de_de", "fr_fr", "ko_kr")) {
			langs.put(locale, lang(locale));
		}
		Set<String> hovers = new TreeSet<>();
		langs.get("en_us").keySet().stream().filter(key -> key.endsWith(".hover")).forEach(hovers::add);
		require(hovers.size() >= 60, "the settings carry their hover text: " + hovers.size());
		for (String locale : List.of("en_us", "zh_cn", "zh_tw")) {
			JsonObject lang = langs.get(locale);
			Set<String> own = new TreeSet<>();
			lang.keySet().stream().filter(key -> key.endsWith(".hover")).forEach(own::add);
			require(own.equals(hovers), locale + " has the same hover keys as en_us");
			for (String key : own) {
				String small = key.substring(0, key.length() - ".hover".length()) + ".tooltip";
				require(!lang.get(key).getAsString().isBlank(), locale + " " + key + " is empty");
				require(lang.has(small) && !lang.get(small).getAsString().contains("\n"), locale + " " + small + " is one line");
			}
		}
		// es_ve is not kept complete: it need not carry a hover, a missing key falls back to English
		List<String> translated = List.of("es_es", "ja_jp", "ru_ru", "uk_ua", "de_de", "fr_fr", "ko_kr");
		for (Map.Entry<String, JsonObject> other : langs.entrySet()) {
			if (translated.contains(other.getKey())) {
				JsonObject lang = other.getValue();
				for (String key : hovers) {
					String small = key.substring(0, key.length() - ".hover".length()) + ".tooltip";
					require(lang.has(key), other.getKey() + " has " + key);
					require(lang.has(small) && !lang.get(small).getAsString().contains("\n"), other.getKey() + " " + small + " is one line");
				}
			}
			else if (!List.of("en_us", "zh_cn", "zh_tw", "es_ve").contains(other.getKey())) {
				for (String key : other.getValue().keySet()) {
					require(!key.endsWith(".hover") || other.getValue().get(key).getAsString().isEmpty(),
							other.getKey() + " " + key + " is left empty: its own small text is whole");
				}
			}
		}
		List<String> prefixes = List.of("jojo.config.", "jojo_ripples.config.", "jojo_ripples.followers.",
				"jojo_ripples.lifeforms.", "jojo_ripples.lifeform_points.", "jojo_ripples.birth_orders.", "jojo_ripples.order.",
				"jojo_ripples.stand_display.", "jojo_ripples.stand_toggles.", "jojo.screen.edit_hud_layout");
		Map<String, List<String>> banned = Map.of(
				"zh_cn", List.of("让你", "才算数", "只要", "请注意", "这意味着", "不仅", "确保", "—", "！", "!"),
				"zh_tw", List.of("讓你", "才算數", "只要", "請注意", "這意味著", "不僅", "確保", "—", "！", "!"),
				"en_us", List.of("lets you", "make sure", "ensure", "note that", "this means", "not only", "—", "!", " - "));
		for (Map.Entry<String, List<String>> words : banned.entrySet()) {
			for (Map.Entry<String, JsonElement> entry : langs.get(words.getKey()).entrySet()) {
				if (prefixes.stream().anyMatch(entry.getKey()::startsWith)) {
					String text = entry.getValue().getAsString().toLowerCase(Locale.ROOT);
					for (String word : words.getValue()) {
						require(!text.contains(word), words.getKey() + " " + entry.getKey() + " says \"" + word + "\"");
					}
				}
			}
		}
	}

	private static JsonObject lang(String locale) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/resources/assets/jojo_ripples/lang/" + locale + ".json");
		try {
			return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
		}
		catch (IOException e) {
			throw new IllegalStateException("HoverTipSmokeTest: cannot read " + path, e);
		}
	}

	private static void verifySpec() {
		require(HoverTipRules.DELAY_MILLIS == 1500L, "the box waits 1.5 s");
		require(HoverTipRules.BACKGROUND_ALPHA >= 0xC0 && HoverTipRules.BACKGROUND_ALPHA <= 0xCC, "the box is 75-80% opaque");
		require(HoverTipRules.MAX_WIDTH == 160 && HoverTipRules.PADDING == 4 && HoverTipRules.BORDER == 1 && HoverTipRules.OFFSET == 8,
				"160 wide at most, padding 4, a one-pixel edge, 8 from the pointer");
		require(HoverTipRules.background(0xFFEEF0F2) == 0xC8EEF0F2, "the page's colour at the box's alpha");
		require(HoverTipRules.boxWidth(500) == HoverTipRules.MAX_WIDTH, "a long line is wrapped inside the 160");
		require(HoverTipRules.boxWidth(40) == 50, "the box is its widest line with padding and edge");
		require(HoverTipRules.boxHeight(1) == 19 && HoverTipRules.boxHeight(3) == 39, "ten pixels a line, padding and edge round them");
	}

	private static void verifyTiming() {
		HoverTipRules.Timer timer = new HoverTipRules.Timer();
		require(!timer.step(null, 0), "nothing under the pointer: no box");
		require(!timer.step("a", 100), "just arrived: no box");
		require(!timer.step("a", 1599), "1.499 s: not yet");
		require(timer.step("a", 1600), "1.5 s on the same item: the box");
		require(!timer.step("b", 1700), "another item counts again");
		require(!timer.step("b", 3199), "the other item's 1.5 s is its own");
		require(timer.step("b", 3200), "the other item's box after its own 1.5 s");
		require(!timer.step(null, 3300), "left the item: gone");
		require(!timer.step("b", 3400) && !timer.step("b", 4899) && timer.step("b", 4900), "back on it: counted from the return");
		require(timer.step(new String("b"), 5000), "the same item named anew each frame is the same item");
	}

	private static void verifyCancel() {
		HoverTipRules.Timer timer = new HoverTipRules.Timer();
		timer.step("a", 0);
		require(timer.step("a", 1500), "shown");
		timer.cancel();
		require(!timer.step("a", 1600) && !timer.step("a", 60000), "a click, scroll or drag hides it while the pointer stays");
		require(!timer.step(null, 60001), "left");
		require(!timer.step("a", 60002) && timer.step("a", 61502), "back on the item: it counts again");
		timer.cancel();
		require(!timer.step("c", 61600) && timer.step("c", 63100), "moving to another item after a click counts there");
	}

	private static void verifyPlacement() {
		require(HoverTipRules.place(100, 50, 640) == 108, "8 past the pointer");
		require(HoverTipRules.place(582, 50, 640) == 590, "a box that just reaches the edge stays on the pointer's right");
		require(HoverTipRules.place(583, 50, 640) == 525, "one pixel past the edge: before the pointer");
		require(HoverTipRules.place(30, 50, 60) == 0, "no room on either side: at the near edge");
		require(HoverTipRules.place(10, 700, 640) == 0, "larger than the screen: from its top or left");
	}

	private static void verifyDrawing() {
		String tip = compact(source("client/ui/utils/HoverTip.java"));
		require(tip.contains("graphics.pose().translate(0F,0F,ON_TOP);") && tip.contains("privatestaticfinalfloatON_TOP=400F;"),
				"the box is drawn over everything");
		require(tip.contains("HoverTipRules.place(mouseX,width,graphics.guiWidth())")
				&& tip.contains("HoverTipRules.place(mouseY,height,graphics.guiHeight())"), "placed by the rules on both axes");
		require(tip.contains("graphics.fill(x,y,x+width,y+height,HoverTipRules.background(page));")
				&& tip.contains("graphics.renderOutline(x,y,width,height,0xFF000000|edge);"), "a see-through page with a solid edge");
		require(tip.contains("CjkText.split(font,line,HoverTipRules.TEXT_WIDTH)"), "the lines are wrapped to the box");
		require(tip.contains("if(!timer.step(item,Util.getMillis())||source==null){return;}"), "nothing drawn before its time");
		require(!tip.contains("playSound") && !tip.contains("SoundManager"), "no sound");
	}

	private static void verifySettingsRows() {
		String screen = compact(source("config/client/screen/ModConfigScreen.java"));
		String render = between(screen, "publicvoidrender(GuiGraphicsgraphics,intmouseX,intmouseY,floatpartialTick){", "privatevoidrenderHeader(");
		require(render.trim().endsWith("hoverTip.render(graphics,font,mouseX,mouseY);}"), "the settings screen draws the hover box last");
		require(between(screen, "publicbooleanmouseClicked(", "publicbooleanmouseScrolled(").contains("hoverTip.cancel();")
				&& between(screen, "publicbooleanmouseScrolled(", "publicbooleanmouseDragged(").contains("hoverTip.cancel();")
				&& between(screen, "publicbooleanmouseDragged(", "returnsuper.mouseDragged(").contains("hoverTip.cancel();"),
				"a click, a scroll and a drag take the box away");
		require(!screen.contains("TOOLTIP_DELAY_MILLIS") && !screen.contains("hoverRow"), "the rows' old quick tooltip is gone");
		String rows = compact(source("config/client/screen/ConfigRowList.java"));
		require(rows.contains("hovered.offerHoverTip(host.hoverTip(),mouseX,mouseY,getY(),getBottom());")
				&& rows.contains("Rowhovered=hoveredRow();"), "the row under the pointer (not under the pinned header) offers its box");
		String row = between(rows, "staticfinalclassSettingRowextendsRow{", "staticfinalclassSectionRowextendsRow{");
		require(row.contains("Stringsmall=ConfigTooltips.smallText(entry);")
				&& row.contains("Stringname=PaperUi.oneLine(font,label,labelRight-flagsWidth-textX);")
				&& row.contains("Stringshown=PaperUi.oneLine(font,small,labelRight-textX);")
				&& row.contains("PaperUi.text(graphics,font,Component.literal(shown),textX,top+SMALL_TEXT_Y,"),
				"a setting shows its name and its small text, one line each");
		require(row.contains("hoverY=top-1;hoverHeight=SMALL_TEXT_Y+10;") && row.contains("tip.offer(this,hoverX,top,hoverWidth,bottom-top,mouseX,mouseY,")
				&& row.contains("ConfigTooltips.forHover(entry,host.store(),name,small)"), "the box is offered on the name and the small text under it");
		String tooltips = compact(source("config/client/screen/ConfigTooltips.java"));
		String hover = between(tooltips, "staticList<Component>forHover(", "privatestaticvoidaddDetails(");
		require(hover.contains("if(nameCut){lines.add(PaperUi.label(entry));}") && hover.contains("if(smallTextCut&&!description.isBlank())")
				&& !hover.contains("BOLD"), "the box repeats only what the row had to cut");
		require(between(tooltips, "privatestaticvoidaddDetails(", "staticComponentrangeOf(")
				.contains("Language.getInstance().getOrDefault(ConfigWidgetRules.hoverKey(entry),\"\")"), "the box says the setting's hover text");
		require(compact(source("config/editor/client/ConfigWidgetRules.java")).contains("returnlabelKey(entry)+\".hover\";"),
				"a setting's hover text is its name's key with .hover");
	}

	private static void verifyFollowerButtons() {
		String controls = compact(source("client/ui/screen/follower/FollowerControls.java"));
		String orders = between(controls, "List<AbstractWidget>orders(", "privatestaticStringmodeOf(");
		require(!orders.contains("setTooltip(") && count(orders, "hover(") == 6 && orders.startsWith("List<AbstractWidget>orders(Fontfont,Minecraftminecraft,List<FollowerRow>picked){hovers.clear();"),
				"what an order does is in its hover box, for the buttons of this build only");
		require(controls.contains("if(shown.contains(widget)){tip.offer(widget,mouseX,mouseY,()->List.of(text));}"),
				"only a button the screen shows offers its box");
		for (String file : new String[] {"FollowerPanelScreen.java", "FollowerRosterScreen.java"}) {
			String screen = compact(source("client/ui/screen/follower/" + file));
			require(screen.contains("controls.offerHoverTips(hoverTip,children(),mouseX,mouseY);hoverTip.render(graphics,font,mouseX,mouseY);")
					&& count(screen, "hoverTip.cancel();") == 3, file + " draws the order buttons' box and takes it away on a click, scroll or drag");
		}
	}

	private static void verifyBirthSlots() {
		String slot = compact(source("client/ui/screen_jojomenu/BirthOrderSlot.java"));
		require(!slot.contains("setTooltip(") && slot.contains("tip.offer(this,mouseX,mouseY,()->hoverLines);")
				&& slot.contains("tip.offer(variants,mouseX,mouseY,()->variants.hoverLines);"), "a birth slot and its chevron use the hover box");
		require(slot.contains("if(!saysBirth){lines.add(Component.translatable(TEXT+\"slot_title\"));}"),
				"a slot that says Birth: on its face does not say it again");
		String screen = compact(source("client/ui/screen_jojomenu/GoldExperienceChooseLifeformScreen.java"));
		require(screen.contains("for(BirthOrderSlotslot:birthSlots){slot.offerHoverTips(hoverTip,mouseX,mouseY);}hoverTip.render(gui,font,mouseX,mouseY);")
				&& count(screen, "hoverTip.cancel();") == 3 && screen.contains("birthSlots.add(slot);") && screen.contains("birthSlots.clear();"),
				"Choose Lifeform draws its slots' box and takes it away on a click, scroll or drag");
	}

	private static int count(String text, String part) {
		int count = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
			count++;
		}
		return count;
	}

	static String between(String text, String from, String to) {
		int start = text.indexOf(from);
		int end = start >= 0 ? text.indexOf(to, start + from.length()) : -1;
		require(start >= 0 && end > start, "cannot find " + from + " .. " + to);
		return text.substring(start, end);
	}

	static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("HoverTipSmokeTest: cannot read " + path, e);
		}
	}

	static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("HoverTipSmokeTest: " + message);
		}
	}
}
