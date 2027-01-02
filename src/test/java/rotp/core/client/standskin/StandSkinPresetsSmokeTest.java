package rotp.core.client.standskin;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandSkinPresets;
import rotp.core.config.editor.client.ClassicConfigLayout;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The skins picked ahead for Stands (client_settings.json "standSkinPresets"): they survive a save and a reload, Stands of
 * mods not loaded keep theirs, a broken entry is dropped alone, the default skin is no pick; a Stand gained with no skin
 * chosen puts on its pick when the pick is loaded, and the Stand a player already has when joining is not a gain. The
 * skins tab opens with no Stand to browse every Stand's skins, beside a window that fits every screen, and so do the
 * settings in both looks.
 */
public final class StandSkinPresetsSmokeTest {
	private static final ResourceLocation STAR_PLATINUM = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
	private static final ResourceLocation STAR_PLATINUM_PART_4 = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum_part4");
	private static final ResourceLocation THE_WORLD = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "the_world");
	private static final ResourceLocation THE_WORLD_GOLD = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "the_world_gold");
	private static int checks;

	private StandSkinPresetsSmokeTest() {}

	public static void main(String[] args) throws Exception {
		try {
			roundTripKeepsPicks();
			aFileWithoutPicksLoadsNone();
			choosingSavesAndTheDefaultIsNoPick();
			brokenEntriesDropAlone();
			brokenShapesKeepTheRestOfTheFile();
			aNewerVersionIsKept();
		}
		finally {
			resetInstance();
		}
		aGainedStandPutsOnItsLoadedPick();
		theStandAPlayerJoinsWithIsNoGain();
		theHiddenSearchFiltersNothing();
		theWatcherAsksForTheLoadedPickOfAGain();
		theBrowsingFitsEveryScreen();
		theSkinsTabBrowsesWithNoStand();
		aPickIsMadeWithoutTheStand();
		theSettingsLeadToTheBrowsing();
		theNewWordsHaveTheirEnglish();
		System.out.println("Stand skin presets smoke test passed (" + checks + " checks).");
	}

	private static Map<String, String> picks() {
		return ClientModSettings.getSettingsReadOnly().standSkinPresets.skins;
	}

	private static void roundTripKeepsPicks() throws Exception {
		withSettingsFile("""
				{"standTransparency":30,"standSkinPresets":{"version":1,"skins":{
				"jojo_ripples:star_platinum":"jojo_ripples:star_platinum_part4","rotp_gone:stand":"rotp_gone:stand_red"}}}
				""", file -> {
			ClientModSettings.init(file.toFile());
			Map<String, String> expected = Map.of("jojo_ripples:star_platinum", "jojo_ripples:star_platinum_part4",
					"rotp_gone:stand", "rotp_gone:stand_red");
			check(picks().equals(expected), "loaded " + picks());
			check(StandSkinPresets.of(STAR_PLATINUM).equals(Optional.of(STAR_PLATINUM_PART_4)), "a Stand's pick reads back");
			check(StandSkinPresets.of(THE_WORLD).isEmpty(), "a Stand with no pick has none");
			ClientModSettings.getInstance().save();
			JsonObject saved = savedPresets(file);
			check(saved.get("version").getAsInt() == StandSkinPresets.VERSION, "saved version");
			check(saved.getAsJsonObject("skins").get("rotp_gone:stand").getAsString().equals("rotp_gone:stand_red"),
					"a Stand of a mod not loaded is saved again");
			resetInstance();
			ClientModSettings.init(file.toFile());
			check(picks().equals(expected), "reloaded " + picks());
			check(ClientModSettings.getSettingsReadOnly().standTransparency == 30, "the rest of the file is kept");
		});
	}

	private static void aFileWithoutPicksLoadsNone() throws Exception {
		withSettingsFile("{\"standTransparency\":30}", file -> {
			ClientModSettings.init(file.toFile());
			check(picks().isEmpty(), "an older file has no picks");
			ClientModSettings.getInstance().save();
			check(savedPresets(file).getAsJsonObject("skins").size() == 0, "saved as no picks");
		});
	}

	private static void choosingSavesAndTheDefaultIsNoPick() throws Exception {
		withSettingsFile("{}", file -> {
			ClientModSettings.init(file.toFile());
			StandSkinPresets.choose(STAR_PLATINUM, Optional.of(STAR_PLATINUM_PART_4));
			StandSkinPresets.choose(THE_WORLD, Optional.of(THE_WORLD_GOLD));
			check(savedPresets(file).getAsJsonObject("skins").keySet().equals(Set.of("jojo_ripples:star_platinum", "jojo_ripples:the_world")),
					"a pick is saved at once");
			StandSkinPresets.choose(THE_WORLD, Optional.of(THE_WORLD));
			check(StandSkinPresets.of(THE_WORLD).isEmpty(), "the default skin takes the pick back");
			StandSkinPresets.choose(STAR_PLATINUM, Optional.empty());
			check(picks().isEmpty(), "none takes the pick back");
			check(savedPresets(file).getAsJsonObject("skins").size() == 0, "and is saved");
			ClientModSettings.edit(settings -> settings.standSkinPresets.skins.put("jojo_ripples:the_world", "jojo_ripples:the_world"), false);
			check(picks().isEmpty(), "an edit naming the default skin is no pick");
		});
	}

	private static void brokenEntriesDropAlone() throws Exception {
		withSettingsFile("""
				{"standTransparency":30,"standSkinPresets":{"skins":{
				"a:number":5,"a:list":["a:x"],"a:object":{"skin":"a:x"},"a:null":null,
				"Bad Key":"a:x","a:bad_value":"Not Valid","a:same":"a:same","a:kept":"a:kept_red"}}}
				""", file -> {
			ClientModSettings.init(file.toFile());
			check(picks().equals(Map.of("a:kept", "a:kept_red")), "only the good entry is kept: " + picks());
			check(ClientModSettings.getSettingsReadOnly().standTransparency == 30, "the rest of the file is kept");
			ClientModSettings.getInstance().save();
			check(savedPresets(file).getAsJsonObject("skins").keySet().equals(Set.of("a:kept")), "and saved so");
		});
	}

	private static void brokenShapesKeepTheRestOfTheFile() throws Exception {
		for (String presets : new String[] {"5", "\"x\"", "[]", "{\"skins\":[1,2]}", "{\"skins\":7}",
				"{\"version\":\"x\",\"skins\":{\"a:b\":\"a:c\"}}", "{\"version\":2.5,\"skins\":{\"a:b\":\"a:c\"}}"}) {
			withSettingsFile("{\"standTransparency\":30,\"standSkinPresets\":" + presets + "}", file -> {
				ClientModSettings.init(file.toFile());
				check(ClientModSettings.getSettingsReadOnly().standTransparency == 30, "presets " + presets + " keep the rest of the file");
				check(ClientModSettings.getSettingsReadOnly().standSkinPresets.version == StandSkinPresets.VERSION,
						"presets " + presets + " read as version 1");
				check(!presets.contains("a:b") || picks().equals(Map.of("a:b", "a:c")), "a bad version keeps the picks");
			});
		}
	}

	private static void aNewerVersionIsKept() throws Exception {
		withSettingsFile("{\"standSkinPresets\":{\"version\":3,\"skins\":{\"a:b\":\"a:c\"},\"later\":true}}", file -> {
			ClientModSettings.init(file.toFile());
			check(ClientModSettings.getSettingsReadOnly().standSkinPresets.version == 3, "a newer version is kept");
			ClientModSettings.getInstance().save();
			check(savedPresets(file).get("version").getAsInt() == 3 && picks().equals(Map.of("a:b", "a:c")), "and saved with its picks");
		});
	}

	private static void aGainedStandPutsOnItsLoadedPick() {
		Optional<ResourceLocation> pick = Optional.of(STAR_PLATINUM_PART_4);
		check(StandSkinPresetRules.skinToPutOn(pick, STAR_PLATINUM, Optional.empty(), STAR_PLATINUM_PART_4::equals).equals(pick),
				"a gained Stand with no skin chosen puts on its loaded pick");
		check(StandSkinPresetRules.skinToPutOn(Optional.empty(), STAR_PLATINUM, Optional.empty(), skin -> true).isEmpty(),
				"no pick: the mod's default stays");
		check(StandSkinPresetRules.skinToPutOn(pick, STAR_PLATINUM, Optional.empty(), skin -> false).isEmpty(),
				"a pick whose skin is not loaded: the mod's default stays");
		check(StandSkinPresetRules.skinToPutOn(pick, STAR_PLATINUM, Optional.of(ResourceLocation.fromNamespaceAndPath("a", "worn")),
				skin -> true).isEmpty(), "a Stand that comes with a skin chosen keeps it");
		check(StandSkinPresetRules.skinToPutOn(Optional.of(STAR_PLATINUM), STAR_PLATINUM, Optional.empty(), skin -> true).isEmpty(),
				"the default skin is never asked for");
	}

	private static void theStandAPlayerJoinsWithIsNoGain() {
		StandSkinPresetRules.GainWatch watch = new StandSkinPresetRules.GainWatch();
		Object joined = new Object();
		check(watch.tick(joined, null) == null, "a new player");
		for (int tick = 1; tick <= StandSkinPresetRules.SETTLE_TICKS; tick++) {
			check(watch.tick(joined, tick < 40 ? null : STAR_PLATINUM) == null, "the Stand sent on joining (tick " + tick + ") is no gain");
		}
		check(watch.tick(joined, null) == null, "a Stand lost is no gain");
		check(watch.tick(joined, null) == null, "nothing");
		check(STAR_PLATINUM.equals(watch.tick(joined, STAR_PLATINUM)), "a Stand gained after that is named once");
		check(watch.tick(joined, STAR_PLATINUM) == null, "and not again");
		check(THE_WORLD.equals(watch.tick(joined, THE_WORLD)), "a Stand that turns into another is a gain of the other");

		Object respawned = new Object();
		check(watch.tick(respawned, THE_WORLD) == null, "the Stand of a respawned player is no gain");
		for (int tick = 1; tick <= StandSkinPresetRules.SETTLE_TICKS; tick++) {
			check(watch.tick(respawned, tick % 2 == 0 ? THE_WORLD : null) == null, "nor while it settles");
		}
		check(watch.tick(respawned, THE_WORLD) == null, "a Stand kept is no gain");

		check(watch.tick(null, null) == null, "no player");
		check(watch.tick(respawned, STAR_PLATINUM) == null, "the same player object after none starts to settle again");

		// R775 UI review 3, F08: the Stand sent on joining is no gain, a Stand that turns into another while it settles is one
		Object settling = new Object();
		check(watch.tick(settling, null) == null && watch.tick(settling, null) == null, "a new player with no Stand yet");
		check(watch.tick(settling, STAR_PLATINUM) == null, "the Stand sent on joining is no gain");
		check(THE_WORLD.equals(watch.tick(settling, THE_WORLD)), "a Stand that turns into another while it settles is lost");
		check(watch.tick(settling, THE_WORLD) == null && watch.tick(settling, null) == null
				&& watch.tick(settling, THE_WORLD) == null, "the same Stand shown again while it settles is a gain");
		check(watch.tick(settling, null) == null, "a Stand lost while it settles is no gain");
		check(STAR_PLATINUM.equals(watch.tick(settling, STAR_PLATINUM)), "another Stand after none while it settles is lost");
		watch.reset();
		check(watch.tick(settling, THE_WORLD) == null && watch.tick(settling, THE_WORLD) == null,
				"after a reset the Stand shown is the one the player had");
	}

	// R775 UI review 3, F09: the browse column lists every Stand while it has no room for its search, whatever was searched
	private static void theHiddenSearchFiltersNothing() {
		List<StandBrowseList.Row> all = List.of(new StandBrowseList.Row(null, Component.literal("Star Platinum"), STAR_PLATINUM.toString()),
				new StandBrowseList.Row(null, Component.literal("The World"), THE_WORLD.toString()));
		SearchQuery none = SearchQuery.parse("zzzz");
		check(StandBrowseList.shownRows(all, none, true).isEmpty(), "a search that finds nothing lists nothing");
		check(StandBrowseList.shownRows(all, none, false).equals(all), "a search hidden for want of room still filters");
		check(StandBrowseList.shownRows(all, SearchQuery.parse("world"), true).equals(List.of(all.get(1))), "the search finds by name");
		String list = compact(source("client/standskin/StandBrowseList.java"));
		check(list.contains("search.visible=names;search.active=names;if(names!=searchShown){searchShown=names;filter();}"),
				"the column does not list anew when its search shows or hides");
	}

	private static void theWatcherAsksForTheLoadedPickOfAGain() {
		String watcher = compact(source("client/standskin/StandSkinPresetWatcher.java"));
		check(watcher.contains("ResourceLocationgained=WATCH.tick(power,stand.map(StandInstance::getStandId).orElse(null));")
				&& watcher.contains("if(gained!=null){putOnPreset(gained,stand.get().getSelectedSkin());}"),
				"each tick the watch sees the player's Stand and a gain asks for its pick");
		check(watcher.contains("StandSkinPresetRules.skinToPutOn(StandSkinPresets.of(standId),standId,selectedSkin,")
				&& watcher.contains("getStandSkinsView(standId).stream().anyMatch(skin->skin.skinId.equals(skinId))")
				&& watcher.contains(".ifPresent(skin->PacketDistributor.sendToServer(newClSetStandSkinPacket(Optional.of(skin),standId)));"),
				"a gain asks the server for the pick through the skins tab's request, when the pick is one of the Stand's loaded skins");
		check(watcher.contains("publicstaticvoidonLoggingOut(ClientPlayerNetworkEvent.LoggingOutevent){WATCH.reset();}"),
				"leaving a world forgets the Stand watched");
	}

	private static void theBrowsingFitsEveryScreen() {
		for (int screenWidth = 320; screenWidth <= 3000; screenWidth++) {
			int column = StandBrowseLayout.width(screenWidth);
			int x = StandBrowseLayout.frameX(screenWidth, column);
			int frame = StandBrowseLayout.frameWidth(column);
			check(x - StandBrowseLayout.TAB_OUT >= 0 && x + frame + StandBrowseLayout.TAB_OUT <= screenWidth,
					"the column, the window and the tabs fit a screen " + screenWidth + " wide");
			check(column >= StandBrowseLayout.ICONS_WIDTH && column <= StandBrowseLayout.MAX_WIDTH,
					"the column is " + column + " wide at " + screenWidth);
			check(StandBrowseLayout.showsNames(column) == (column >= StandBrowseLayout.NAMES_WIDTH), "names where they fit");
			check(StandBrowseLayout.frameX(screenWidth, 0) == (screenWidth - StandBrowseLayout.WINDOW_WIDTH) / 2
					&& StandBrowseLayout.frameWidth(0) == StandBrowseLayout.WINDOW_WIDTH, "with no column the window stays where it was");
		}
		check(!StandBrowseLayout.showsNames(StandBrowseLayout.width(320)) && StandBrowseLayout.showsNames(StandBrowseLayout.width(427)),
				"a 4:3 screen at its largest GUI scale gets the icons, a 16:9 one the names");
		check(StandBrowseLayout.rowsTop(10, StandBrowseLayout.MAX_WIDTH) > StandBrowseLayout.rowsTop(10, StandBrowseLayout.ICONS_WIDTH),
				"the rows start under the search");
	}

	private static void theSkinsTabBrowsesWithNoStand() {
		String tabs = compact(source("client/ui/screen_jojomenu/JojoMenuTabs.java"));
		String category = tabs.substring(tabs.indexOf("publicstaticfinalTabCategoryCATEGORY_STAND="),
				tabs.indexOf("publicstaticfinalTabSTAND_INFO="));
		check(category.contains("publicbooleanisActive(){returntrue;}")
				&& category.contains("publicList<Tab>getActiveTabs(){returnhasItsPower()?super.getActiveTabs():List.of(STAND_SKINS);}"),
				"with no Stand the Stand category shows its skins tab alone");
		check(category.contains("this.icon=skin!=null?skin.getStandIcon():StandSkinsScreen.browseIcon();")
				&& category.contains("if(!hasItsPower()){returnSTAND_SKINS.getName();}"),
				"with no Stand the category has an icon and a name");
		check(tabs.contains("returnplayerStand!=null&&playerStand.hasPower()?newStandSkinsScreen(playerStand):StandSkinsScreen.browse(playerStand,tab,null);"),
				"the skins tab opens the browsing with no Stand");
		String menuKey = tabs.substring(tabs.indexOf("privatestaticTabCategorygetPowerCategoryToOpenOnMenuKey("),
				tabs.indexOf("publicstaticTabgetTabToOpen(TabCategorycategory)"));
		check(menuKey.contains("active.contains(curCategory)&&curCategory.hasItsPower()")
				&& menuKey.contains("if(active.contains(CATEGORY_STAND)&&CATEGORY_STAND.hasItsPower()){returnCATEGORY_STAND;}")
				&& menuKey.contains(".filter(category->category.powerClass!=null&&category.hasItsPower())"),
				"the menu key still opens a power the player has, the controls with none");
		check(tabs.contains("if(tab!=null&&category.getActiveTabs().contains(tab)){returntab;}"),
				"a Stand tab last open does not open again with no Stand");
		String tabCategory = compact(source("client/ui/screen_jojomenu/TabCategory.java"));
		check(tabCategory.contains("publicbooleanisActive(){if(powerClass!=null){returnhasItsPower();}")
				&& tabCategory.contains("publicbooleanhasItsPower(){returnpowerClass!=null&&JojoMenuTabs.hasPowerForMenu(powerClass,powerType);}")
				&& tabs.contains("if(power==null||!power.hasPower()){returnList.of();}")
				&& tabs.contains("returnpowersForMenu(powerClass).stream().anyMatch(power->powerType==null||power.getPowerType()==powerType.get());"),
				"a power's category is active while the player has the power");
		String screen = compact(source("client/standskin/StandSkinsScreen.java"));
		check(!screen.contains("getStandInstance().get()"), "the skins tab never asks a Stand that may be missing for its skin");
		check(screen.contains("if(!browsing&&!standCap.hasPower()){onClose();return;}"),
				"only the own Stand's page closes when the Stand is gone");
		check(screen.contains("returnbrowsing&&shownStand!=null&&shownStand!=ownStand();")
				&& screen.contains("returnstandCap!=null&&standCap.hasPower()?standCap.getPowerType():null;"),
				"with no Stand every Stand is another's");
		check(screen.contains("returnloadedPick(skin.standTypeId).equals(skin.nonDefaultId);"),
				"another Stand's ticked box is its loaded pick, the default one for none");
		check(screen.contains("booleandrawn=drawsModel(standType,()->renderStand(gui,mouseX,mouseY,ticks,isHovered,")
				&& screen.contains("booleandrawn=drawsModel(skinView.standType,()->skinView.renderStand(")
				&& screen.contains("catch(RuntimeExceptionexception){if(STANDS_FAILING_IN_UI.add(standType.getId())){"),
				"a model that fails out of a world shows its icon instead");
	}

	private static void aPickIsMadeWithoutTheStand() {
		String screen = compact(source("client/standskin/StandSkinsScreen.java"));
		check(screen.contains("if(own!=null&&own.getId().equals(skin.standTypeId)){PacketDistributor.sendToServer("
				+ "newClSetStandSkinPacket(skin.nonDefaultId,skin.standTypeId));}StandSkinPresets.choose(skin.standTypeId,skin.nonDefaultId);"),
				"a box sets the pick, and puts the skin on at once only for the player's own Stand");
		check(screen.contains("if(browsing&&view.skin.isDefault){") && screen.contains("lines.add(noneText().copy().withStyle(ChatFormatting.DARK_GRAY)"),
				"while browsing the default box says it is no pick");
	}

	private static void theSettingsLeadToTheBrowsing() {
		String tabs = compact(source("client/ui/screen_jojomenu/JojoMenuTabs.java"));
		check(tabs.contains("publicstaticfinalTabSETTINGS_STAND_SKINS=newTab(CATEGORY_SETTINGS){")
				&& tabs.contains(".withName(StandSkinsScreen.presetsTitle()).withScreen(tab->StandSkinsScreen.browse("),
				"the settings' tabs lead to the browsing");
		List<ClassicConfigLayout.Line> yourStand = ClassicConfigLayout.lines(new ClassicConfigLayout.Category("your_stand", null, List.of()),
				ClassicConfigLayout.CORE, ClassicConfigLayout.Tab.CLIENT);
		check(yourStand.size() == 1 && yourStand.getLast().kind() == ClassicConfigLayout.LineKind.STAND_SKIN_PRESETS,
				"the classic Client tab's section of the player's Stand ends with the presets");
		check(ClassicConfigLayout.lines(new ClassicConfigLayout.Category("your_stand", null, List.of()), "rotp_kc",
				ClassicConfigLayout.Tab.CLIENT).isEmpty()
				&& ClassicConfigLayout.lines(new ClassicConfigLayout.Category("hud", null, List.of()), ClassicConfigLayout.CORE,
						ClassicConfigLayout.Tab.CLIENT).stream().noneMatch(line -> line.kind() == ClassicConfigLayout.LineKind.STAND_SKIN_PRESETS),
				"nor any other section or mod");
		String classic = compact(source("config/client/screen/ClassicConfigScreen.java"));
		check(classic.contains("caseSTAND_SKIN_PRESETS->list.addEntry(newClassicWidgets.Row().add(Button.builder(StandSkinsScreen.presetsTitle(),"
				+ "button->{applyUnsavedChanges();minecraft.setScreen(StandSkinsScreen.browse("),
				"the classic button keeps the edits and opens the browsing")
		;
		check(classic.contains("JojoMenuTabs.SETTINGS_STAND_SKINS,ClassicConfigScreen.this));"), "and Escape there goes back to the settings");
		String screen = compact(source("client/standskin/StandSkinsScreen.java"));
		check(screen.contains("returnminecraft.player!=null?TabCategory.getActiveCategories():List.of(JojoMenuTabs.CATEGORY_SETTINGS);")
				&& screen.contains("elseif(lastScreen!=null){minecraft.setScreen(lastScreen);}"),
				"from the title screen's settings the browsing shows the settings' tabs alone");
	}

	// translatableWithFallback, as the settings screen's new words: each of them has its English beside its key
	private static void theNewWordsHaveTheirEnglish() {
		Set<String> keys = new TreeSet<>();
		Pattern fallback = Pattern.compile("translatableWithFallback\\(\\s*(?:StandSkinsScreen\\.)?PRESETS \\+ \"([a-z_]+)\",\\s*\"([^\"]+)\"");
		for (String file : List.of("client/standskin/StandSkinsScreen.java", "client/standskin/StandBrowseList.java")) {
			String source = source(file);
			check(!Pattern.compile("translatable\\(\\s*(?:StandSkinsScreen\\.)?PRESETS").matcher(source).find(), file + " names a new word with no English");
			Matcher matcher = fallback.matcher(source);
			while (matcher.find()) {
				keys.add(matcher.group(1));
				check(!matcher.group(2).isBlank() && !matcher.group(2).endsWith(".") && !matcher.group(2).contains("!"),
						matcher.group(1) + " has a plain English text");
			}
		}
		check(keys.equals(Set.of("none", "other_stands", "preset", "search", "title")), "the new words: " + keys);
		String list = compact(source("client/standskin/StandBrowseList.java"));
		check(list.contains("List<FormattedCharSequence>lines=CjkText.split(font,row.name(),Math.max(8,right-textLeft-2));")
				&& list.contains("if(CjkText.split(font,row.name(),textWidth).size()<=2){returnnull;}"),
				"a Stand's name wraps by the CJK line breaks, and its hover shows only a name cut short");
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("StandSkinPresetsSmokeTest: cannot read " + path, e);
		}
	}

	private static JsonObject savedPresets(Path file) throws Exception {
		JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
		check(root.has("standSkinPresets") && root.get("standSkinPresets").isJsonObject(), "saved file has a standSkinPresets object");
		return root.getAsJsonObject("standSkinPresets");
	}

	private static void withSettingsFile(String json, ThrowingPathConsumer consumer) throws Exception {
		Path dir = Files.createTempDirectory("stand_skin_presets");
		Path file = dir.resolve("client_settings.json");
		try {
			Files.writeString(file, json);
			consumer.accept(file);
		}
		finally {
			resetInstance();
			try (var files = Files.list(dir)) {
				for (Path path : files.toList()) {
					Files.deleteIfExists(path);
				}
			}
			Files.deleteIfExists(dir);
		}
	}

	private static void resetInstance() throws Exception {
		Field instance = ClientModSettings.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, null);
	}

	@FunctionalInterface
	private interface ThrowingPathConsumer {
		void accept(Path path) throws Exception;
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
