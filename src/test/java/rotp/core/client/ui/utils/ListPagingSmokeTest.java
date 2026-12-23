package rotp.core.client.ui.utils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R773 list-screen audit (owner's rule of 11-26): every list that can overflow has a bar to drag, a click on its track turns a
 * page, and Page Up, Page Down, Home and End move it. Checks the shared arithmetic and that the menu's lists use it.
 */
public final class ListPagingSmokeTest {
	private ListPagingSmokeTest() {}

	public static void main(String[] args) {
		verifyThumb();
		verifyKeys();
		verifyTrackAndDrag();
		verifyPaperListWiring();
		verifyGripOnScrolling();
		verifyGripWiring();
		verifyMenuScreensWiring();
		verifySettingsListsWiring();
		verifyControlSchemeLang();
		System.out.println("List paging smoke test passed");
	}

	private static void verifyMenuScreensWiring() {
		String controls = compact(source("client/ui/screen_jojomenu/ControlSchemeScreen.java"));
		require(controls.contains("guiGraphics.enableScissor(x+SIDEBAR_LEFT,y+SIDEBAR_TOP,x+SIDEBAR_BAR_X-1,y+SIDEBAR_BOTTOM);")
				&& controls.contains("guiGraphics.pose().translate(0,-sidebarScroll,0);"),
				"the controls sidebar is cut at its panel and moved by its scroll");
		require(controls.contains("sidebarGrip.bar(x+SIDEBAR_BAR_X,y+SIDEBAR_TOP,PaperKit.SCROLL_BAR_WIDTH,SIDEBAR_BOTTOM-SIDEBAR_TOP)")
				&& controls.contains("keybindGrip.bar(x+KEYBIND_BAR_X,y+keybindRowsY,PaperKit.SCROLL_BAR_WIDTH,"),
				"the sidebar and the key list draw their paper bars");
		require(constant(controls, "SIDEBAR_BOTTOM") <= constant(controls, "BOTTOM_BUTTONS_Y"),
				"the sidebar's icons lie over the Add Key button and lose their clicks to it");
		require(controls.contains("mouseY+=sidebarScroll;") && controls.contains("mouseY-=getWindowY(this)+SLOTS_Y_OFFSET-sidebarScroll;"),
				"a click on the sidebar finds what is drawn under it after the scroll");
		String keys = between(controls, "publicbooleankeyPressed(", "returnsuper.keyPressed(keyCode,scanCode,modifiers);");
		require(keys.indexOf("keySlotAction(keyCode,scanCode)") >= 0
				&& keys.indexOf("keySlotAction(keyCode,scanCode)") < keys.indexOf("ScrollGrip.keyPressed(keyCode,keybindGrip,sidebarGrip)"),
				"a key over a hotbar slot still binds to it before it can page a list");
		require(controls.contains("ScrollGrip.clicked(mouseX,mouseY,button,sidebarGrip,keybindGrip)")
				&& controls.contains("ScrollGrip.dragged(mouseY,button,sidebarGrip,keybindGrip)")
				&& controls.contains("ScrollGrip.released(button,sidebarGrip,keybindGrip)"), "the controls page hands the mouse to its bars");

		String skins = compact(source("client/standskin/StandSkinsScreen.java"));
		require(skins.contains("grip.bar(x+WINDOW_INSIDE_WIDTH+5,y,PaperKit.SCROLL_BAR_WIDTH,insideHeight)"),
				"the Stand skins grid draws the paper bar");

		String info = compact(source("powersystem/standpower/client_screens/StandInfoScreen.java"));
		require(info.contains("privatestaticfinalintDESCRIPTION_TOP=160;") && info.contains("privatestaticfinalintDESCRIPTION_HEIGHT=61;")
				&& info.contains("description.draw(description.xOffset,description.yOffset,guiGraphics,minecraft.font,0xFF000000,false);")
				&& info.contains("descriptionGrip.mouseClicked(mouseX,mouseY,button)") && !info.contains("intlineY=y+220"),
				"a Stand's description stays in its box and scrolls there");
		require(info.indexOf("description.setText(lines);") < info.indexOf("description.yOffset=Math.max(1,DESCRIPTION_HEIGHT-1-"),
				"a short description sits on the box's floor without turning into a scroll");

		String skills = compact(source("powersystem/playerpower/client_screens/PlayerPowerSkillsScreen.java"));
		require(skills.contains("paper_style/empty3.png") && skills.contains("extendsPaperKit.PaperListBase<SkillList.Row>")
				&& !skills.contains("PAPER_COLOR") && !skills.contains("drawBorder("),
				"the player power skills page is the paper's list, not painted panels");
		String vampire = compact(source("impl/powers/vampirism/client/VampirismStatsScreen.java"));
		require(vampire.contains("paper_style/empty3.png")
				&& vampire.contains("Bars.renderHorizontalBar(gui.pose(),windowX+CLASSIC_BAR_X,barY,bloodRatio,Bars.BAR_HORIZONTAL_FILL,VampirismPowerType.COLOR,1.0F);")
				&& !vampire.contains("BLOOD_BAR_FILL"), "the blood is the HUD's own bar on paper");
		String poses = compact(source("mechanics/jojopose/client/JojoPoseScreen.java"));
		require(poses.contains("grip.bar(barX,top,BAR_WIDTH,rowsShown*cell-GAP)")
				&& poses.contains("grip.renderHamon(guiGraphics,theme);")
				&& poses.contains("returngrip.pageKey(keyCode,true)||super.keyPressed(keyCode,scanCode,modifiers);")
				&& poses.contains("columns=Mth.clamp((inside.width()-2*GAP-BAR_WIDTH-4)/cell,"),
				"the pose grid has the Hamon window's scroll bar beside it, and the paging keys");
		require(poses.contains("privatefinalHamonThemetheme=HamonThemes.neutral();")
				&& poses.contains("HamonWindow.inside(guiGraphics,theme,window.inside());HamonWindow.frame(guiGraphics,theme,window);")
				&& poses.contains("window=HamonLayout.window(width,height);") && !poses.contains("PaperKit"),
				"the pose list is not in the Hamon window's neutral 1.16 look");
		String map = compact(source("mechanics/explorer_map_creation/client/ExplorerMapScreen.java"));
		require(map.contains("grip.bar(leftPos+BAR_X,topPos+15,BAR_WIDTH,ICON_ROWS_SHOWN*ICON)")
				&& map.contains("graphics.blitSprite(SCROLLER,leftPos+BAR_X,grip.thumbY(),BAR_WIDTH,grip.thumb());")
				&& map.contains("if(choosing&&grip.pageKey(keyCode,true)){returntrue;}") && map.contains("grip.bar(0,0,0,0);"),
				"the map icon picker has the vanilla scroller, only while it is open");
		String techniques = compact(source("impl/powers/hamon/client/HamonSkillsScreen.java"));
		require(techniques.contains("renderTechniqueCardFrame(gui,x,cardY,x+LIST_WIDTH-2,cardY+card.height-1,selected,card==hoveredCard);")
				&& techniques.contains("privatestaticfinalintCARD_FRAME_U=54;") && !techniques.contains("SELECTED_COLOR"),
				"a technique card is the Hamon window's own sunken frame");
	}

	private static void verifySettingsListsWiring() {
		String rows = compact(source("config/client/screen/ConfigRowList.java"));
		require(rows.contains("SearchQueryquery=SearchQuery.parse(search);") && rows.contains("Set<String>folds=searching?newHashSet<>():collapsed;"),
				"the settings search opens every fold it finds rows in, and keeps the folds");
		require(rows.contains("returnquery.matches(List.of(PaperUi.label(entry).getString(),entry.key()),modTexts);"),
				"a setting is found by its name, its key or its mod");
		String screen = compact(source("config/client/screen/ModConfigScreen.java"));
		require(screen.contains("addSearchToolbar(x,listY);") && screen.contains("PAGE_SEARCH.getOrDefault(page,\"\")"),
				"the Client and Gameplay pages have their own search");
		require(compact(source("config/editor/client/ConfigWidgetRules.java")).contains("SearchQuerysearch=SearchQuery.parse(query);"),
				"the Stands page's search is the shared one");
		require(compact(source("config/editor/client/ConfigEditSession.java")).contains("entry.listChoices(),entry.listMarks());"),
				"an accepted value keeps its list's marks");
		require(compact(source("JojoModConfig.java")).contains(
				"rotp.core.config.editor.ConfigChoices.register(bannedStandsSpec,rotp.core.config.editor.ConfigChoices.stands());"),
				"the Stands kept out of the pool are the game's Stands to tick");
		String controls = compact(source("config/client/screen/ConfigControls.java"));
		require(controls.contains("if(ConfigWidgetRules.isChecklist(entry)&&entry.listMarks()!=null){")
				&& controls.contains("ConfigChecklistScreen.markSummary(entry.listMarks(),"), "a marked list's row counts each prefix");
		String checklist = compact(source("config/client/screen/PaperChecklist.java"));
		require(checklist.contains("PaperUi.tickBox(") && !checklist.contains("ACCENT"), "a tick box is the paper's, never the purple fill");
		String marked = compact(source("config/client/screen/PaperMarkedList.java"));
		require(marked.contains("PaperUi.Press.SUNKEN") && marked.contains("PaperUi.Press.OUTLINE") && marked.contains("PaperUi.slotFrame("),
				"a marked row has its slot frame and its sunken or outlined choices");
	}

	// R773 item 6: the controls editor's own lines in Traditional and Simplified Chinese, the same as English has
	private static void verifyControlSchemeLang() {
		java.util.Map<String, String> en = lang("en_us");
		for (String locale : new String[] {"zh_tw", "zh_cn"}) {
			java.util.Map<String, String> other = lang(locale);
			int seen = 0;
			for (var entry : en.entrySet()) {
				String key = entry.getKey();
				if (!key.startsWith("jojo.screen.edit_hud_layout.") && !key.startsWith("jojo.keybind_mode.")) {
					continue;
				}
				seen++;
				String text = other.get(key);
				require(text != null && !text.isBlank() && !text.equals(entry.getValue()), locale + " lacks its own " + key);
				require(text.split("%s", -1).length == entry.getValue().split("%s", -1).length, locale + " " + key + " keeps the %s");
			}
			require(seen >= 22, "the controls editor has its lines: " + seen);
		}
		require("搜尋……".equals(lang("zh_tw").get("jojo_ripples.config.screen.search.hint"))
				&& "搜索……".equals(lang("zh_cn").get("jojo_ripples.config.screen.search.hint"))
				&& "Search...".equals(en.get("jojo_ripples.config.screen.search.hint"))
				&& lang("zh_tw").get("jojo_ripples.config.screen.search.mod_hint").startsWith("mod:")
				&& lang("zh_cn").get("jojo_ripples.config.screen.search.mod_hint").startsWith("mod:")
				&& en.get("jojo_ripples.config.screen.search.mod_hint").startsWith("mod:")
				&& en.get("jojo_ripples.config.screen.search.mod_hint").length() < 40,
				"the search hint is short and names the mod: filter");
	}

	private static java.util.Map<String, String> lang(String locale) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/resources/assets/jojo_ripples/lang/" + locale + ".json");
		try {
			var json = com.google.gson.JsonParser.parseString(Files.readString(path)).getAsJsonObject();
			java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
			json.entrySet().forEach(entry -> map.put(entry.getKey(), entry.getValue().getAsString()));
			return map;
		}
		catch (IOException e) {
			throw new IllegalStateException("ListPagingSmokeTest: cannot read " + path, e);
		}
	}

	private static void verifyGripOnScrolling() {
		Scrolling scrolling = new Scrolling(100, 400);
		ScrollGrip grip = new ScrollGrip(scrolling, 12).bar(10, 20, 2, 100).area(0, 20, 10, 120);
		require(grip.scrolls() && grip.thumb() == 25 && grip.thumbY() == 20, "a grip reads its Scrolling: thumb 25 at the top");
		require(grip.mouseClicked(11, 110, 0) && scrolling.scrollOffset == -100, "a click under the thumb turns a page: " + scrolling.scrollOffset);
		require(grip.mouseClicked(11, 21, 0) && scrolling.scrollOffset == 0, "a click above it turns one back: " + scrolling.scrollOffset);
		require(grip.mouseClicked(8, 25, 0) && grip.held(), "a click two pixels beside the thin bar takes the thumb");
		require(grip.mouseDragged(55, 0) && scrolling.scrollOffset == -120 && grip.thumbY() == 50,
				"the dragged thumb follows the mouse, 30 of 75 pixels is 120 of 300: " + scrolling.scrollOffset);
		require(grip.mouseReleased(0) && !grip.held() && !grip.mouseDragged(90, 0), "a released thumb no longer follows");
		require(!grip.mouseClicked(50, 60, 0) && !grip.mouseClicked(11, 60, 1), "a click off the bar or with another button is not the bar's");
		require(grip.pageKey(ScrollPaging.KEY_END, true) && scrolling.scrollOffset == -300, "End goes to the end");
		require(grip.pageKey(ScrollPaging.KEY_PAGE_UP, true) && scrolling.scrollOffset == -200, "Page Up turns a page back");
		require(!grip.pageKey(65, true), "another key is not the bar's");
		require(grip.over(5, 50) && !grip.over(50, 50), "the keys reach the bar while the mouse is over its content");

		Scrolling fits = new Scrolling(100, 80);
		ScrollGrip still = new ScrollGrip(fits, 12).bar(10, 20, 2, 100);
		require(!still.scrolls() && !still.mouseClicked(11, 60, 0) && !still.pageKey(ScrollPaging.KEY_END, true),
				"a list that fits takes no clicks nor keys");
		require(!new ScrollGrip(scrolling, 12).bar(0, 0, 0, 0).scrolls(), "a bar not placed this frame takes nothing");
	}

	private static void verifyGripWiring() {
		String skills = compact(source("powersystem/standpower/client_screens/StandSkillsScreen.java"));
		require(skills.contains("skillListGrip.bar(skillListX-8,skillListY+1,(int)SCROLL_BAR.width,skillListScrolling.uiHeight)"),
				"the Stand skills list's grip sits on the bar it draws");
		require(skills.contains("ScrollGrip.clicked(mouseX,mouseY,button,skillListGrip,descriptionGrip,controlsGrip)")
				&& skills.contains("ScrollGrip.dragged(mouseY,button,skillListGrip,descriptionGrip,controlsGrip)")
				&& skills.contains("ScrollGrip.released(button,skillListGrip,descriptionGrip,controlsGrip)")
				&& skills.contains("ScrollGrip.keyPressed(keyCode,skillListGrip,descriptionGrip,controlsGrip)"),
				"the Stand skills page hands the mouse and the keys to its three bars");
		require(skills.contains(".bar(text.x+text.width-3,text.y,1,text.height)"), "a text box's grip sits on its small bar");

		for (String page : new String[] {"HamonStatsScreen", "HamonIntroScreen"}) {
			String hamon = compact(source("impl/powers/hamon/client/" + page + ".java"));
			require(hamon.contains("grip.bar(barX,top,2,CONTENT_HEIGHT)") && hamon.contains("grip.mouseClicked(mouseX,mouseY,button)")
					&& hamon.contains("grip.mouseDragged(mouseY,button)") && hamon.contains("grip.mouseReleased(button)")
					&& hamon.contains("ScrollGrip.keyPressed(keyCode,grip)"), page + " hands the mouse and the keys to its bar");
		}
		String techniques = compact(source("impl/powers/hamon/client/HamonSkillsScreen.java"));
		require(techniques.contains("listGrip.bar(x+LIST_X+LIST_WIDTH+1,y+LIST_Y,2,LIST_HEIGHT)")
				&& techniques.contains(".renderThin(gui,BAR_TRACK_COLOR,DIM_TEXT_COLOR);"), "the technique list draws its bar");
		require(techniques.contains("listGrip.bar(0,0,0,0);detailGrip.bar(0,0,0,0);"), "a Hamon bar not drawn takes no clicks");
		require(techniques.contains("ScrollGrip.clicked(mouseX,mouseY,button,listGrip,detailGrip)")
				&& techniques.indexOf("ScrollGrip.clicked(mouseX,mouseY,button,listGrip,detailGrip)")
						< techniques.indexOf("HamonDatadata=currentHamonData();booleantechniqueLocked"),
				"a click on a Hamon bar is the bar's before it can clear the selection");
	}

	private static void verifyThumb() {
		require(ScrollPaging.thumb(100, 100, 400, 18) == 25, "the thumb is the share in sight: 100 of 400 on 100 is 25");
		require(ScrollPaging.thumb(100, 100, 4000, 18) == 18, "a long list keeps the thumb at least 18 tall");
		require(ScrollPaging.thumb(100, 100, 80, 18) == 100, "a list that fits fills the track");
		require(ScrollPaging.thumb(10, 100, 4000, 18) == 10, "the thumb never outgrows a short track");
		require(ScrollPaging.thumbTop(100, 25, 0, 300) == 0 && ScrollPaging.thumbTop(100, 25, 300, 300) == 75
				&& ScrollPaging.thumbTop(100, 25, 150, 300) == 37, "the thumb runs from the top to the track's end with the scroll");
		require(ScrollPaging.thumbTop(100, 25, 500, 300) == 75 && ScrollPaging.thumbTop(100, 25, 10, 0) == 0,
				"the thumb stays on its track");
	}

	private static void verifyKeys() {
		double page = ScrollPaging.page(100);
		require(page == 100, "a page is what is in sight, the list's height, whatever its rows: " + page);
		require(ScrollPaging.page(0) == 1, "a list with no height still moves");
		require(ScrollPaging.keyTarget(ScrollPaging.KEY_PAGE_DOWN, 10, 300, page, true) == 110, "Page Down turns a page");
		require(ScrollPaging.keyTarget(ScrollPaging.KEY_PAGE_UP, 50, 300, page, true) == 0, "Page Up stops at the top");
		require(ScrollPaging.keyTarget(ScrollPaging.KEY_PAGE_DOWN, 280, 300, page, true) == 300, "Page Down stops at the end");
		require(ScrollPaging.keyTarget(ScrollPaging.KEY_HOME, 150, 300, page, true) == 0
				&& ScrollPaging.keyTarget(ScrollPaging.KEY_END, 150, 300, page, true) == 300, "Home and End go to either end");
		require(Double.isNaN(ScrollPaging.keyTarget(ScrollPaging.KEY_HOME, 150, 300, page, false))
				&& Double.isNaN(ScrollPaging.keyTarget(ScrollPaging.KEY_END, 150, 300, page, false)),
				"Home and End are left to a text field that has the keys");
		require(ScrollPaging.keyTarget(ScrollPaging.KEY_PAGE_DOWN, 10, 300, page, false) == 110, "Page Down works while typing");
		require(Double.isNaN(ScrollPaging.keyTarget(65, 10, 300, page, true)), "another key does not scroll");
		require(ScrollPaging.isPagingKey(266) && ScrollPaging.isPagingKey(267) && ScrollPaging.isPagingKey(268)
				&& ScrollPaging.isPagingKey(269) && !ScrollPaging.isPagingKey(264) && !ScrollPaging.isPagingKey(265),
				"the paging keys are GLFW's Page Up, Page Down, Home and End, not the arrows");
	}

	private static void verifyTrackAndDrag() {
		require(ScrollPaging.trackClick(5, 40, 20, 100, 300, 78) == 22, "a click above the thumb turns a page up");
		require(ScrollPaging.trackClick(90, 40, 20, 100, 300, 78) == 178, "a click below the thumb turns a page down");
		require(Double.isNaN(ScrollPaging.trackClick(45, 40, 20, 100, 300, 78)), "a click on the thumb takes it");
		require(ScrollPaging.trackClick(60, 40, 20, 280, 300, 78) == 300, "a page down stops at the end");
		require(ScrollPaging.drag(0, 40, 100, 20, 300) == 150, "the thumb follows the mouse: 40 of 80 pixels is half of 300");
		require(ScrollPaging.drag(100, -500, 100, 20, 300) == 0 && ScrollPaging.drag(100, 500, 100, 20, 300) == 300,
				"a drag stops at either end");
		require(ScrollPaging.drag(5, 10, 20, 20, 300) == 5, "a thumb that fills its track does not move");
	}

	private static void verifyPaperListWiring() {
		String list = compact(source("config/client/screen/PaperList.java"));
		require(list.contains("ScrollPaging.trackClick(mouseY-getY(),thumbTop(thumb),thumb,settledAmount(),getMaxScroll(),page())"),
				"a click on the paper bar turns a page");
		require(list.contains("ScrollPaging.drag(thumbStartAmount,mouseY-thumbStartY,height,thumbSize(),getMaxScroll())"),
				"the paper bar's thumb follows the mouse with the thumb it draws");
		require(list.contains("ScrollPaging.keyTarget(key,settledAmount(),getMaxScroll(),page(),homeAndEnd)")
				&& list.contains("returnpageKey(keyCode,null)||super.keyPressed(keyCode,scanCode,modifiers);"),
				"a focused paper list takes the paging keys");
		require(list.contains("booleanhomeAndEnd=!(screenFocusinstanceofEditBox)&&!typingInRow();"),
				"Home and End stay with a text field");
		String decorations = between(list, "protectedvoidrenderDecorations(", "}}");
		require(decorations.contains("intthumb=thumbSize();")
				&& decorations.contains("PaperUi.scrollBar(graphics,getScrollbarPosition(),getY(),height,getY()+thumbTop(thumb),thumb,"),
				"the paper strip is drawn where the clicks and the drag expect it");
		require(decorations.contains("PaperUi.scrollShadows(graphics,getX(),getY(),getRight(),getBottom(),getScrollAmount()>0.5,"
				+ "maxScroll>0&&getScrollAmount()<maxScroll-0.5);") && !decorations.contains("fillGradient"),
				"the paper's own shade marks an edge with more beyond it");
		require(list.contains("privatedoublepage(){returnScrollPaging.page(height);}")
				&& list.contains("publicvoidpageBy(intpages){glideTo(settledAmount()+pages*page());}")
				&& list.contains("publicvoidscrollToEnd(booleanend){glideTo(end?getMaxScroll():0);}"),
				"a page is the list's height, and a screen can turn pages or go to either end");
		String paper = compact(source("config/client/screen/PaperUi.java"));
		require(paper.contains("graphics.blit(SKILLS_PAGE,x,thumbY,243,58,SCROLL_BAR_WIDTH,2);")
				&& paper.contains("graphics.blit(SKILLS_PAGE,x,thumbY+2+middle,243,218,SCROLL_BAR_WIDTH,2);"),
				"the thumb is the Stand skills page's paper strip, caps and all");
		require(paper.contains("bottom-SHADOW_HEIGHT,width,SHADOW_HEIGHT,0,0,230,SHADOW_HEIGHT,256,256);")
				&& !paper.contains("-SHADOW_HEIGHT,256,256);"), "the bottom shade is the second strip as it is, darkest at the bottom");
		require(compact(source("config/client/screen/ModConfigScreen.java")).contains("if(list!=null&&list.pageKey(keyCode,getFocused())){returntrue;}"),
				"the settings screen pages its list from the search field too");
		require(compact(source("config/client/screen/PaperDialog.java")).contains("if(list!=null&&list.pageKey(keyCode,getFocused())){returntrue;}"),
				"a settings card pages its list wherever the focus is");
		require(compact(source("config/client/screen/ConfigListEditScreen.java")).contains("protected@NullablePaperList<?>pagedList(){returnlist;}"),
				"ConfigListEditScreen hands its list to the paging keys");
		require(compact(source("config/client/screen/ConfigChecklistScreen.java")).contains("protected@NullablePaperList<?>pagedList(){returnmarked!=null?marked:ticks;}"),
				"ConfigChecklistScreen hands its tick or mark list to the paging keys");
		require(compact(source("config/client/screen/ConfigDiffScreen.java")).contains("protected@NullablePaperList<?>pagedList(){returndiffList;}"),
				"ConfigDiffScreen hands its list to the paging keys");
	}

	static String between(String text, String from, String to) {
		int start = text.indexOf(from);
		int end = start >= 0 ? text.indexOf(to, start + from.length()) : -1;
		require(start >= 0 && end > start, "cannot find " + from + " .. " + to);
		return text.substring(start, end);
	}

	// a protected static final int of a compacted source
	static int constant(String compacted, String name) {
		String head = "protectedstaticfinalint" + name + "=";
		int at = compacted.indexOf(head);
		require(at >= 0, "no constant " + name);
		return Integer.parseInt(compacted.substring(at + head.length(), compacted.indexOf(';', at)));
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
			throw new IllegalStateException("ListPagingSmokeTest: cannot read " + path, e);
		}
	}

	static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("ListPagingSmokeTest: " + message);
		}
	}
}
