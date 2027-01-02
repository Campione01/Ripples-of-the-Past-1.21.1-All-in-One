package rotp.core.config.editor.client;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import net.minecraft.resources.ResourceLocation;
import rotp.core.config.editor.ConfigEditResult;
import rotp.core.config.editor.ConfigEditResult.Change;
import rotp.core.config.editor.ConfigEditResult.Status;
import rotp.core.config.editor.ConfigEditorPackets.Operation;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Bounds;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.ConfigEntry.Restart;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.config.editor.client.ConfigEditSession.Answer;
import rotp.core.config.editor.client.ConfigStore.Access;
import rotp.core.config.editor.client.ConfigWidgetRules.Section;
import rotp.core.config.editor.client.ConfigWidgetRules.WidgetKind;
import rotp.core.powersystem.standpower.client_screens.StandAuraPageSmokeTest;

/**
 * What the settings screen does with the server's answers, against a stand-in for the network: who may write, that a
 * preview changes nothing, that a value counts only once accepted, and that there is one request at a time.
 */
public final class ConfigScreenLogicSmokeTest {
	private static final String RANGE = "Stand settings.Time Stop.timeStopRangeChunks";
	private static final String DAMAGE = "Stand settings.Time Stop.timeStopDamageMultiplier";

	private ConfigScreenLogicSmokeTest() {}

	public static void main(String[] args) {
		aPlayerWithoutTheRightSendsNothing();
		aPreviewAsksAndChangesNothing();
		aValueCountsOnlyOnceAccepted();
		aRefusalLeavesTheOldValueAndSaysSo();
		aForbiddenReplyTurnsThePageReadOnly();
		oneRequestAtATime();
		silenceReleasesTheQueueAndAsksAgain();
		noWorldShowsTheFileReadOnly();
		aServerWithoutTheChannelSaysSo();
		theRightWidgetForEachKind();
		numbersSnapAndParseWithinTheirBounds();
		labelsLoseTheirValuePlaceholder();
		everyKnownKeyHasItsSectionAndAnUnknownOneStillShows();
		deadSwitchesAreNotShown();
		theFadeWorksWithATranslucentStandOnly();
		aPresetIsNamedCurrentOnlyByItsValues();
		anAddonGetsABlockAndNeverTheCoresRules();
		addonBlocksSortByNameAndKeepTheirGroupsInFileOrder();
		addonTitlesReadAsNames();
		hiddenAddonValuesAreNotShownNorResetByResetAll();
		aStandsRowsAndItsAddonsGoToTheStandsPageOnly();
		aStandsBlockHasItsGroupsAndItsAddonsSettings();
		aStandsShareSlidesInFivesWithItsSign();
		resetAllResetsOnlyItsOwnPage();
		everyRowHasOneOwner();
		theInterplaySwitchesAreSplitNotCopied();
		spinsRowsGoToSpinAndTheirOwnStands();
		theGratefulDeadAndNextAlbumRowsFindTheirOwners();
		theCoresStandRulesJoinTheirStands();
		resetAllLeavesAnotherPagesRowsOfASharedGroup();
		aStandCardsClientRowsAreTheClientsToEdit();
		theScreenGivesTheStandsPageBothStores();
		aResetAllResetsOnlyTheRowsItListed();
		aCardsResetStopsWhereTheClientsFileFails();
		closingWaitsForTheServersLastAnswer();
		aListWithOfferedItemsIsAChecklistAndOneWithoutStaysAList();
		aChecklistKeepsItsOrderAndFindsByNameOrId();
		aChecklistWritesItsTicksInTheServersOrder();
		aSearchReadsNameWordsAndModWords();
		aChecklistFilterKnowsTheModWord();
		aMarkedListHoldsOnePrefixPerItem();
		aVerdictSaysWhichMarksAnItemTakes();
		aRefusedPrefixSaysWhy();
		aColorIsAnRgbNumberNamedSoAndReadsAsHex();
		theHudBarNumbersSettingReadsBackAndHasItsRow();
		theUiStyleSettingReadsBackAndHasItsRow();
		aTimeInTicksReadsAndTypesInSeconds();
		aRatePerTickReadsPerSecond();
		anAccelerationReadsPerSecondSquared();
		anAmountPerSpeedReadsPerBlockPerSecond();
		theRowsShowTheirNumbersInTheirUnit();
		aSliderStepsRoundlyInTheUnitRead();
		everySliderReachesItsDefaultInRoundSteps();
		aKeyMovesASliderOneStep();
		aTimeInSecondsReadsWithItsWord();
		aMaximumPastAHundredMillionReadsAsNoLimit();
		aNoLimitValueLeavesItsBoxEmpty();
		theClassicBoxSaysNoLimitToo();
		theKeyboardHintLeavesWithItsRow();
		aNumberPastAnySettingIsNone();
		theClassicBoxShowsAValueWithoutEditingIt();
		aSearchLeavesTheFoldsAsTheyWere();
		theHudEditorSavesOnEnterAndMovesFromWhereThingsAre();
		theAdvancedDrawersHoldTheFineTuning();
		aLongListOfAnAddonsGroupsOpensWithItsFirst();
		aSearchFindsTheHudLayoutPage();
		aSearchHereFindsTheRowsOnStandsCards();
		theStandsPageSearchFindsACardsRows();
		anAddonsOwnPageIsWhereItsSettingsAre();
		anAddonWithOnlyAPageStillHasItsPlace();
		aPageHasItsGroupOnTheCard();
		theClassicLookListsAnAddonsOwnPage();
		anAddonRegistersItsPageOnce();
		theFormerStandsPageRuleStaysForAddons();
		theClassicLookPutsEveryRowOnOneModsTab();
		theClassicGridPairsButtonsAndGivesAFieldItsOwnLine();
		aStandsClassicTabListsItsStatsInTheOfficialOrder();
		theClassicLooksEditsWaitForApply();
		theClassicTabsAreTheNewLooksPages();
		anAddonWithoutAStandShowsItsItemOrItsName();
		ConfigRowIconsSmokeTest.run();
		StandAuraPageSmokeTest.run();
		System.out.println("Config screen logic smoke test passed");
	}

	// add-ons built against the former rule call it as D4CDimensionMenuGameTests does: it stays, with its old answers
	@SuppressWarnings("deprecation")
	private static void theFormerStandsPageRuleStaysForAddons() {
		List<ConfigEntry> entries = standsAndAddons();
		java.util.Set<String> namespaces = ConfigWidgetRules.standNamespaces(entries);
		check(namespaces.equals(java.util.Set.of("rotp_kc", "rotp_echoes", "jojo_ripples")), "the Stands' namespaces: " + namespaces);
		ConfigEntry kcServer = entries.stream().filter(entry -> entry.key().equals("rotp_kc/King Crimson Time Erase Config.eraseTicks")).findFirst().orElseThrow();
		ConfigEntry kcClient = entries.stream().filter(entry -> entry.key().equals("rotp_kc/client.voice")).findFirst().orElseThrow();
		ConfigEntry bb = entries.stream().filter(entry -> entry.key().equals("rotp_bb/bottleSize")).findFirst().orElseThrow();
		ConfigEntry stand = entries.stream().filter(ConfigWidgetRules::isStand).findFirst().orElseThrow();
		check(ConfigWidgetRules.isOnStandsPage(kcServer, ConfigWidgetRules.standNamespaces(entries))
				&& ConfigWidgetRules.isOnStandsPage(stand, namespaces)
				&& !ConfigWidgetRules.isOnStandsPage(kcClient, namespaces)
				&& !ConfigWidgetRules.isOnStandsPage(bb, namespaces),
				"the former rule: a Stand's row and a server row of an add-on with Stands, nothing else");
		List<ConfigWidgetRules.StandBlock> blocks = ConfigWidgetRules.standBlocks(entries);
		check(!blocks.isEmpty() && blocks.stream().allMatch(block -> block.addon() == block.shared() && block.addonStands() == block.sharedBy()),
				"the former record's accessors answer as the new ones");
	}

	/** The official screen's model: a column of mods, and each row of both stores on one tab of one mod, once. */
	private static void theClassicLookPutsEveryRowOnOneModsTab() {
		List<ConfigEntry> server = serverWorld();
		List<ConfigEntry> client = clientWorld();
		List<String> mods = ClassicConfigLayout.mods(client, server);
		check(mods.equals(mods.stream().sorted().toList()) && mods.contains(ClassicConfigLayout.CORE)
				&& mods.containsAll(List.of("rotp_spin", "rotp_d4c", "rotp_nextalbum", "rotp_echoes", "rotp_time_stop_number")),
				"the mods column, by id: " + mods);
		Map<String, Integer> seen = new java.util.HashMap<>();
		for (String mod : mods) {
			for (ClassicConfigLayout.Tab tab : List.of(ClassicConfigLayout.Tab.CLIENT, ClassicConfigLayout.Tab.COMMON)) {
				for (ClassicConfigLayout.Category category : ClassicConfigLayout.categories(mod, tab, tab == ClassicConfigLayout.Tab.CLIENT ? client : server)) {
					for (ClassicConfigLayout.Line line : ClassicConfigLayout.lines(category, mod, tab)) {
						if (line.kind() == ClassicConfigLayout.LineKind.BUTTONS || line.kind() == ClassicConfigLayout.LineKind.FIELD) {
							line.cells().forEach(entry -> seen.merge(entry.key(), 1, Integer::sum));
						}
					}
				}
			}
			for (ResourceLocation stand : ClassicConfigLayout.stands(mod, server)) {
				ClassicConfigLayout.StandRows rows = ClassicConfigLayout.standRows(stand, server);
				rows.stats().forEach(entry -> seen.merge(entry.key(), 1, Integer::sum));
				rows.groups().forEach(group -> ClassicConfigLayout.lines(group, mod, ClassicConfigLayout.Tab.STANDS)
						.forEach(line -> line.cells().forEach(entry -> seen.merge(entry.key(), 1, Integer::sum))));
			}
		}
		List<ConfigEntry> shown = java.util.stream.Stream.concat(client.stream(), server.stream()).filter(ConfigWidgetRules::isShown).toList();
		List<String> wrong = shown.stream().filter(entry -> seen.getOrDefault(entry.key(), 0) != 1)
				.map(entry -> entry.key() + " x" + seen.getOrDefault(entry.key(), 0)).toList();
		check(wrong.isEmpty() && seen.size() == shown.size(), "every shown row on one tab of one mod, once: " + wrong + " " + seen.size() + "/" + shown.size());
		check(ClassicConfigLayout.modOf(flag("rotp_spin/compat.tusk.enabled", Side.SERVER)).equals("rotp_spin")
				&& ClassicConfigLayout.modOf(stand("rotp_t:tusk", "obtainable", Kind.BOOLEAN, new JsonPrimitive(true), null)).equals("rotp_t")
				&& ClassicConfigLayout.modOf(flag("jojo_ripples/interplay.fire_light", Side.SERVER)).equals(ClassicConfigLayout.CORE)
				&& ClassicConfigLayout.tabOf(flag("rotp_echoes/client.voice", Side.CLIENT)) == ClassicConfigLayout.Tab.CLIENT,
				"a row is its own mod's, on its own side's tab; a Stand's on the Stands tab");
		check(ClassicConfigLayout.hasTab("rotp_echoes", ClassicConfigLayout.Tab.CLIENT, client)
				&& !ClassicConfigLayout.hasTab("rotp_bb", ClassicConfigLayout.Tab.CLIENT, client)
				&& !ClassicConfigLayout.hasTab("rotp_bb", ClassicConfigLayout.Tab.STANDS, server),
				"a mod's tab is there only with its rows");
	}

	private static void theClassicGridPairsButtonsAndGivesAFieldItsOwnLine() {
		ConfigEntry first = flag("first", Side.CLIENT);
		ConfigEntry second = flag("second", Side.CLIENT);
		ConfigEntry third = flag("third", Side.CLIENT);
		ConfigEntry count = number("count", Side.CLIENT, Kind.INTEGER, null, new JsonPrimitive(3), new Bounds(0, 1000));
		ConfigEntry names = number("names", Side.CLIENT, Kind.LIST, Kind.STRING, new JsonArray(), null);
		ConfigEntry music = new ConfigEntry("resolveBgm", "", Side.CLIENT, Kind.STRING, null, new JsonPrimitive("STAND_OST"),
				new JsonPrimitive("STAND_OST"), null, null, List.of("STAND_OST", "OFF"), Restart.NONE, false, null);
		ConfigEntry last = flag("last", Side.CLIENT);
		ClassicConfigLayout.Category effects = new ClassicConfigLayout.Category("effects", null,
				List.of(first, second, third, count, names, music, last));
		List<String> lines = ClassicConfigLayout.lines(effects, ClassicConfigLayout.CORE, ClassicConfigLayout.Tab.CLIENT).stream()
				.map(line -> line.kind() + line.cells().stream().map(ConfigEntry::key).toList().toString()).toList();
		check(lines.equals(List.of("BUTTONS[first, second]", "BUTTONS[third]", "FIELD[count]", "BUTTONS[names, resolveBgm]", "RESOLVE_BGM[resolveBgm]",
				"BUTTONS[last]")), "two buttons to a line, a number on its own, the music's folder and preview under it: " + lines);
		ClassicConfigLayout.Category hud = new ClassicConfigLayout.Category("hud", null, List.of(first));
		check(ClassicConfigLayout.lines(hud, ClassicConfigLayout.CORE, ClassicConfigLayout.Tab.CLIENT).getLast().kind() == ClassicConfigLayout.LineKind.HUD_LAYOUT
				&& ClassicConfigLayout.lines(hud, "rotp_kc", ClassicConfigLayout.Tab.CLIENT).getLast().kind() == ClassicConfigLayout.LineKind.BUTTONS,
				"the core's HUD section ends with the HUD layout, an add-on's group does not");
	}

	private static void aStandsClassicTabListsItsStatsInTheOfficialOrder() {
		String kc = "rotp_kc:king_crimson";
		List<ConfigEntry> server = List.of(stand(kc, "speed", Kind.DECIMAL, new JsonPrimitive(12.0), new Bounds(0, 1000)),
				stand(kc, "obtainable", Kind.BOOLEAN, new JsonPrimitive(true), null),
				stand(kc, "randomWeight", Kind.DECIMAL, new JsonPrimitive(1.0), new Bounds(0, 1000)),
				stand(kc, "special.eraseSeconds", Kind.DECIMAL, new JsonPrimitive(5.0), new Bounds(0, 60)),
				stand(kc, "power", Kind.DECIMAL, new JsonPrimitive(16.0), new Bounds(0, 1000)),
				stand(kc, "cooldowns", Kind.INTEGER, new JsonPrimitive(100), new Bounds(0, 500)),
				stand(kc, "miningTier", Kind.STRING, new JsonPrimitive("by_strength"), null),
				stand(kc, "powerMax", Kind.DECIMAL, new JsonPrimitive(16.0), new Bounds(0, 1000)),
				stand("rotp_kc:other", "power", Kind.DECIMAL, new JsonPrimitive(1.0), new Bounds(0, 1000)));
		ClassicConfigLayout.StandRows rows = ClassicConfigLayout.standRows(id(kc), server);
		check(rows.stats().stream().map(entry -> rotp.core.config.editor.StandConfigKeys.field(entry.key())).toList().equals(List.of("power", "powerMax", "speed")),
				"the stat fields beside the hexagon, in the stats' order, the random weight not among them: " + rows.stats());
		check(rows.groups().stream().map(group -> group.group() + group.rows().stream().map(entry -> rotp.core.config.editor.StandConfigKeys.field(entry.key())).toList()).toList()
						.equals(List.of("obtaining[obtainable, randomWeight]", "shares[cooldowns]", "blocks[miningTier]", "special[special.eraseSeconds]")),
				"then the Stand's groups in the new look's order: " + rows.groups());
		check(ClassicConfigLayout.stands("rotp_kc", server).equals(List.of(id(kc), id("rotp_kc:other"))), "a mod's Stands");
		check(ClassicConfigLayout.inView(server.getFirst(), "rotp_kc", ClassicConfigLayout.Tab.STANDS, id(kc))
				&& !ClassicConfigLayout.inView(server.getLast(), "rotp_kc", ClassicConfigLayout.Tab.STANDS, id(kc))
				&& !ClassicConfigLayout.inView(server.getFirst(), "rotp_kc", ClassicConfigLayout.Tab.COMMON, null),
				"the Stands tab's reset is of the Stand shown");
	}

	/** As the official: an edit waits in hand until Apply (or leaving the tab), and Cancel drops it. */
	private static void theClassicLooksEditsWaitForApply() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, true);
		ConfigEntry range = session.entry(RANGE);
		ConfigEntry damage = session.entry(DAMAGE);
		ClassicEdits edits = new ClassicEdits();
		edits.edit(session, range, new JsonPrimitive(13));
		check(edits.shown(session, range).getAsInt() == 13 && edits.hasChanges(session) && server.sent.size() == 1,
				"an edit shows, and nothing is sent before Apply");
		edits.edit(session, range, new JsonPrimitive(12));
		check(!edits.hasChanges(session), "a value set back to the stored one is no edit");
		edits.edit(session, range, new JsonPrimitive(14));
		edits.edit(session, damage, new JsonPrimitive(0.5));
		edits.cancel();
		check(!edits.hasChanges(session) && edits.shown(session, range).getAsInt() == 12 && server.sent.size() == 1, "Cancel drops the edits");
		edits.edit(session, range, new JsonPrimitive(15));
		edits.edit(session, damage, new JsonPrimitive(0.5));
		check(edits.apply(session) == 2 && server.wasSent(RANGE) && session.pending(DAMAGE) != null && !edits.hasChanges(session),
				"Apply sends each edit: " + server.sent);
		check(edits.shown(session, range).getAsInt() == 15, "a value on its way shows as it goes");
		ConfigEditSession changed = opened(new FakeServer(), true);
		ClassicEdits backAndForth = new ClassicEdits();
		backAndForth.edit(changed, changed.entry(RANGE), new JsonPrimitive(13));
		backAndForth.edit(changed, changed.entry(RANGE), new JsonPrimitive(12));
		changed.set(RANGE, new JsonPrimitive(20));
		check(backAndForth.shown(changed, changed.entry(RANGE)).getAsInt() == 20,
				"an edit set back is gone: a change made elsewhere (a list's editor, a reset) shows");
		FakeServer otherServer = new FakeServer();
		ConfigEditSession readOnly = opened(otherServer, false);
		edits.edit(readOnly, readOnly.entry(RANGE), new JsonPrimitive(20));
		check(edits.apply(readOnly) == 0 && otherServer.sent.size() == 1, "a player who may not edit sends nothing");
	}

	private static void theClassicTabsAreTheNewLooksPages() {
		List<String> pages = java.util.Arrays.stream(rotp.core.config.client.screen.ModConfigScreen.Page.values()).map(Enum::name).toList();
		check(java.util.Arrays.stream(ClassicConfigLayout.Tab.values()).map(ClassicConfigLayout.Tab::page).toList().equals(pages)
				&& java.util.Arrays.stream(ClassicConfigLayout.Tab.values()).allMatch(tab -> ClassicConfigLayout.Tab.ofPage(tab.page()) == tab),
				"switching the look keeps the tab: " + pages);
	}

	private static void theUiStyleSettingReadsBackAndHasItsRow() {
		check(new rotp.core.config.client.ClientModSettings.Settings().uiStyle == rotp.core.config.client.UiStyle.NEW,
				"the screens use the new look by default");
		Map<String, rotp.core.config.client.UiStyle> files = Map.of("{\"uiStyle\": \"CLASSIC\"}", rotp.core.config.client.UiStyle.CLASSIC,
				"{\"uiStyle\": \"NEW\"}", rotp.core.config.client.UiStyle.NEW,
				"{\"uiStyle\": \"RETRO\"}", rotp.core.config.client.UiStyle.NEW,
				"{\"uiStyle\": 1}", rotp.core.config.client.UiStyle.NEW,
				"{\"standExpBar\": true}", rotp.core.config.client.UiStyle.NEW);
		files.forEach((json, expected) -> {
			try {
				java.nio.file.Path file = java.nio.file.Files.createTempFile("client_settings", ".json");
				try {
					java.nio.file.Files.writeString(file, json);
					rotp.core.config.client.UiStyle read = rotp.core.config.client.ClientModSettings.readDetached(file.toFile()).uiStyle;
					check(read == expected, "a file saying " + json + " reads as " + expected + ", not " + read);
				}
				finally {
					java.nio.file.Files.deleteIfExists(file);
				}
			}
			catch (java.io.IOException failed) {
				throw new AssertionError(failed);
			}
		});
		ConfigEntry row = new ConfigEntry("uiStyle", "hud", Side.CLIENT, Kind.ENUM, null, new JsonPrimitive("NEW"),
				new JsonPrimitive("NEW"), null, null, List.of("NEW", "CLASSIC"), Restart.NONE, false, null);
		check(ConfigWidgetRules.sections(Side.CLIENT, List.of(row)).stream()
						.anyMatch(section -> section.id().equals("hud") && section.entries().contains(row)),
				"the setting's row is in the HUD section");
	}

	private static void aSearchFindsTheHudLayoutPage() {
		check(ConfigWidgetRules.findsHudLayout("HUD 布局", "HUD 布局") && ConfigWidgetRules.findsHudLayout("布局", "HUD 布局")
						&& ConfigWidgetRules.findsHudLayout("hud", "HUD Layout") && ConfigWidgetRules.findsHudLayout("hud layout", "HUD 版面")
						&& ConfigWidgetRules.findsHudLayout("版面 mod:jojo", "HUD 版面"),
				"the HUD layout page is found by its title in the player's language, or by its English name");
		check(!ConfigWidgetRules.findsHudLayout("", "HUD 布局") && !ConfigWidgetRules.findsHudLayout("mod:jojo", "HUD 布局")
						&& !ConfigWidgetRules.findsHudLayout("stand", "HUD Layout") && !ConfigWidgetRules.findsHudLayout("hud mod:rotp_spin", "HUD Layout"),
				"nor by a search for something else, or for a mod alone");
		String rows = compactSource("src/main/java/rotp/core/config/client/screen/ConfigRowList.java");
		check(rows.contains("if(ConfigWidgetRules.findsHudLayout(search,hudLayout.getString())){rows.add(newLinkRow(host,hudLayout,host::openHudLayout));}"),
				"the Client and the Gameplay page show the found page as a link");
		check(compactSource("src/main/java/rotp/core/config/client/screen/ModConfigScreen.java")
						.contains("publicvoidopenHudLayout(){if(list!=null){list.sendUnsentEdits();}JojoMenuTabs.SETTINGS_HUD_LAYOUT.onTabClick(minecraft,this);}"),
				"the link opens the HUD layout page as its tab does");
	}

	private static void aSearchHereFindsTheRowsOnStandsCards() {
		StandConfigBindings.Stands stands = allStands();
		java.util.Comparator<ResourceLocation> byId = java.util.Comparator.comparing(ResourceLocation::toString);
		List<ConfigWidgetRules.CardFind> phantom = ConfigWidgetRules.cardFinds(clientWorld(), stands, byId,
				entry -> entry.key().contains("phantom"), stand -> false);
		check(phantom.size() == 1 && phantom.getFirst().standId().equals(id("rotp_zkq:killer_queen"))
						&& phantom.getFirst().entries().stream().map(ConfigEntry::key).toList().equals(List.of("phantomMomentLeadTicks")),
				"the Client page's search finds a client row on Killer Queen's card, under Killer Queen: " + phantom);
		List<String> found = ConfigWidgetRules.cardFinds(clientWorld(), stands, byId, entry -> true, stand -> false).stream()
				.flatMap(find -> find.entries().stream()).map(ConfigEntry::key).toList();
		check(!found.contains("hitStop") && !found.contains("timeStopAnimation") && found.contains("rotp_mih/Client config.skipUniverseCinematic"),
				"only rows that live on a card: the page's own are in its sections: " + found);
		List<ConfigWidgetRules.CardFind> shared = ConfigWidgetRules.cardFinds(serverWorld(), stands, byId,
				entry -> entry.key().equals("rotp_echoes/actSwitchCooldown"), stand -> false);
		check(shared.size() == 1 && shared.getFirst().standId().equals(id("rotp_echoes:echoes_act1")),
				"a row two Stands share is found once, under the first: " + shared);
		List<ConfigWidgetRules.CardFind> killerQueen = ConfigWidgetRules.cardFinds(serverWorld(), stands, byId, entry -> false,
				stand -> stand.getPath().equals("killer_queen"));
		check(killerQueen.size() == 1 && killerQueen.getFirst().entries().stream().anyMatch(entry -> entry.key().equals("@rotp_zkq:killer_queen/obtainable")),
				"a search for a Stand's name finds its rows on this page: " + killerQueen);
		check(compactSource("src/main/java/rotp/core/config/client/screen/ConfigRowList.java").contains("if(searching){addCardFinds(rows,side,query,openBlocks,views);}"),
				"the Client and the Gameplay page list what a search finds on the cards");
	}

	private static void theStandsPageSearchFindsACardsRows() {
		ConfigEntry tier = stand("rotp_kc:king_crimson", "miningTier", Kind.STRING, new JsonPrimitive("by_strength"), null);
		ConfigEntry power = stand("rotp_kc:king_crimson", "power", Kind.DECIMAL, new JsonPrimitive(16.0), new Bounds(0, 1000));
		ConfigEntry erase = addon("rotp_kc/King Crimson Time Erase Config.eraseTicks", Kind.INTEGER, new JsonPrimitive(100), new Bounds(0, 1000));
		List<ConfigWidgetRules.Group> card = List.of(new ConfigWidgetRules.Group("stats", List.of(power)),
				new ConfigWidgetRules.Group("blocks", List.of(tier)), new ConfigWidgetRules.Group("rotp_kc/King Crimson Time Erase Config", List.of(erase)));
		check(ConfigWidgetRules.foundGroups(card, true, entry -> false).equals(card), "a search that finds the Stand shows its whole card");
		List<ConfigWidgetRules.Group> rows = ConfigWidgetRules.foundGroups(card, false, entry -> entry.key().endsWith("eraseTicks"));
		check(rows.size() == 1 && rows.getFirst().path().equals("rotp_kc/King Crimson Time Erase Config") && rows.getFirst().entries().equals(List.of(erase)),
				"one that finds some of its rows shows those, in their groups: " + rows);
		check(ConfigWidgetRules.foundGroups(card, false, entry -> false).isEmpty(), "one that finds nothing of it leaves the card out");
		check(compactSource("src/main/java/rotp/core/config/client/screen/ConfigRowList.java")
						.contains("ConfigWidgetRules.foundGroups(block.groups(),standFound,rowFound)"),
				"the Stands page shows a card for the rows its search finds");
	}

	private static void anAddonsOwnPageIsWhereItsSettingsAre() {
		StandConfigBindings.Stands stands = allStands();
		check(id("rotp_ctr:catch_the_rainbow").equals(StandConfigBindings.cardOf("rotp_ctr", Side.CLIENT, stands)),
				"an add-on of one Stand has its page on that Stand's card");
		check(id("rotp_mih:made_in_heaven").equals(StandConfigBindings.cardOf("rotp_mih", Side.SERVER, stands))
						&& id("rotp_nextalbum:the_grateful_dead").equals(StandConfigBindings.cardOf("rotp_grateful_dead", Side.SERVER, stands)),
				"where a rule sends all its settings, its page goes too");
		check(StandConfigBindings.cardOf("rotp_spin", Side.SERVER, stands) == null && StandConfigBindings.cardOf("rotp_echoes", Side.CLIENT, stands) == null
						&& StandConfigBindings.cardOf("rotp_sbr_extras", Side.SERVER, stands) == null,
				"an add-on with settings of its own page, with several Stands or with none has it on the side's page");
		check(StandConfigBindings.cardOf("rotp_ctr", Side.SERVER, new StandConfigBindings.Stands(java.util.Set.of(), stands.client())) == null,
				"with no Stand listed by a server a world's page is on no card");
	}

	private static void anAddonWithOnlyAPageStillHasItsPlace() {
		List<ConfigWidgetRules.Block> blocks = ConfigWidgetRules.blocks(List.of(flag("rotp_b/x", Side.SERVER), flag("rotp_d/x", Side.SERVER)), mod -> mod);
		List<ConfigWidgetRules.Block> all = AddonPageRules.blocks(blocks, List.of("rotp_c", "rotp_b", "rotp_c"), mod -> mod);
		check(all.stream().map(ConfigWidgetRules.Block::modId).toList().equals(List.of("rotp_b", "rotp_c", "rotp_d"))
				&& all.get(0).equals(blocks.get(0)) && all.get(1).groups().isEmpty(), "one empty block for the add-on that has only a page: " + all);

		List<ConfigWidgetRules.StandBlock> cards = ConfigWidgetRules.standBlocks(serverWorld(), allStands());
		check(AddonPageRules.cards(cards, List.of(id("rotp_zkq:killer_queen"))).equals(cards), "a Stand with a card gets no second one");
		List<ConfigWidgetRules.StandBlock> title = AddonPageRules.cards(List.of(), List.of(id("rotp_wired:wired"), id("rotp_wired:wired")));
		check(title.size() == 1 && title.getFirst().standId().equals(id("rotp_wired:wired")) && title.getFirst().keys().isEmpty(),
				"on the title screen a Stand whose card has only a page still has it: " + title);
	}

	private static void aPageHasItsGroupOnTheCard() {
		ConfigEntry row = flag("rotp_x/a", Side.SERVER);
		List<ConfigWidgetRules.Group> card = List.of(new ConfigWidgetRules.Group("stats", List.of(row)), new ConfigWidgetRules.Group("interplay", List.of(row)),
				new ConfigWidgetRules.Group("rotp_x/More", List.of(row)));
		java.util.function.BiFunction<Boolean, Boolean, List<String>> groups = (client, server) ->
				AddonPageRules.cardGroups(card, client, server).stream().map(ConfigWidgetRules.Group::path).toList();
		check(groups.apply(false, false).equals(List.of("stats", "interplay", "rotp_x/More")), "no page changes no group");
		check(groups.apply(true, true).equals(List.of("client_display", "stats", "special", "interplay", "rotp_x/More")),
				"each side's group is made where the page has it: " + groups.apply(true, true));
		List<ConfigWidgetRules.Group> full = List.of(new ConfigWidgetRules.Group("client_display", List.of(row)), new ConfigWidgetRules.Group("special", List.of(row)));
		check(AddonPageRules.cardGroups(full, true, true).equals(full), "a group that is there is used");
		check(AddonPageRules.cardGroups(List.of(), false, true).getFirst().path().equals("special"), "an empty card too");
	}

	private static void theClassicLookListsAnAddonsOwnPage() {
		List<ConfigEntry> server = List.of(flag("rotp_b/x", Side.SERVER));
		check(ClassicConfigLayout.mods(List.of(), server, List.of("rotp_a", "rotp_b")).equals(List.of("rotp_a", "rotp_b")),
				"the mods column has the add-on that has only a page");
		check(ClassicConfigLayout.pageTab(Side.CLIENT) == ClassicConfigLayout.Tab.CLIENT && ClassicConfigLayout.pageTab(Side.SERVER) == ClassicConfigLayout.Tab.COMMON,
				"a page is on its side's tab");
		String screen = compactSource("src/main/java/rotp/core/config/client/screen/ClassicConfigScreen.java");
		check(screen.contains("privatevoidopenPage(AddonSettingsPages.Pagepage){applyUnsavedChanges();"), "an edit waiting for Apply is applied before a page opens");
	}

	private static void anAddonRegistersItsPageOnce() {
		ResourceLocation id = id("rotp_test_page:editor");
		net.minecraft.network.chat.Component name = net.minecraft.network.chat.Component.literal("Editor");
		rotp.core.api.client.AddonSettingsPages.register(id, Side.CLIENT, name, net.minecraft.network.chat.Component.empty(), parent -> {
			throw new IllegalStateException("a page that cannot be made");
		});
		check(rotp.core.api.client.AddonSettingsPages.pages(Side.CLIENT).stream().filter(page -> page.id().equals(id)).count() == 1
				&& rotp.core.api.client.AddonSettingsPages.pages(Side.SERVER).stream().noneMatch(page -> page.id().equals(id)), "the page is its side's only");
		boolean refused = false;
		try {
			rotp.core.api.client.AddonSettingsPages.register(id, Side.SERVER, name, name, parent -> parent);
		}
		catch (IllegalArgumentException duplicate) {
			refused = true;
		}
		check(refused, "a second page under the same id is refused");
		check(rotp.core.api.client.AddonSettingsPages.open(rotp.core.api.client.AddonSettingsPages.pages(Side.CLIENT).getFirst(), null) == null,
				"a page that fails leaves the settings open");
		String screen = compactSource("src/main/java/rotp/core/config/client/screen/ModConfigScreen.java");
		check(screen.contains("publicvoidopenPage(AddonSettingsPages.Pagepage){if(list!=null){list.sendUnsentEdits();}"
						+ "if(clientStore!=null&&readNotice(clientStore,Util.getMillis())){return;}"),
				"what is typed is sent, and a refusal told, before a page opens");
	}

	private static ConfigEntry number(String key, Side side, Kind kind, @Nullable Kind element, JsonElement value, @Nullable Bounds bounds) {
		return new ConfigEntry(key, rotp.core.config.editor.AddonConfigKeys.group(key), side, kind, element, value, value, bounds, null,
				List.of(), Restart.NONE, false, null);
	}

	private static void aTimeInTicksReadsAndTypesInSeconds() {
		ConfigEntry opener = number("Stand settings.Time Stop.tempCancelOpenerTicks", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(40),
				new Bounds(0, Integer.MAX_VALUE));
		ConfigEntry tank = number("Stand settings.standOxygenTankTicks", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(300), new Bounds(0, 72000));
		// names that do not say ticks, each kept in ticks by its add-on
		ConfigEntry voidBall = number("rotp_cream/voidBall.cooldown", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(100), new Bounds(0, 6000));
		ConfigEntry tomb = number("rotp_tomboftheboom/cooldowns.ironSandVolley", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(60), null);
		// Yellow Temperance's erosion comes back for this many ticks (ErosionService: the MobEffectInstance's duration)
		ConfigEntry erosion = number("rotp_yellowtemperance/erosion.resetDuration", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(210),
				new Bounds(1, 10000));
		ConfigEntry burning = number("rotp_yellowtemperance/erosion.fireResetDuration", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(110),
				new Bounds(1, 10000));
		for (ConfigEntry entry : List.of(opener, tank, voidBall, tomb, erosion, burning)) {
			check(ConfigUnits.of(entry) == ConfigUnits.Unit.TICKS_AS_SECONDS, entry.key() + " is a time in ticks");
		}
		check(ConfigWidgetRules.fieldNumber(erosion, Kind.INTEGER, erosion.value()).equals("10.5")
						&& ConfigWidgetRules.fieldNumber(burning, Kind.INTEGER, burning.value()).equals("5.5")
						&& new JsonPrimitive(110).equals(ConfigWidgetRules.parseNumber(burning, Kind.INTEGER, "5.5")),
				"the erosion's reset durations read in seconds: 210 is 10.5, 110 is 5.5");
		// Dark Blue Moon's times, each counted in ticks where it is read: the bind's effect, a scale's lifespan, the player
		// tick that brings scales back, the whirlpool's own tick count; the chop's delay says ticks in its name
		Map<String, Integer> darkBlueMoon = Map.of("barnacleBindDuration", 200, "scaleShotWaterLifespan", 100, "scaleShotLandLifespan", 20,
				"scaleShotRegenInterval", 100, "whirlpoolChargeTime", 200, "whirlpoolLifespan", 1000, "chopDamageDelayTicks", 10);
		darkBlueMoon.forEach((name, ticks) -> {
			ConfigEntry entry = number("darkbluemoon/darkbluemoon." + name, Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(ticks),
					new Bounds(0, 100000));
			check(ConfigUnits.of(entry) == ConfigUnits.Unit.TICKS_AS_SECONDS, entry.key() + " is a time in ticks");
			String shown = ConfigWidgetRules.fieldNumber(entry, Kind.INTEGER, entry.value());
			String seconds = new java.math.BigDecimal(ticks).divide(java.math.BigDecimal.valueOf(20)).stripTrailingZeros().toPlainString();
			check(shown.equals(seconds) && new JsonPrimitive(ticks).equals(ConfigWidgetRules.parseNumber(entry, Kind.INTEGER, shown)),
					entry.key() + " reads " + ticks + " ticks as " + seconds + " seconds and back: " + shown);
		});
		// Soft and Wet's Go Beyond cooldown is the ability cooldown StandPower counts in ticks; a Cholla needle's lifespan sits
		// in the file's needle section, so its key says so
		ConfigEntry goBeyond = number("rotp_sw/goBeyondCooldown", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(1200), new Bounds(0, 72000));
		ConfigEntry needleLife = number("rotp_spin/cholla_cactus.needle.needleLifespan", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(40),
				new Bounds(1, 1200));
		check(ConfigUnits.of(goBeyond) == ConfigUnits.Unit.TICKS_AS_SECONDS && ConfigUnits.of(needleLife) == ConfigUnits.Unit.TICKS_AS_SECONDS
						&& ConfigWidgetRules.fieldNumber(goBeyond, Kind.INTEGER, goBeyond.value()).equals("60")
						&& new JsonPrimitive(1200).equals(ConfigWidgetRules.parseNumber(goBeyond, Kind.INTEGER, "60"))
						&& ConfigWidgetRules.fieldNumber(needleLife, Kind.INTEGER, needleLife.value()).equals("2"),
				"Go Beyond's 1200 ticks read as 60 seconds and a needle's 40 ticks as 2");
		// the trap's time is read by nothing, so the screen never shows it and it keeps its number
		check(rotp.core.config.editor.AddonConfigKeys.isHidden("darkbluemoon/darkbluemoon.barnacleTrapDuration"),
				"Dark Blue Moon's unused barnacle trap time stays off the screen");
		check(rotp.core.config.editor.AddonConfigKeys.isHidden("rotp_twoh/worldRuleLimitsVersion"),
				"The World Over Heaven's own note of an old file is meant to be off the screen, so it is no warning");
		check(ConfigWidgetRules.fieldNumber(tank, Kind.INTEGER, tank.value()).equals("15")
						&& ConfigWidgetRules.fieldNumber(tank, Kind.INTEGER, new JsonPrimitive(27)).equals("1.35")
						&& ConfigWidgetRules.fieldNumber(tank, Kind.INTEGER, new JsonPrimitive(1)).equals("0.05")
						&& ConfigWidgetRules.fieldNumber(tank, Kind.INTEGER, new JsonPrimitive(72000)).equals("3600"),
				"ticks read as seconds: 300 is 15, 27 is 1.35, 1 is 0.05");
		check(new JsonPrimitive(300).equals(ConfigWidgetRules.parseNumber(tank, Kind.INTEGER, "15"))
						&& new JsonPrimitive(27).equals(ConfigWidgetRules.parseNumber(tank, Kind.INTEGER, "1.33"))
						&& new JsonPrimitive(0).equals(ConfigWidgetRules.parseNumber(tank, Kind.INTEGER, "0")),
				"seconds typed are kept in ticks, a part of a tick taken to the nearest");
		check(ConfigWidgetRules.parseNumber(tank, Kind.INTEGER, "3600.5") == null && ConfigWidgetRules.parseNumber(tank, Kind.INTEGER, "-1") == null
						&& ConfigWidgetRules.parseNumber(tank, Kind.INTEGER, "x") == null
						&& ConfigWidgetRules.parseNumber(opener, Kind.INTEGER, "1e12") == null,
				"a time past the setting's limits, or no number, is refused");
		// every whole tick a player can reach reads back as itself
		for (int ticks = 0; ticks <= 2400; ticks++) {
			String shown = ConfigWidgetRules.fieldNumber(tank, Kind.INTEGER, new JsonPrimitive(ticks));
			check(new JsonPrimitive(ticks).equals(ConfigWidgetRules.parseNumber(tank, Kind.INTEGER, shown)), ticks + " ticks read as " + shown + " and back");
		}
	}

	private static void aRatePerTickReadsPerSecond() {
		ConfigEntry drain = number("Stand settings.bloodTickDown", Side.SERVER, Kind.LIST, Kind.DECIMAL, new JsonArray(), new Bounds(0, 1000));
		ConfigEntry speed = number("rotp_spin/steel_ball.spinVelocity", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.3), new Bounds(0, 5));
		ConfigEntry stamina = number("Stand settings.staminaPerTick", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.05), new Bounds(0, 10));
		// a knockback speed in blocks per tick (WindupBreak), though its name does not say so
		ConfigEntry windupPush = number("Stand settings.Time Stop.timeStopWindupPush", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.6),
				new Bounds(0, 10));
		// Cream's stamina cost per tick of the Void by Resolve (CreamEntity.staminaCostPerTick), as voidBallStaminaPerTick
		List<ConfigEntry> cream = new ArrayList<>();
		for (String resolve : List.of("resolve2", "resolve3", "resolve4", "resolve2Vampire", "resolve3Vampire", "resolve4Vampire")) {
			cream.add(number("rotp_cream/progression." + resolve, Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(7.0), new Bounds(0, 12000)));
		}
		// the speed in blocks per tick Dark Blue Moon's whirlpool adds toward its centre each tick (WhirlpoolEntity.tick)
		ConfigEntry whirlpool = number("darkbluemoon/darkbluemoon.whirlpoolPullSpeed", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.4),
				new Bounds(0, 16));
		// the Stand experience Tomb of the Boom gives each tick for each pulling pair (Magnetism.advance, every entity tick)
		ConfigEntry pairXp = number("rotp_tomboftheboom/magnetism.pairExperience", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.001),
				new Bounds(0, Double.MAX_VALUE));
		// Cholla's speeds, in the file's needle and harvest sections
		ConfigEntry needleSpeed = number("rotp_spin/cholla_cactus.needle.needleSpeed", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(1.8),
				new Bounds(0.1, 10));
		ConfigEntry contact = number("rotp_spin/cholla_cactus.harvest.contactMinSpeed", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.003),
				new Bounds(0, 10));
		List<ConfigEntry> rates = new ArrayList<>(List.of(drain, speed, stamina, windupPush, whirlpool, pairXp, needleSpeed, contact));
		rates.addAll(cream);
		check(ConfigWidgetRules.fieldNumber(whirlpool, Kind.DECIMAL, whirlpool.value()).equals("8")
						&& new JsonPrimitive(0.4).equals(ConfigWidgetRules.parseNumber(whirlpool, Kind.DECIMAL, "8")),
				"the whirlpool's pull reads in blocks per second: 0.4 a tick is 8");
		check(ConfigWidgetRules.fieldNumber(pairXp, Kind.DECIMAL, pairXp.value()).equals("0.02")
						&& new JsonPrimitive(0.001).equals(ConfigWidgetRules.parseNumber(pairXp, Kind.DECIMAL, "0.02"))
						&& ConfigWidgetRules.fieldNumber(needleSpeed, Kind.DECIMAL, needleSpeed.value()).equals("36")
						&& ConfigWidgetRules.fieldNumber(contact, Kind.DECIMAL, contact.value()).equals("0.06"),
				"a pair's experience reads per second (0.001 a tick is 0.02), and the Cholla speeds too (1.8 is 36, 0.003 is 0.06)");
		for (ConfigEntry entry : rates) {
			check(ConfigUnits.of(entry) == ConfigUnits.Unit.PER_TICK_AS_PER_SECOND, entry.key() + " is a rate per tick");
		}
		check(ConfigWidgetRules.fieldNumber(cream.getFirst(), Kind.DECIMAL, cream.getFirst().value()).equals("140")
						&& new JsonPrimitive(7.0).equals(ConfigWidgetRules.parseNumber(cream.getFirst(), Kind.DECIMAL, "140")),
				"Cream's stamina by Resolve reads per second: 7 a tick is 140");
		check(ConfigWidgetRules.fieldNumber(windupPush, Kind.DECIMAL, windupPush.value()).equals("12")
						&& new JsonPrimitive(0.6).equals(ConfigWidgetRules.parseNumber(windupPush, Kind.DECIMAL, "12"))
						&& ConfigWidgetRules.parseNumber(windupPush, Kind.DECIMAL, "201") == null,
				"the Time Stop charge's push reads in blocks per second: 0.6 is 12, at most 200");
		check(ConfigWidgetRules.fieldNumber(speed, Kind.DECIMAL, speed.value()).equals("6")
						&& ConfigWidgetRules.fieldNumber(drain, Kind.DECIMAL, new JsonPrimitive(0.025)).equals("0.5"),
				"a rate per tick reads per second: 0.3 is 6, 0.025 is 0.5");
		check(new JsonPrimitive(0.3).equals(ConfigWidgetRules.parseNumber(speed, Kind.DECIMAL, "6"))
						&& ConfigWidgetRules.parseNumber(speed, Kind.DECIMAL, "101") == null,
				"a rate typed per second is kept per tick, within the setting's limits (5 per tick is 100 per second)");
		for (double perTick : new double[] {0, 0.001, 0.05, 0.1, 0.25, 0.3, 1.2, 2.5}) {
			String shown = ConfigWidgetRules.fieldNumber(speed, Kind.DECIMAL, new JsonPrimitive(perTick));
			JsonElement back = ConfigWidgetRules.parseNumber(speed, Kind.DECIMAL, shown);
			check(back != null && Math.abs(back.getAsDouble() - perTick) < 1e-12, perTick + " per tick read as " + shown + " and back as " + back);
		}
	}

	private static void anAccelerationReadsPerSecondSquared() {
		// Spin's pulls and gravities add this much speed, in blocks per tick, every tick: SteelBallEntity's return, SpinRope.pull,
		// SpinSail.sail and the needle's getDefaultGravity, less the lesson's reduction; Tomb of the Boom's magnetism adds
		// its item and projectile accelerations to a metal's velocity or speed each tick (MagneticMetal.attract)
		Map<String, Double> accelerations = new LinkedHashMap<>();
		accelerations.put("rotp_spin/steel_ball.returnAcceleration", 0.15);
		accelerations.put("rotp_spin/steel_ball.rope.pullStrength", 0.25);
		accelerations.put("rotp_spin/cloak_sail.forwardPush", 0.03);
		accelerations.put("rotp_spin/cholla_cactus.needle.needleGravity", 0.015);
		accelerations.put("rotp_spin/cholla_cactus.hand_throw.needleThrowGravity", 0.045);
		accelerations.put("rotp_spin/cholla_cactus.hand_throw.needleGravityReductionPerLesson", 0.007);
		accelerations.put("rotp_tomboftheboom/magnetism.itemAcceleration", 0.18);
		accelerations.put("rotp_tomboftheboom/magnetism.projectileAcceleration", 0.6);
		Map<String, String> shown = Map.of("rotp_spin/steel_ball.returnAcceleration", "60", "rotp_spin/steel_ball.rope.pullStrength", "100",
				"rotp_spin/cloak_sail.forwardPush", "12", "rotp_spin/cholla_cactus.needle.needleGravity", "6",
				"rotp_spin/cholla_cactus.hand_throw.needleThrowGravity", "18", "rotp_spin/cholla_cactus.hand_throw.needleGravityReductionPerLesson", "2.8",
				"rotp_tomboftheboom/magnetism.itemAcceleration", "72", "rotp_tomboftheboom/magnetism.projectileAcceleration", "240");
		accelerations.forEach((key, perTickSquared) -> {
			ConfigEntry entry = number(key, Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(perTickSquared), new Bounds(0, Double.MAX_VALUE));
			check(ConfigUnits.of(entry) == ConfigUnits.Unit.PER_TICK_SQUARED_AS_PER_SECOND_SQUARED, entry.key() + " is an acceleration per tick squared");
			String read = ConfigWidgetRules.fieldNumber(entry, Kind.DECIMAL, entry.value());
			check(read.equals(shown.get(key)) && new JsonPrimitive(perTickSquared).equals(ConfigWidgetRules.parseNumber(entry, Kind.DECIMAL, read)),
					entry.key() + " reads " + perTickSquared + " a tick squared as " + shown.get(key) + " a second squared and back: " + read);
		});
		ConfigEntry gravity = number("rotp_spin/cholla_cactus.needle.needleGravity", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.015),
				new Bounds(0, 1));
		check(new JsonPrimitive(1.0).equals(ConfigWidgetRules.parseNumber(gravity, Kind.DECIMAL, "400"))
						&& new JsonPrimitive(0.0025).equals(ConfigWidgetRules.parseNumber(gravity, Kind.DECIMAL, "1"))
						&& ConfigWidgetRules.parseNumber(gravity, Kind.DECIMAL, "401") == null
						&& ConfigWidgetRules.parseNumber(gravity, Kind.DECIMAL, "-1") == null
						&& ConfigWidgetRules.sliderText(gravity, new JsonPrimitive(0.05)).equals("20"),
				"an acceleration typed per second squared is kept per tick squared, within the limits (1 a tick squared is 400)");
		for (double perTickSquared : new double[] {0, 0.001, 0.0025, 0.007, 0.03, 0.08, 0.15, 0.333, 1, 2}) {
			String read = ConfigWidgetRules.fieldNumber(gravity, Kind.DECIMAL, new JsonPrimitive(perTickSquared));
			JsonElement back = ConfigUnits.parse(ConfigUnits.Unit.PER_TICK_SQUARED_AS_PER_SECOND_SQUARED, Kind.DECIMAL, null, read);
			check(back != null && Math.abs(back.getAsDouble() - perTickSquared) < 1e-12,
					perTickSquared + " a tick squared read as " + read + " and back as " + back);
		}
		// their speeds stay speeds
		ConfigEntry throwSpeed = number("rotp_spin/cholla_cactus.hand_throw.needleThrowSpeed", Side.SERVER, Kind.DECIMAL, null,
				new JsonPrimitive(1.2), new Bounds(0.1, 10));
		check(ConfigUnits.of(throwSpeed) == ConfigUnits.Unit.PER_TICK_AS_PER_SECOND
						&& ConfigWidgetRules.fieldNumber(throwSpeed, Kind.DECIMAL, throwSpeed.value()).equals("24"),
				"a throw's speed next to its gravity reads per second: 1.2 is 24");
		check(ConfigUnits.textKey(ConfigUnits.Unit.PER_TICK_SQUARED_AS_PER_SECOND_SQUARED).equals(ConfigUnits.TEXT + "per_second_squared")
						&& ConfigUnits.fallback(ConfigUnits.Unit.PER_TICK_SQUARED_AS_PER_SECOND_SQUARED).equals("%s/s²"),
				"an acceleration has its text, %s/s squared until a language names it");
	}

	private static void anAmountPerSpeedReadsPerBlockPerSecond() {
		// a Cholla's contact damage is speed (blocks per tick) x this (ChollaBlock.entityInside): per block per second it is a
		// twentieth, so it reads beside the contact speed, which is per second
		ConfigEntry perSpeed = number("rotp_spin/cholla_cactus.harvest.contactDamagePerSpeed", Side.SERVER, Kind.DECIMAL, null,
				new JsonPrimitive(3.0), new Bounds(0, 20));
		check(ConfigUnits.of(perSpeed) == ConfigUnits.Unit.PER_SPEED_PER_TICK_AS_PER_SPEED_PER_SECOND,
				"the contact damage per speed is an amount per block per tick");
		check(ConfigWidgetRules.fieldNumber(perSpeed, Kind.DECIMAL, perSpeed.value()).equals("0.15")
						&& new JsonPrimitive(3.0).equals(ConfigWidgetRules.parseNumber(perSpeed, Kind.DECIMAL, "0.15"))
						&& ConfigWidgetRules.fieldNumber(perSpeed, Kind.DECIMAL, new JsonPrimitive(2.5)).equals("0.125")
						&& ConfigWidgetRules.fieldNumber(perSpeed, Kind.DECIMAL, new JsonPrimitive(0.07)).equals("0.0035"),
				"3 per block a tick reads 0.15 per block a second, and a finer value keeps all its places: 2.5 is 0.125, 0.07 is 0.0035");
		check(new JsonPrimitive(20.0).equals(ConfigWidgetRules.parseNumber(perSpeed, Kind.DECIMAL, "1"))
						&& ConfigWidgetRules.parseNumber(perSpeed, Kind.DECIMAL, "1.05") == null
						&& ConfigWidgetRules.parseNumber(perSpeed, Kind.DECIMAL, "-0.1") == null,
				"typed per block a second it is kept per block a tick, within the limits (20 a tick is 1 a second)");
		for (double perTick : new double[] {0, 0.001, 0.07, 1, 2.5, 3, 7.3, 20}) {
			String read = ConfigWidgetRules.fieldNumber(perSpeed, Kind.DECIMAL, new JsonPrimitive(perTick));
			JsonElement back = ConfigWidgetRules.parseNumber(perSpeed, Kind.DECIMAL, read);
			check(back != null && Math.abs(back.getAsDouble() - perTick) < 1e-12, perTick + " per block a tick read as " + read + " and back as " + back);
		}
		check(ConfigUnits.textKey(ConfigUnits.Unit.PER_SPEED_PER_TICK_AS_PER_SPEED_PER_SECOND).equals(ConfigUnits.TEXT + "per_block_per_second")
						&& ConfigUnits.fallback(ConfigUnits.Unit.PER_SPEED_PER_TICK_AS_PER_SPEED_PER_SECOND).equals("%s per block/s"),
				"an amount per speed has its text, in English until a language names it");
	}

	private static void aSliderStepsRoundlyInTheUnitRead() {
		// the widest round step for 50 places or more that the default is a multiple of: 0.12 is none of 0.05, but of 0.02
		ConfigEntry jitter = number("rotp_spin/ball_breaker.aura.arcJitter", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.12), new Bounds(0, 1));
		check(ConfigWidgetRules.sliderStep(jitter).compareTo(new BigDecimal("0.02")) == 0 && reachesDefault(jitter)
						&& ConfigWidgetRules.sliderValue(jitter, 0.5).getAsDouble() == 0.5,
				"a slider of 0 to 1 whose default is 0.12 steps by 0.02 and reaches it: " + ConfigWidgetRules.sliderStep(jitter));
		// in the unit read: 0 to 4 a tick reads 0 to 80 a second and the default 0.12 reads 2.4, so 0.2 a second, 0.01 a tick
		ConfigEntry fall = number("rotp_spin/cloak_sail.maxFallSpeed", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.12), new Bounds(0, 4));
		check(ConfigWidgetRules.sliderStep(fall).compareTo(new BigDecimal("0.01")) == 0 && reachesDefault(fall)
						&& ConfigWidgetRules.sliderText(fall, ConfigWidgetRules.sliderValue(fall, 0.5)).equals("40"),
				"a speed's slider steps roundly per second: " + ConfigWidgetRules.sliderStep(fall));
		ConfigEntry push = number("rotp_spin/cloak_sail.forwardPush", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.03), new Bounds(0, 1));
		check(ConfigWidgetRules.sliderStep(push).compareTo(new BigDecimal("0.005")) == 0 && reachesDefault(push),
				"an acceleration's slider steps by 2 a second squared, which 12 is a multiple of: " + ConfigWidgetRules.sliderStep(push));
		// a default on no round step a hand can tell apart: two thirds steps by 0.02 and the slider stops on it within half a step
		double twoThirds = 2 / 3.0;
		ConfigEntry gate = number("scary_monsters/makeDinosaur.channel.mediumTargets.gate", Side.SERVER, Kind.DECIMAL, null,
				new JsonPrimitive(twoThirds), new Bounds(0, 1));
		check(ConfigWidgetRules.sliderStep(gate).compareTo(new BigDecimal("0.02")) == 0 && reachesDefault(gate)
						&& ConfigWidgetRules.sliderValue(gate, 0.67).getAsDouble() == twoThirds
						&& ConfigWidgetRules.sliderValue(gate, 0.655).getAsDouble() == 0.66,
				"a default between round steps is held, and the steps around it stay round");
		// a hand on the narrowest row's slider (66 wide, 58 to run) moves a fifty-eighth at a time: in hundredths it would step from
		// 0.34 to 0.36 over a default of 0.35, so the default holds it within a hundredth of the range
		ConfigEntry approach = number("rotp_example/reach", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.35), new Bounds(0, 1));
		check(ConfigWidgetRules.sliderStep(approach).compareTo(new BigDecimal("0.01")) == 0
						&& ConfigWidgetRules.sliderValue(approach, 20 / 58.0).getAsDouble() == 0.35
						&& ConfigWidgetRules.sliderValue(approach, 21 / 58.0).getAsDouble() == 0.36
						&& ConfigWidgetRules.sliderValue(approach, 19 / 58.0).getAsDouble() == 0.33,
				"a pixel's hand stops on the default between its places: " + ConfigWidgetRules.sliderValue(approach, 20 / 58.0));
		// the ends are the bounds even when they are off the steps
		ConfigEntry scale = number("standBodyScale.comboScaleMin", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.35), new Bounds(0.0625, 1));
		check(ConfigWidgetRules.sliderValue(scale, 0).getAsDouble() == 0.0625 && ConfigWidgetRules.sliderValue(scale, 0.001).getAsDouble() == 0.0625
						&& ConfigWidgetRules.sliderValue(scale, 1).getAsDouble() == 1.0 && reachesDefault(scale),
				"a slider of 0.0625 to 1 starts at 0.0625: " + ConfigWidgetRules.sliderValue(scale, 0));
		ConfigEntry edges = number("rotp_example/edges", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.5), new Bounds(0.075, 0.994));
		check(ConfigWidgetRules.sliderValue(edges, 0).getAsDouble() == 0.075 && ConfigWidgetRules.sliderValue(edges, 1).getAsDouble() == 0.994
						&& ConfigWidgetRules.sliderValue(edges, 0.5).getAsDouble() == 0.53,
				"the ends of a slider in hundredths are 0.075 and 0.994, not 0.08 and 0.99: " + ConfigWidgetRules.sliderValue(edges, 0) + " "
						+ ConfigWidgetRules.sliderValue(edges, 1));
		// a wide slider with whole steps still reads a default it holds between them as it is
		ConfigEntry wide = number("hudTestReach", Side.CLIENT, Kind.DECIMAL, null, new JsonPrimitive(12.25), new Bounds(0, 200));
		check(ConfigWidgetRules.sliderStep(wide).compareTo(BigDecimal.TWO) == 0 && reachesDefault(wide)
						&& ConfigWidgetRules.sliderText(wide, wide.value()).equals("12.25")
						&& ConfigWidgetRules.sliderText(wide, new JsonPrimitive(40.0)).equals("40"),
				"a held default reads 12.25 on a slider in twos, a step reads 40: " + ConfigWidgetRules.sliderText(wide, wide.value()));
		ConfigEntry count = number("rotp_spin/someCount", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(7), new Bounds(0, 200));
		check(ConfigWidgetRules.sliderStep(count).compareTo(BigDecimal.ONE) == 0 && ConfigWidgetRules.sliderValue(count, 0.5).getAsInt() == 100,
				"a whole number steps by one");
	}

	/**
	 * An arrow key moves a slider one of its steps. Vanilla moved the handle a pixel, which the step's rounding took back, and
	 * from the default its hold did: the value stayed. The default stops a key when it lies between two steps; the bounds end it.
	 */
	private static void aKeyMovesASliderOneStep() {
		ConfigEntry count = number("rotp_spin/someCount", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(100), new Bounds(0, 200));
		check(ConfigWidgetRules.sliderValue(count, ConfigWidgetRules.sliderFraction(count, count.value()) + 1 / 120.0).getAsInt() == 100,
				"a pixel of the widest track from the default lands on the default, as the key did");
		check(stepped(count, 100, true) == 101 && stepped(count, 100, false) == 99 && stepped(count, 200, true) == 200
						&& stepped(count, 0, false) == 0,
				"a whole number moves by one, from its default too, and stops at its bounds: " + stepped(count, 100, true));
		ConfigEntry jitter = number("rotp_spin/ball_breaker.aura.arcJitter", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.12), new Bounds(0, 1));
		check(stepped(jitter, 0.12, true) == 0.14 && stepped(jitter, 0.12, false) == 0.1 && stepped(jitter, 1, true) == 1
						&& stepped(jitter, 0, false) == 0,
				"a slider in 0.02s moves 0.02 a key: " + stepped(jitter, 0.12, true) + " " + stepped(jitter, 0.12, false));
		check(stepped(jitter, 0.13, true) == 0.14 && stepped(jitter, 0.13, false) == 0.12,
				"from between two steps a key goes to the nearer one its way: " + stepped(jitter, 0.13, true) + " " + stepped(jitter, 0.13, false));
		check(stepped(jitter, 0.1 + 0.2, true) == 0.32 && stepped(jitter, 0.1 + 0.2, false) == 0.28,
				"a stored 0.30000000000000004 is on the step 0.3: " + stepped(jitter, 0.1 + 0.2, false));
		double twoThirds = 2 / 3.0;
		ConfigEntry gate = number("scary_monsters/makeDinosaur.channel.mediumTargets.gate", Side.SERVER, Kind.DECIMAL, null,
				new JsonPrimitive(twoThirds), new Bounds(0, 1));
		check(stepped(gate, 0.66, true) == twoThirds && stepped(gate, twoThirds, true) == 0.68
						&& stepped(gate, 0.68, false) == twoThirds && stepped(gate, twoThirds, false) == 0.66,
				"a default between two steps is a stop on the way both ways: " + stepped(gate, 0.66, true) + " " + stepped(gate, twoThirds, true));
		ConfigEntry scale = number("standBodyScale.comboScaleMin", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.35), new Bounds(0.0625, 1));
		check(ConfigWidgetRules.sliderStep(scale).compareTo(new BigDecimal("0.01")) == 0 && stepped(scale, 0.0625, true) == 0.07
						&& stepped(scale, 0.07, false) == 0.0625,
				"a bound off the steps is an end a key reaches and leaves for the next step: " + stepped(scale, 0.0625, true));
		ConfigEntry share = stand("rotp_kc:king_crimson", "cooldowns", Kind.INTEGER, new JsonPrimitive(100), new Bounds(0, 500));
		check(stepped(share, 100, true) == 105 && stepped(share, 103, true) == 105 && stepped(share, 103, false) == 100,
				"a Stand's share moves in fives: " + stepped(share, 100, true));
		// the screen's part, which needs the game
		check(compactSource("src/main/java/rotp/core/config/client/screen/ConfigControls.java")
						.contains("shown=ConfigWidgetRules.sliderStepped(entry,from,keyCode==GLFW.GLFW_KEY_RIGHT);"
								+ "value=ConfigWidgetRules.sliderFraction(entry,shown);unsent=true;"),
				"the slider's arrow keys move it by its step");
	}

	private static double stepped(ConfigEntry entry, double from, boolean up) {
		JsonElement value = entry.kind() == Kind.INTEGER ? new JsonPrimitive((int) from) : new JsonPrimitive(from);
		return ConfigWidgetRules.sliderStepped(entry, value, up).getAsDouble();
	}

	/**
	 * A time its file keeps in seconds, as its name says: the number stays and reads with the seconds' word (The World Over
	 * Heaven's voice and Heaven's Peerless cooldowns read a bare 60 and 30). A rate per second and a second of a kind are none.
	 */
	private static void aTimeInSecondsReadsWithItsWord() {
		ConfigEntry voice = number("rotp_twoh/executionVoiceCooldownSeconds", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(60),
				new Bounds(0, Integer.MAX_VALUE / 20));
		ConfigEntry peerless = number("rotp_twoh/heavenPeerlessCooldownSeconds", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(30),
				new Bounds(0, Integer.MAX_VALUE / 20));
		ConfigEntry annihilation = number("rotp_twoh/annihilationSeconds", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(5.0),
				new Bounds(0, Integer.MAX_VALUE / 20.0));
		ConfigEntry charge = entry("timeStopChargeSeconds", Kind.DECIMAL, new JsonPrimitive(1.5), new Bounds(0.5, 5.0), List.of());
		ConfigEntry erase = stand("rotp_kc:king_crimson", "special.eraseSeconds", Kind.DECIMAL, new JsonPrimitive(5.0), new Bounds(0, 60));
		for (ConfigEntry entry : List.of(voice, peerless, annihilation, charge, erase)) {
			check(ConfigUnits.of(entry) == ConfigUnits.Unit.SECONDS, entry.key() + " is a time in seconds");
		}
		check(ConfigWidgetRules.fieldNumber(voice, Kind.INTEGER, voice.value()).equals("60")
						&& ConfigWidgetRules.fieldNumber(peerless, Kind.INTEGER, peerless.value()).equals("30")
						&& new JsonPrimitive(45).equals(ConfigWidgetRules.parseNumber(voice, Kind.INTEGER, "45"))
						&& ConfigWidgetRules.fieldNumber(annihilation, Kind.DECIMAL, annihilation.value()).equals("5")
						&& ConfigWidgetRules.sliderText(charge, new JsonPrimitive(1.5)).equals("1.5")
						&& new JsonPrimitive(2.5).equals(ConfigWidgetRules.parseNumber(charge, Kind.DECIMAL, "2.5")),
				"a time in seconds keeps its number as it reads and types: " + ConfigWidgetRules.fieldNumber(annihilation, Kind.DECIMAL, annihilation.value()));
		check(ConfigUnits.TEXT.concat("seconds").equals(ConfigUnits.textKey(ConfigUnits.Unit.SECONDS))
						&& ConfigUnits.fallback(ConfigUnits.Unit.SECONDS).equals("%s s"),
				"a time in seconds has the word a time in ticks reads with");
		ConfigEntry bolts = number("rotp_twoh/armamentBoltsPerSecond", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(4), new Bounds(0, 100));
		ConfigEntry souls = number("rotp_twoh/blackHoleSoulsPerSecond", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(2.0), new Bounds(0, 100));
		ConfigEntry spread = number("rotp_x/secondsPerHeart", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(2.0), new Bounds(0, 100));
		ConfigEntry fruit = number("rotp_x/groveSecondFruitChance", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.1), new Bounds(0, 1));
		for (ConfigEntry entry : List.of(bolts, souls, spread, fruit)) {
			check(ConfigUnits.of(entry) == ConfigUnits.Unit.NONE, entry.key() + " is no time in seconds");
		}
	}

	/**
	 * A maximum past a hundred million is one only so a sum or a conversion cannot overflow (Integer.MAX_VALUE / 2, / 20): the
	 * range says "or more" for it. The World Over Heaven's blink cooldown read "0 s to 53687091.15 s".
	 */
	private static void aMaximumPastAHundredMillionReadsAsNoLimit() {
		Map<String, Double> none = new LinkedHashMap<>();
		none.put("rotp_twoh/grabBlinkExtraCooldownTicks", Integer.MAX_VALUE / 2.0);
		none.put("rotp_twoh/executionVoiceCooldownSeconds", (double) (Integer.MAX_VALUE / 20));
		none.put("rotp_twoh/annihilationSeconds", Integer.MAX_VALUE / 20.0);
		none.put("Stand settings.Time Stop.tempCancelOpenerTicks", (double) Integer.MAX_VALUE);
		none.put("rotp_x/anyScale", Double.MAX_VALUE);
		Map<String, Double> real = new LinkedHashMap<>();
		real.put("rotp_tusk/executionCooldownTicks", 1728000.0);
		real.put("rotp_d4c/reservationLapseTicks", 10000000.0);
		real.put("rotp_spin/uniqueRadius", 6.0E7);
		real.put("History.maxMemoryMiB", 65536.0);
		none.forEach((key, maximum) -> check(ConfigWidgetRules.noUpperLimit(number(key, Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(1.0),
				new Bounds(0, maximum))), key + ": a maximum of " + maximum + " is no limit a player sets"));
		real.forEach((key, maximum) -> check(!ConfigWidgetRules.noUpperLimit(number(key, Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(1.0),
				new Bounds(0, maximum))), key + ": a maximum of " + maximum + " is a real limit"));
		check(!ConfigWidgetRules.noUpperLimit(number("rotp_x/free", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(1.0), null)),
				"a number with no bounds has no range line to say it in");
		check(compactSource("src/main/java/rotp/core/config/client/screen/ConfigTooltips.java")
						.contains("if(ConfigWidgetRules.noUpperLimit(entry)){returnComponent.translatable(TEXT+\"range_from\",minimum);}"),
				"the range line says \"or more\" for it");
	}

	/**
	 * A value that stands for no limit leaves its number box empty, the box saying "No limit" in its faint hint (Cream's void
	 * lasts Integer.MAX_VALUE ticks, which the box read "107374182.35"). A box left empty keeps the value; a number typed is
	 * checked against the bounds as any other. The same hundred million as the range line's (and as the UI lane's value text).
	 */
	private static void aNoLimitValueLeavesItsBoxEmpty() {
		ConfigEntry voidBall = number("rotp_cream/voidBall.duration", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(Integer.MAX_VALUE),
				new Bounds(1, Integer.MAX_VALUE));
		check(ConfigWidgetRules.noLimitValue(voidBall, voidBall.value()) && ConfigWidgetRules.boxNumber(voidBall, Kind.INTEGER, voidBall.value()).isEmpty(),
				"a void that lasts Integer.MAX_VALUE ticks leaves its box empty: " + ConfigWidgetRules.boxNumber(voidBall, Kind.INTEGER, voidBall.value()));
		check(!ConfigWidgetRules.noLimitValue(voidBall, new JsonPrimitive(200))
						&& ConfigWidgetRules.boxNumber(voidBall, Kind.INTEGER, new JsonPrimitive(200)).equals("10")
						&& new JsonPrimitive(200).equals(ConfigWidgetRules.parseNumber(voidBall, Kind.INTEGER, "10"))
						&& ConfigWidgetRules.parseNumber(voidBall, Kind.INTEGER, "0") == null,
				"a time typed in the same box reads, types and is bounded in seconds as before");
		ConfigEntry cap = number("rotp_x/anyCap", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(1.0), new Bounds(0, Double.MAX_VALUE));
		check(ConfigWidgetRules.boxNumber(cap, Kind.DECIMAL, new JsonPrimitive(1.0E9)).isEmpty()
						&& ConfigWidgetRules.boxNumber(cap, Kind.DECIMAL, new JsonPrimitive(99999999.0)).equals("99999999.0"),
				"no limit from a hundred million, a number below it: " + ConfigWidgetRules.boxNumber(cap, Kind.DECIMAL, new JsonPrimitive(99999999.0)));
		// a real limit's top is a number, however large
		ConfigEntry lapse = number("rotp_d4c/reservationLapseTicks", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(10000000),
				new Bounds(0, 10000000));
		check(!ConfigWidgetRules.noLimitValue(lapse, lapse.value()) && ConfigWidgetRules.boxNumber(lapse, Kind.INTEGER, lapse.value()).equals("500000"),
				"ten million ticks under a limit of as many read 500000 s");
		// the screen's part, which needs the game
		String controls = compactSource("src/main/java/rotp/core/config/client/screen/ConfigControls.java");
		check(controls.contains("noLimit=ConfigWidgetRules.noLimitValue(fresh,shown);setHint(noLimit?NO_LIMIT_HINT:null);")
						&& controls.contains("Component.translatableWithFallback(\"jojo_ripples.config.screen.no_limit\",\"Nolimit\").withColor(PaperUi.INK_FAINT&0xFFFFFF);"),
				"the box says no limit in its faint hint, by the UI lane's key");
		check(controls.contains("if(getValue().trim().equals(syncedText)){returntrue;}"),
				"Enter on an unchanged box sends nothing, so an empty one that stands for no limit keeps it");
	}

	/**
	 * The classic look's box, which takes each key at once and leaves the sending to Apply, does the same: empty for no limit
	 * with the same hint, an emptied box keeping it, a number typed taken as before, the row's title saying no limit with no
	 * unit. The UI lane's value text already reads "No limit" on the classic buttons.
	 */
	private static void theClassicBoxSaysNoLimitToo() {
		ConfigEntry voidBall = number("rotp_cream/voidBall.duration", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(Integer.MAX_VALUE),
				new Bounds(1, Integer.MAX_VALUE));
		JsonElement none = voidBall.value();
		check(none.equals(ConfigWidgetRules.boxValue(voidBall, "", none)) && ConfigWidgetRules.boxValue(voidBall, "", null) == null
						&& new JsonPrimitive(200).equals(ConfigWidgetRules.boxValue(voidBall, "10", none))
						&& ConfigWidgetRules.boxValue(voidBall, "0", none) == null,
				"an emptied box keeps the no limit it stood for, an empty one that stood for none is no value, and a number typed is "
						+ "taken as before: " + ConfigWidgetRules.boxValue(voidBall, "", none));
		String box = compactSource("src/main/java/rotp/core/config/client/screen/ClassicNumberBox.java");
		check(box.contains("staticfinalStringNO_LIMIT=\"jojo_ripples.config.screen.no_limit\";")
						&& box.contains("Component.translatableWithFallback(NO_LIMIT,\"Nolimit\").withColor(0x808080);")
						&& box.contains("noLimit=ConfigWidgetRules.noLimitValue(entry,value)?value:null;setHint(noLimit!=null?NO_LIMIT_HINT:null);")
						&& box.contains("setValue(shownText(entry,value));")
						&& box.contains("value.getAsString():ConfigWidgetRules.boxNumber(entry,entry.kind(),value);")
						&& box.contains(":ConfigWidgetRules.boxValue(entry,typed,noLimit);"),
				"the classic box is empty for no limit with the same key in a faint hint, and an emptied box keeps it");
		// each key takes at once and Apply sends: Enter, which the box leaves alone, sends nothing
		check(!box.contains("keyPressed("), "the classic box gives Enter no sending of its own");
		String classic = compactSource("src/main/java/rotp/core/config/client/screen/ClassicConfigScreen.java");
		check(classic.contains("Componentvalue=noLimit?Component.translatableWithFallback(ClassicNumberBox.NO_LIMIT,\"Nolimit\"):")
						&& classic.split(java.util.regex.Pattern.quote("field.getValue(),field.showsNoLimit()));"), -1).length == 3,
				"the row's title says no limit, with no unit, over both kinds of field");
	}

	/**
	 * The hint beside a row reached with the keyboard is that row's only while the list has the focus and the row is one it
	 * shows: a search builds new rows, and the old row's hint stayed over "no match". The screen's part, which needs the game.
	 */
	private static void theKeyboardHintLeavesWithItsRow() {
		check(compactSource("src/main/java/rotp/core/config/client/screen/ConfigRowList.java")
						.contains("protectedvoidreplaceEntries(Collection<Row>rows){super.replaceEntries(rows);"
								+ "if(getFocused()!=null&&!children().contains(getFocused())){setFocused(null);}}"),
				"new rows drop a focus left on an old one");
		check(compactSource("src/main/java/rotp/core/config/client/screen/ModConfigScreen.java")
						.contains("if(minecraft.getLastInputType().isKeyboard()&&getFocused()==list&&list.getFocused()!=null"
								+ "&&list.children().contains(list.getFocused())){"),
				"the keyboard's hint is a shown row's while the list has the focus");
	}

	/**
	 * A number typed in scientific notation past any a setting holds is no number: rounding 1e999999999 seconds to whole
	 * ticks threw and took the game down, and 1e99999999 took it minutes. The classic stat field's wheel reads it the same way.
	 */
	private static void aNumberPastAnySettingIsNone() {
		ConfigEntry lead = number("rotp_x/leadTicks", Side.CLIENT, Kind.INTEGER, null, new JsonPrimitive(20), new Bounds(0, 200));
		// the ones that threw come first: without the guard the slow ones would hang the test instead of failing it
		for (String typed : List.of("1e999999999", "-1e999999999", "1e-999999999", "5e2147483647", "1e99999999", "1e-99999999", "1e401")) {
			check(ConfigUnits.parse(ConfigUnits.Unit.TICKS_AS_SECONDS, Kind.INTEGER, null, typed) == null
							&& ConfigWidgetRules.parseNumber(lead, Kind.INTEGER, typed) == null && ConfigUnits.number(typed) == null,
					"no setting takes " + typed);
		}
		check(new JsonPrimitive(20000).equals(ConfigUnits.parse(ConfigUnits.Unit.TICKS_AS_SECONDS, Kind.INTEGER, null, "1e3"))
						&& new JsonPrimitive(40).equals(ConfigWidgetRules.parseNumber(lead, Kind.INTEGER, "2"))
						&& ConfigUnits.number(" 2.5 ").compareTo(new BigDecimal("2.5")) == 0 && ConfigUnits.number("1e300") != null
						&& ConfigUnits.number("1e-300") != null && ConfigUnits.number("x") == null,
				"a number a setting may hold, in scientific notation or not, still reads");
		String box = compactSource("src/main/java/rotp/core/config/client/screen/ClassicNumberBox.java");
		check(box.contains("BigDecimaltyped=active&&statScroll&&scrollY!=0&&entry!=null?ConfigUnits.number(getValue()):null;")
						&& box.contains("BigDecimalresult=typed.add(") && !box.contains("newBigDecimal(getValue())"),
				"the stat field's wheel adds to the number only as ConfigUnits reads it");
		// past a double's reach a decimal is infinite, which the server refuses: no number either
		ConfigEntry push = number("Stand settings.Time Stop.timeStopWindupPush", Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(0.05), null);
		for (String typed : List.of("1e309", "-1e309", "1e400")) {
			check(ConfigUnits.parse(ConfigUnits.Unit.SECONDS, Kind.DECIMAL, null, typed) == null
							&& ConfigWidgetRules.parseScalar(Kind.DECIMAL, null, typed) == null,
					"no decimal setting takes " + typed);
		}
		// a push a second is stored a twentieth of it a tick: 1e330 a second is still infinite, 1e309 is not
		check(ConfigWidgetRules.parseNumber(push, Kind.DECIMAL, "1e330") == null
						&& new JsonPrimitive(5.0E307).equals(ConfigWidgetRules.parseNumber(push, Kind.DECIMAL, "1e309"))
						&& new JsonPrimitive(1.0E300).equals(ConfigWidgetRules.parseScalar(Kind.DECIMAL, null, "1e300")),
				"a decimal a double holds still reads: " + ConfigWidgetRules.parseNumber(push, Kind.DECIMAL, "1e309"));
	}

	/**
	 * A search leaves the folds as they were. A card a search opened for its rows opened its add-on groups by the browsing
	 * folds turned round, so a group opened while browsing showed folded; and a group's button flipped its browsing fold
	 * under a search that showed it open whatever its fold. The list's part, which needs the game.
	 */
	private static void aSearchLeavesTheFoldsAsTheyWere() {
		String rows = compactSource("src/main/java/rotp/core/config/client/screen/ConfigRowList.java");
		check(rows.contains("StringgroupScope=standFound?id:\"FOUND/\"+id;")
						&& rows.contains("addFoldingGroup(rows,openBlocks,groupScope+\"/\"+group.path(),")
						&& rows.contains("addFoldingGroup(rows,openBlocks,groupScope+\"/shared/\"+group.path(),")
						&& !rows.contains("addFoldingGroup(rows,openBlocks,id+"),
				"a card opened for its rows keeps its groups' folds apart from the browsing ones");
		check(rows.contains("keys(group),open,()->{if(!searching){flip(openBlocks,fold);}}));")
						&& rows.contains("keys(group),open,()->{if(!searching){flip(folds,fold);}}));")
						&& !rows.contains("()->flip(folds,fold)));")
						// the one left is a card's group, whose fold under a search is kept apart (above)
						&& rows.split(java.util.regex.Pattern.quote("()->flip(openBlocks,fold)));"), -1).length == 2,
				"a group's button turns no fold under a search");
	}

	/**
	 * The HUD layout editor: Enter is Done, as the screen says, even after a toolbar button was clicked (the button kept the
	 * focus and took Enter: All toggled, Reset reset again). A reset or an undo moves elements the screen sees again only at
	 * the next frame, and an arrow or a size step before it started from the old place and put it back. The screen's part,
	 * which needs the game.
	 */
	private static void theHudEditorSavesOnEnterAndMovesFromWhereThingsAre() {
		String screen = compactSource("src/main/java/rotp/core/config/client/screen/HudLayoutEditScreen.java");
		check(screen.contains("caseGLFW.GLFW_KEY_ENTER,GLFW.GLFW_KEY_KP_ENTER->{//") && screen.contains("done();returntrue;}default->{}")
						&& !screen.contains("instanceofAbstractWidgetwidget&&widget.isFocused()"),
				"Enter is Done whatever has the focus");
		check(screen.contains("shown=now;relayout=false;")
						&& screen.contains("HudLayoutSettings.reset(draft,spec.id(),spec.aliases());HudLayout.draftChanged();relayout=true;}")
						&& screen.contains("draft.putAll(layout);lastMerge=null;HudLayout.draftChanged();relayout=true;}")
						&& screen.contains("Shownelement=find(selected);if(element==null||relayout){return;}")
						&& screen.contains("if(element==null||relayout||!element.spec().scalable()){return;}")
						&& screen.contains("if(button==GLFW.GLFW_MOUSE_BUTTON_LEFT){if(relayout){returntrue;}"),
				"after a reset or an undo, input that starts from where an element is waits for the next frame");
	}

	/**
	 * The classic look's box puts a value in without making it an edit: a number read back from its twelve digits may be
	 * another value (a push of 0.0123456789012345 a tick reads 0.246913578025 a second), which became an edit Apply then
	 * wrote. A sideways scroll moves no stat. The box's part, which needs the game.
	 */
	private static void theClassicBoxShowsAValueWithoutEditingIt() {
		ConfigEntry push = number("Stand settings.Time Stop.timeStopWindupPush", Side.SERVER, Kind.DECIMAL, null,
				new JsonPrimitive(0.0123456789012345), new Bounds(0, 1));
		String shown = ConfigWidgetRules.boxNumber(push, Kind.DECIMAL, push.value());
		JsonElement readBack = ConfigWidgetRules.boxValue(push, shown, null);
		check(shown.equals("0.246913578025") && readBack != null && !readBack.equals(push.value()),
				"premise: the number shown reads back as another value: " + shown + " " + readBack);
		String box = compactSource("src/main/java/rotp/core/config/client/screen/ClassicNumberBox.java");
		check(box.contains("showing=true;try{setValue(shownText(entry,value));}finally{showing=false;}setTextColor(DEFAULT_TEXT_COLOR);setTooltip(null);")
						&& box.contains("privatevoidtyped(Stringtyped){ConfigEntryentry=screen.entry(key);if(showing||entry==null){return;}"),
				"a value the box shows is no edit, and clears a refused one's red");
	}

	/**
	 * Every slider the screen shows: the core's own settings as they are built, a Stand's shares, and every add-on's and every
	 * Stand's own numbers from addon-sliders.tsv, which notes each exception and its reason. Each reaches its default, by hand
	 * and by a mouse a pixel at a time, in 10 to 2000 steps, and a decimal steps by a round number as read.
	 */
	private static void everySliderReachesItsDefaultInRoundSteps() {
		Map<String, ConfigEntry> sliders = new LinkedHashMap<>();
		List<ConfigEntry> core = new ArrayList<>(rotp.core.config.editor.CommonConfigEditor.entries());
		core.addAll(ClientConfigEditor.catalog());
		core.forEach(entry -> sliders.put(entry.key(), entry));
		long coreSliders = core.stream().filter(entry -> ConfigWidgetRules.isShown(entry) && ConfigWidgetRules.widgetKind(entry) == WidgetKind.SLIDER)
				.count();
		// no Stand is registered here: one Stand's shares stand for every Stand's
		for (String share : List.of("damageVsPlayers", "damageVsMobs", "cooldowns", "staminaCosts", "miningStrength")) {
			ConfigEntry entry = stand("rotp_kc:king_crimson", share, Kind.INTEGER,
					new JsonPrimitive(rotp.core.powersystem.standpower.StandTuning.PERCENT_DEFAULT),
					new Bounds(0, rotp.core.powersystem.standpower.StandTuning.PERCENT_MAX));
			sliders.put(entry.key(), entry);
		}
		Map<String, String> notes = new LinkedHashMap<>();
		List<String> wrong = new ArrayList<>();
		int listed = 0;
		for (String line : resourceLines("/rotp/core/config/addon-sliders.tsv")) {
			if (line.isBlank() || line.startsWith("#")) {
				continue;
			}
			String[] cells = line.split("\t", -1);
			Kind kind = Kind.valueOf(cells[2]);
			JsonElement value = kind == Kind.INTEGER ? new JsonPrimitive(Integer.parseInt(cells[5])) : new JsonPrimitive(Double.parseDouble(cells[5]));
			ConfigEntry entry = new ConfigEntry(cells[0], rotp.core.config.editor.AddonConfigKeys.group(cells[0]), Side.valueOf(cells[1]), kind, null,
					value, value, new Bounds(Double.parseDouble(cells[3]), Double.parseDouble(cells[4])), null, List.of(), Restart.NONE, false, null);
			if (ConfigWidgetRules.widgetKind(entry) != WidgetKind.SLIDER) {
				wrong.add(cells[0] + " is listed as a slider but is none");
			}
			sliders.putIfAbsent(entry.key(), entry);
			if (!cells[6].isEmpty()) {
				notes.put(cells[0], cells[6]);
			}
			listed++;
		}
		int held = 0;
		int whole = 0;
		for (ConfigEntry entry : sliders.values()) {
			if (!ConfigWidgetRules.isShown(entry) || ConfigWidgetRules.widgetKind(entry) != WidgetKind.SLIDER) {
				continue;
			}
			String note = notes.getOrDefault(entry.key(), "");
			BigDecimal step = ConfigWidgetRules.sliderStep(entry);
			double steps = BigDecimal.valueOf(entry.bounds().maximum()).subtract(BigDecimal.valueOf(entry.bounds().minimum()))
					.divide(step, java.math.MathContext.DECIMAL64).doubleValue();
			if (!reachesDefault(entry)) {
				wrong.add(entry.key() + ": its default " + entry.defaultValue() + " is out of a hand's reach, it lands on "
						+ ConfigWidgetRules.sliderValue(entry, ConfigWidgetRules.sliderFraction(entry, entry.defaultValue())));
			}
			// a mouse moves a pixel at a time over a track 58 to 120 long (a row's control is 66 to 128 wide, less the slider's 8);
			// a default nearer an end than one pixel of the shortest track is the row's reset button's to give back
			double place = ConfigWidgetRules.sliderFraction(entry, entry.defaultValue());
			if (Math.min(place, 1 - place) >= 1 / 58.0) {
				for (int track = 58; track <= 120; track++) {
					if (!reachesDefaultOn(entry, track)) {
						wrong.add(entry.key() + ": a mouse on a track " + track + " long passes over its default " + entry.defaultValue());
						break;
					}
				}
			}
			if (steps > 2000) {
				wrong.add(entry.key() + ": " + steps + " steps are more than a hand can tell apart");
			}
			boolean wholeNumbers = entry.kind() == Kind.INTEGER && steps < 10;
			if (steps < 10 && !note.startsWith("whole numbers")) {
				wrong.add(entry.key() + ": only " + steps + " steps, with no reason given");
			}
			else if (note.startsWith("whole numbers") && !wholeNumbers) {
				wrong.add(entry.key() + " is noted as a few whole numbers but has " + steps + " steps of " + step);
			}
			whole += wholeNumbers ? 1 : 0;
			if (entry.kind() == Kind.DECIMAL && !ConfigWidgetRules.isPercent(entry)) {
				ConfigUnits.Unit unit = ConfigUnits.of(entry);
				BigDecimal shownStep = ConfigUnits.shown(unit, step.doubleValue()).stripTrailingZeros();
				if (shownStep.unscaledValue().intValue() != 1 && shownStep.unscaledValue().intValue() != 2 && shownStep.unscaledValue().intValue() != 5) {
					wrong.add(entry.key() + " steps by " + shownStep.toPlainString() + " as read, no round number");
				}
				BigDecimal byDefault = new BigDecimal(entry.defaultValue().getAsString());
				BigDecimal shownDefault = ConfigUnits.shown(unit, entry.defaultValue()).stripTrailingZeros();
				boolean between = shownDefault.remainder(shownStep).signum() != 0
						&& byDefault.compareTo(BigDecimal.valueOf(entry.bounds().minimum())) != 0
						&& byDefault.compareTo(BigDecimal.valueOf(entry.bounds().maximum())) != 0;
				if (between != note.startsWith("held")) {
					wrong.add(between
							? entry.key() + ": its default " + shownDefault.toPlainString() + " is between steps of " + shownStep.toPlainString() + ", with no reason given"
							: entry.key() + " is noted as held but its default " + shownDefault.toPlainString() + " is on a step of " + shownStep.toPlainString());
				}
				held += between ? 1 : 0;
			}
		}
		check(wrong.isEmpty(), wrong.size() + " sliders are wrong: " + String.join("; ", wrong));
		check(compactSource("src/main/java/rotp/core/config/client/screen/ConfigRowList.java")
				.contains("intcontrolWidth=Math.max(66,Math.min(128,width*36/100));"), "a row's control is 66 to 128 wide, as the scan's mouse takes it");
		check(coreSliders >= 50 && listed >= 370 && whole + held == notes.size(),
				"the scan saw the core's " + coreSliders + " sliders and the " + listed + " listed, and each note named a real exception: "
						+ whole + " few whole numbers, " + held + " held defaults, " + notes.size() + " notes");
	}

	private static boolean reachesDefault(ConfigEntry entry) {
		JsonElement reached = ConfigWidgetRules.sliderValue(entry, ConfigWidgetRules.sliderFraction(entry, entry.defaultValue()));
		return new BigDecimal(reached.getAsString()).compareTo(new BigDecimal(entry.defaultValue().getAsString())) == 0;
	}

	private static boolean reachesDefaultOn(ConfigEntry entry, int track) {
		BigDecimal byDefault = new BigDecimal(entry.defaultValue().getAsString());
		long nearest = Math.round(ConfigWidgetRules.sliderFraction(entry, entry.defaultValue()) * track);
		for (long pixel = Math.max(0, nearest - 2); pixel <= Math.min(track, nearest + 2); pixel++) {
			if (new BigDecimal(ConfigWidgetRules.sliderValue(entry, pixel / (double) track).getAsString()).compareTo(byDefault) == 0) {
				return true;
			}
		}
		return false;
	}

	private static List<String> resourceLines(String path) {
		try (java.io.InputStream in = ConfigScreenLogicSmokeTest.class.getResourceAsStream(path)) {
			check(in != null, path + " is on the test classpath");
			return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).lines().toList();
		}
		catch (java.io.IOException unreadable) {
			throw new AssertionError("cannot read " + path, unreadable);
		}
	}

	private static void theRowsShowTheirNumbersInTheirUnit() {
		ConfigEntry tank = number("Stand settings.standOxygenTankTicks", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(300), new Bounds(0, 72000));
		ConfigEntry lead = integer("phantomMomentLeadTicks", 6, 0, 40);
		check(ConfigWidgetRules.valueNumber(tank, tank.value()).equals("15") && ConfigWidgetRules.sliderText(lead, lead.value()).equals("0.3"),
				"a row's value and a slider's number are in seconds");
		// what keeps its own unit, or has none, reads as before
		ConfigEntry millis = number("rotp_mih/Server config.secondBudgetMs", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(50), new Bounds(0, 1000));
		ConfigEntry memory = number("History.maxMemoryMiB", Side.SERVER, Kind.INTEGER, null, new JsonPrimitive(512), new Bounds(16, 65536));
		ConfigEntry toggle = new ConfigEntry("Stand settings.hamonEnergyTicksDown", "Stand settings", Side.SERVER, Kind.BOOLEAN, null,
				new JsonPrimitive(true), new JsonPrimitive(true), null, null, List.of(), Restart.NONE, false, null);
		ConfigEntry color = integer("rotp_time_stop_number/timestop_bar.textColorTicks", 0xFFFFFF, 0, 0xFFFFFF);
		// King Crimson's Epitaph: milliseconds of real time a server tick may spend, and the share of its offset a creature
		// closes each tick (twenty ticks do not close twenty shares, so it has no rate per second)
		ConfigEntry budget = number("rotp_kingcrimson/King Crimson Epitaph Config.advanced.epitaphSimBudgetMillis", Side.SERVER, Kind.INTEGER, null,
				new JsonPrimitive(8), new Bounds(0, 50));
		ConfigEntry share = number("rotp_kingcrimson/King Crimson Epitaph Config.advanced.epitaphChaseReturnShare", Side.SERVER, Kind.DECIMAL, null,
				new JsonPrimitive(0.25), new Bounds(0, 1));
		for (ConfigEntry entry : List.of(millis, memory, toggle, color, budget, share)) {
			check(ConfigUnits.of(entry) == ConfigUnits.Unit.NONE, entry.key() + " has no unit to convert");
		}
		check(ConfigWidgetRules.valueNumber(millis, millis.value()).equals("50") && ConfigWidgetRules.valueNumber(color, color.value()).equals("#FFFFFF"),
				"a number with no unit reads as it is");
		check(ConfigUnits.textKey(ConfigUnits.Unit.TICKS_AS_SECONDS).equals(ConfigUnits.TEXT + "seconds")
						&& ConfigUnits.textKey(ConfigUnits.Unit.PER_TICK_AS_PER_SECOND).equals(ConfigUnits.TEXT + "per_second")
						&& ConfigUnits.textKey(ConfigUnits.Unit.NONE) == null,
				"each unit has its text");
		// the screen's part, which needs the game
		String controls = compactSource("src/main/java/rotp/core/config/client/screen/ConfigControls.java");
		check(controls.contains("returnPaperUi.withUnit(entry,ConfigWidgetRules.sliderText(entry,shown));")
						&& controls.contains(":ConfigWidgetRules.parseNumber(entry,entry.kind(),typed);")
						&& controls.contains("value.getAsString():ConfigWidgetRules.boxNumber(entry,entry.kind(),value);"),
				"the slider and the number box read and type in the unit");
		String tooltips = compactSource("src/main/java/rotp/core/config/client/screen/ConfigTooltips.java");
		check(tooltips.contains("returnPaperUi.withUnit(entry,ConfigWidgetRules.fieldNumber(entry,kind,raw));"),
				"a refused number names its range in the unit");
		check(compactSource("src/main/java/rotp/core/config/client/screen/PaperUi.java")
						.contains("caseINTEGER,DECIMAL->Component.literal(withUnit(entry,ConfigWidgetRules.valueNumber(entry,value)));"),
				"a value's text carries its unit");
	}

	private static void theAdvancedDrawersHoldTheFineTuning() {
		List<ConfigEntry> aura = new ArrayList<>();
		for (String leaf : List.of("pulseSpeed", "reactToMovement", "flowSpeed", "customColor", "colorSource", "target", "style", "enabled", "mode",
				"flameHeight", "particleDensity")) {
			aura.add(new ConfigEntry("standAura." + leaf, "standAura", Side.CLIENT, Kind.BOOLEAN, null, new JsonPrimitive(true),
					new JsonPrimitive(true), null, null, List.of(), Restart.NONE, false, null));
		}
		Section section = ConfigWidgetRules.sections(Side.CLIENT, aura).stream().filter(candidate -> candidate.id().equals("stand_aura"))
				.findFirst().orElseThrow();
		ConfigWidgetRules.Drawer drawer = ConfigWidgetRules.drawer(section.id(), section.entries());
		check(drawer.main().stream().map(ConfigEntry::key).toList().equals(List.of("standAura.enabled", "standAura.mode", "standAura.style",
								"standAura.target", "standAura.colorSource", "standAura.customColor", "standAura.flowSpeed",
								"standAura.reactToMovement"))
						&& drawer.advanced().stream().map(ConfigEntry::key).toList()
								.equals(List.of("standAura.pulseSpeed", "standAura.flameHeight", "standAura.particleDensity")),
				"the aura shows its switch, mode, look, target, colour, speed and movement, its tuning waits in the drawer: " + drawer);
		theAurasLookOnThePage();
		List<ConfigEntry> body = new ArrayList<>();
		for (String leaf : List.of("enableBodyScale", "scaleIncomingDamage", "statShrinkFloor", "standScaleMax", "smallBodyBreakSpeedA")) {
			body.add(number("standBodyScale." + leaf, Side.SERVER, Kind.DECIMAL, null, new JsonPrimitive(1.0), new Bounds(0, 10)));
		}
		ConfigWidgetRules.Drawer size = ConfigWidgetRules.drawer("body_scale", body);
		check(size.main().size() == 2 && size.advanced().size() == 3, "body size shows its switches, its numbers wait in the drawer: " + size);
		ConfigWidgetRules.Drawer found = ConfigWidgetRules.drawer("body_scale", body.subList(2, 4));
		check(found.main().size() == 2 && found.advanced().isEmpty(), "a search that finds only fine tuning shows it with no drawer to open");
		check(ConfigWidgetRules.drawer("hud", body).advanced().isEmpty(), "a section without a drawer shows every row");
		check(ConfigWidgetRules.drawerIds().equals(java.util.Set.of("stand_aura_advanced", "body_scale_advanced")), "the drawers start folded");
		String screen = compactSource("src/main/java/rotp/core/config/client/screen/ModConfigScreen.java");
		String rows = compactSource("src/main/java/rotp/core/config/client/screen/ConfigRowList.java");
		check(screen.contains("COLLAPSED=newHashSet<>(ConfigWidgetRules.drawerIds());")
						&& rows.contains("ConfigWidgetRules.Drawerdrawer=ConfigWidgetRules.drawer(section.id(),found);"),
				"the screen folds the drawers and the rows put them under their sections");
	}

	private static void theAurasLookOnThePage() {
		List<ConfigEntry> aura = ClientConfigEditor.catalog().stream().filter(entry -> entry.key().startsWith("standAura.")).toList();
		ConfigEntry color = aura.stream().filter(entry -> entry.key().equals("standAura.customColor")).findFirst().orElseThrow();
		check(ConfigWidgetRules.widgetKind(color) == ConfigWidgetRules.WidgetKind.COLOR, "the aura's own colour has no palette");
		ConfigEntry source = aura.stream().filter(entry -> entry.key().equals("standAura.colorSource")).findFirst().orElseThrow();
		check("standAura.colorSource".equals(ConfigWidgetRules.enabledBy(color.key())) && !ConfigWidgetRules.isEnabledBy(color.key(), source),
				"the aura's own colour can be set while the Stand's is used");
		ConfigEntry speed = aura.stream().filter(entry -> entry.key().equals("standAura.flowSpeed")).findFirst().orElseThrow();
		check(ConfigWidgetRules.widgetKind(speed) == ConfigWidgetRules.WidgetKind.SLIDER, "the aura's speed is no slider");
		check(aura.stream().noneMatch(ConfigWidgetRules::isModified), "a new file's aura counts as changed");
	}

	private static void aLongListOfAnAddonsGroupsOpensWithItsFirst() {
		int rows = ConfigWidgetRules.FOLD_GROUPS_FROM + 1;
		check(!ConfigWidgetRules.groupStartsFolded(0, rows) && ConfigWidgetRules.groupStartsFolded(1, rows)
						&& ConfigWidgetRules.groupStartsFolded(7, rows),
				"a long list opens with its first group, the others are lines to open");
		check(!ConfigWidgetRules.groupStartsFolded(3, ConfigWidgetRules.FOLD_GROUPS_FROM), "a short one shows every group");
		String list = compactSource("src/main/java/rotp/core/config/client/screen/ConfigRowList.java");
		check(list.contains("booleanopen=searching||ConfigWidgetRules.groupStartsFolded(headed++,found.size())==folds.contains(fold);")
						&& list.contains("ConfigWidgetRules.groupStartsFolded(headed++,total))){continue;}"),
				"the Gameplay sections, the add-on blocks and the cards fold their groups so");
	}

	private static void theHudBarNumbersSettingReadsBackAndHasItsRow() {
		check(new rotp.core.config.client.ClientModSettings.Settings().hudBarNumbers == rotp.core.config.client.HudBarNumbers.ON_CHANGE,
				"the bars' numbers show while the value changes by default");
		Map<String, rotp.core.config.client.HudBarNumbers> files = Map.of("{\"hudBarNumbers\": \"ALWAYS\"}", rotp.core.config.client.HudBarNumbers.ALWAYS,
				"{\"hudBarNumbers\": \"OFF\"}", rotp.core.config.client.HudBarNumbers.OFF,
				"{\"hudBarNumbers\": \"SOMETIMES\"}", rotp.core.config.client.HudBarNumbers.ON_CHANGE,
				"{\"hudBarNumbers\": 3}", rotp.core.config.client.HudBarNumbers.ON_CHANGE,
				"{\"standExpBar\": true}", rotp.core.config.client.HudBarNumbers.ON_CHANGE);
		files.forEach((json, expected) -> {
			try {
				java.nio.file.Path file = java.nio.file.Files.createTempFile("client_settings", ".json");
				try {
					java.nio.file.Files.writeString(file, json);
					rotp.core.config.client.HudBarNumbers read = rotp.core.config.client.ClientModSettings.readDetached(file.toFile()).hudBarNumbers;
					check(read == expected, "a file saying " + json + " reads as " + expected + ", not " + read);
				}
				finally {
					java.nio.file.Files.deleteIfExists(file);
				}
			}
			catch (java.io.IOException failed) {
				throw new AssertionError(failed);
			}
		});
		ConfigEntry row = new ConfigEntry("hudBarNumbers", "hud", Side.CLIENT, Kind.ENUM, null, new JsonPrimitive("ON_CHANGE"),
				new JsonPrimitive("ON_CHANGE"), null, null, List.of("ON_CHANGE", "ALWAYS", "OFF"), Restart.NONE, false, null);
		check(ConfigWidgetRules.sections(Side.CLIENT, List.of(row)).stream()
						.anyMatch(section -> section.id().equals("hud") && section.entries().contains(row)),
				"the setting's row is in the HUD section");
	}

	private static ConfigEntry integer(String key, int value, double min, double max) {
		return new ConfigEntry(key, rotp.core.config.editor.AddonConfigKeys.group(key), Side.CLIENT, Kind.INTEGER, null,
				new JsonPrimitive(value), new JsonPrimitive(value), new Bounds(min, max), null, List.of(), Restart.NONE, false, null);
	}

	private static void aColorIsAnRgbNumberNamedSoAndReadsAsHex() {
		// Time Stop Countdown's own value, as the add-on defines it: no code of its own for the screen
		ConfigEntry text = integer("rotp_time_stop_number/timestop_bar.textColor", 0xFFFFFF, 0, 0xFFFFFF);
		check(ConfigWidgetRules.isColor(text) && ConfigWidgetRules.widgetKind(text) == WidgetKind.COLOR, "an RGB range named colour is a colour");
		check(ConfigWidgetRules.isColor(integer("rotp_x/a.auraColour", 0, 0, 0xFFFFFF)), "the British spelling too");
		check(!ConfigWidgetRules.isColor(integer("rotp_x/a.textColor", 7, 0, 255)) && !ConfigWidgetRules.isColor(integer("rotp_x/a.count", 7, 0, 0xFFFFFF)),
				"a colour needs both the RGB range and the name");
		check(ConfigWidgetRules.valueNumber(text, new JsonPrimitive(16777215)).equals("#FFFFFF")
				&& ConfigWidgetRules.formatColor(new JsonPrimitive(255)).equals("#0000FF"), "a colour reads as #RRGGBB, never 16777215");
		check(ConfigWidgetRules.parseColor("#ff8800").getAsInt() == 0xFF8800 && ConfigWidgetRules.parseColor(" FF8800 ").getAsInt() == 0xFF8800
				&& ConfigWidgetRules.parseColor("#ff880") == null && ConfigWidgetRules.parseColor("#gg0000") == null
				&& ConfigWidgetRules.parseColor("16777215") == null, "#RRGGBB or RRGGBB is taken, nothing else");
	}

	private static ConfigEntry checklist(JsonElement value, JsonElement defaultValue) {
		List<rotp.core.config.editor.ConfigChoices.Choice> offered = List.of(
				rotp.core.config.editor.ConfigChoices.Choice.of("minecraft:overworld", "Overworld"),
				rotp.core.config.editor.ConfigChoices.Choice.of("minecraft:the_nether", "The Nether"),
				rotp.core.config.editor.ConfigChoices.Choice.of("minecraft:the_end", "The End"),
				rotp.core.config.editor.ConfigChoices.Choice.of("twilightforest:twilight_forest", "Twilight Forest"));
		return new ConfigEntry("rotp_d4c/D4C.parallelDimensions", "rotp_d4c/D4C", Side.SERVER, Kind.LIST, Kind.STRING, defaultValue,
				value, null, null, List.of(), Restart.WORLD, false, null, offered);
	}

	private static JsonArray ids(String... ids) {
		JsonArray array = new JsonArray();
		for (String id : ids) {
			array.add(id);
		}
		return array;
	}

	private static void aListWithOfferedItemsIsAChecklistAndOneWithoutStaysAList() {
		ConfigEntry ticks = checklist(ids("minecraft:overworld"), ids("minecraft:overworld"));
		ConfigEntry plain = new ConfigEntry("rotp_d4c/D4C.names", "rotp_d4c/D4C", Side.SERVER, Kind.LIST, Kind.STRING, ids("a"), ids("a"),
				null, null, List.of(), Restart.NONE, false, null);
		check(ConfigWidgetRules.widgetKind(ticks) == WidgetKind.CHECKLIST && ConfigWidgetRules.widgetKind(plain) == WidgetKind.LIST,
				"a list the server offers items for is tick boxes; one without stays the plain list");
		check(ConfigChecklist.tickedCount(ticks) == 1 && ConfigChecklist.offeredCount(ticks) == 4, "its row reads 1 of 4 ticked");
	}

	private static void aChecklistKeepsItsOrderAndFindsByNameOrId() {
		// the End ticked, and a world of a mod no longer there
		ConfigChecklist list = new ConfigChecklist(checklist(ids("minecraft:the_end", "gone:world"), ids("minecraft:overworld")));
		List<String> order = list.items().stream().map(ConfigChecklist.Item::id).toList();
		check(order.equals(List.of("gone:world", "minecraft:the_end", "minecraft:overworld", "minecraft:the_nether", "twilightforest:twilight_forest")),
				"what the server no longer offers first, then the ticked, then the rest in the server's order: " + order);
		check(!list.items().getFirst().offered() && list.items().get(1).offered(), "the gone item is marked so");
		list.toggle("minecraft:overworld");
		check(list.items().stream().map(ConfigChecklist.Item::id).toList().equals(order), "a tick moves no row");
		check(list.shown("twil", ConfigChecklist.Item::name).size() == 1 && list.shown("THE_NETHER", ConfigChecklist.Item::name).size() == 1
				&& list.shown("Nether", ConfigChecklist.Item::name).size() == 1 && list.shown("", ConfigChecklist.Item::name).size() == 5,
				"the filter finds by shown name or by id, any case");
		java.util.function.Function<ConfigChecklist.Item, String> german = item -> item.id().equals("minecraft:the_nether") ? "Unterwelt" : item.name();
		check(list.shown("unterwelt", german).size() == 1 && list.shown("The Nether", german).isEmpty(),
				"and by the name shown, not the server's");
	}

	private static void aChecklistWritesItsTicksInTheServersOrder() {
		ConfigEntry entry = checklist(ids("minecraft:the_end", "gone:world"), ids("minecraft:overworld"));
		ConfigChecklist list = new ConfigChecklist(entry);
		check(list.sameAs(ids("gone:world", "minecraft:the_end")), "a stored list in another order is no change");
		list.toggle("minecraft:overworld");
		check(list.value().equals(ids("minecraft:overworld", "minecraft:the_end", "gone:world")) && !list.sameAs(entry.value()),
				"ticked items go out in the server's order, a gone one after: " + list.value());
		list.toggle("gone:world");
		check(list.value().equals(ids("minecraft:overworld", "minecraft:the_end")) && list.tickedCount() == 2,
				"the gone item can be unticked: " + list.value());
		list.toggle("nobody:offers_this");
		check(list.value().equals(ids("minecraft:overworld", "minecraft:the_end")), "an item not on the card cannot be ticked");
		list.setTo(entry.defaultValue());
		check(list.value().equals(ids("minecraft:overworld")), "Reset to default ticks the default alone: " + list.value());
	}

	private static void aSearchReadsNameWordsAndModWords() {
		rotp.core.client.ui.utils.SearchQuery query = rotp.core.client.ui.utils.SearchQuery.parse("  Crazy   DIAMOND mod:rotp ");
		check(query.name().equals("crazy diamond") && query.mods().equals(List.of("rotp")),
				"search: the name words are one lower-case phrase, mod: words apart: " + query.name() + " / " + query.mods());
		check(rotp.core.client.ui.utils.SearchQuery.parse("star mo").name().equals("star")
				&& rotp.core.client.ui.utils.SearchQuery.parse("star mo ").name().equals("star mo"),
				"search: a last word that starts mod: while typed is not a name yet, after a space it is");
		check(compactSource("src/main/java/rotp/core/config/client/screen/ModConfigScreen.java").split("selectKeptSearch\\(field\\);", -1).length == 3,
				"search: both fields open with the old text selected, so that typing replaces it");
		check(rotp.core.client.ui.utils.SearchQuery.parse("mod:").isEmpty() && rotp.core.client.ui.utils.SearchQuery.parse("   ").isEmpty(),
				"search: an empty mod: word or blanks ask nothing");
		rotp.core.client.ui.utils.SearchQuery crim = rotp.core.client.ui.utils.SearchQuery.parse("mod:crim");
		check(crim.matchesId("King Crimson", "rotp_kc:king_crimson", "King Crimson Addon")
				&& !crim.matchesId("Star Platinum", "jojo_ripples:star_platinum", "Ripples of the Past"),
				"search: mod: finds by the mod's name");
		check(rotp.core.client.ui.utils.SearchQuery.parse("mod:rotp_kc").matchesId("x", "rotp_kc:king_crimson", null)
				&& !rotp.core.client.ui.utils.SearchQuery.parse("mod:rotp_kc").matchesId("rotp_kc", "jojo_ripples:x", null),
				"search: mod: finds by the id's namespace, never by the name");
		check(rotp.core.client.ui.utils.SearchQuery.parse("diamond").matchesId("x", "y:z", null, "Crazy Diamond")
				&& !rotp.core.client.ui.utils.SearchQuery.parse("diamond").matchesId("x", "y:z", null),
				"search: the caller's extra names count as names");
		check(rotp.core.client.ui.utils.SearchQuery.parse("star mod:jojo mod:rotp_kc").matches(List.of("Star Platinum"), List.of("rotp_kc")),
				"search: several mod: words keep any of their mods");
		check(rotp.core.client.ui.utils.SearchQuery.namespace("plain").equals("minecraft")
				&& rotp.core.client.ui.utils.SearchQuery.namespace("a:b").equals("a"), "search: an id without a namespace is minecraft's");
		var kc = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("rotp_kc", "king_crimson");
		check(ConfigWidgetRules.matchesSearch("mod:rotp_kc", "King Crimson", kc, null)
				&& ConfigWidgetRules.matchesSearch("mod:addon", "King Crimson", kc, "Some Addon")
				&& !ConfigWidgetRules.matchesSearch("mod:jojo", "King Crimson", kc, null),
				"search: the Stands page reads mod: in the namespace and the add-on's name");
	}

	private static void aChecklistFilterKnowsTheModWord() {
		ConfigChecklist list = new ConfigChecklist(checklist(ids("minecraft:the_end"), ids("minecraft:overworld")));
		check(list.shown("mod:twilight", ConfigChecklist.Item::name).size() == 1
				&& list.shown("mod:minecraft end", ConfigChecklist.Item::name).size() == 1
				&& list.shown("mod:nobody", ConfigChecklist.Item::name).isEmpty(),
				"checklist: the filter takes mod: as the settings search does");
	}

	private static final rotp.core.config.editor.ConfigChoices.Mark ALLOW =
			new rotp.core.config.editor.ConfigChoices.Mark("+", "test.allow", "test.allowed");
	private static final rotp.core.config.editor.ConfigChoices.Mark EXCLUDE =
			new rotp.core.config.editor.ConfigChoices.Mark("-", "test.exclude", "test.excluded");

	private static ConfigEntry marked(JsonElement value) {
		List<rotp.core.config.editor.ConfigChoices.Choice> offered = List.of(
				rotp.core.config.editor.ConfigChoices.Choice.of("minecraft:pig", "Pig"),
				rotp.core.config.editor.ConfigChoices.Choice.of("minecraft:cow", "Cow"),
				rotp.core.config.editor.ConfigChoices.Choice.of("minecraft:bee", "Bee"));
		return new ConfigEntry("goldExperienceLifeformExceptions", "standDisplay", Side.SERVER, Kind.LIST, Kind.STRING, ids(),
				value, null, null, List.of(), Restart.NONE, false, null, offered, List.of(ALLOW, EXCLUDE));
	}

	private static void aMarkedListHoldsOnePrefixPerItem() {
		ConfigEntry entry = marked(ids("-minecraft:cow", "+minecraft:pig"));
		ConfigChecklist list = new ConfigChecklist(entry);
		check(list.isMarked() && list.marks().equals(List.of(ALLOW, EXCLUDE)), "marked: the list knows its marks");
		check("+".equals(list.markOf("minecraft:pig")) && "-".equals(list.markOf("minecraft:cow")) && list.markOf("minecraft:bee") == null,
				"marked: each item reads its prefix, an unmarked one none");
		check(list.sameAs(ids("+minecraft:pig", "-minecraft:cow")) && !list.sameAs(ids("+minecraft:pig", "+minecraft:cow")),
				"marked: another order is no change, another prefix is");
		list.setMark("minecraft:bee", "+");
		list.setMark("minecraft:cow", null);
		check(list.value().equals(ids("+minecraft:pig", "+minecraft:bee")), "marked: written as prefix + id in the server's order: " + list.value());
		check(list.count("+") == 2 && list.count("-") == 0, "marked: counted per prefix");
		list.setMark("minecraft:pig", "-");
		check(list.value().equals(ids("-minecraft:pig", "+minecraft:bee")), "marked: a new prefix replaces the old, the id once: " + list.value());
		list.setMark("nobody:offers_this", "+");
		check(list.value().size() == 2, "marked: an item not on the card takes no prefix");
		check(rotp.core.config.editor.ConfigChoices.markOf("-x", List.of(ALLOW, EXCLUDE)) == EXCLUDE
				&& rotp.core.config.editor.ConfigChoices.markOf("x", List.of(ALLOW, EXCLUDE)) == null, "marked: markOf reads the prefix");
		Map<rotp.core.config.editor.ConfigChoices.Mark, Integer> counts = ConfigChecklist.markCounts(entry);
		check(counts.get(ALLOW) == 1 && counts.get(EXCLUDE) == 1 && List.copyOf(counts.keySet()).equals(List.of(ALLOW, EXCLUDE)),
				"marked: the row's summary counts each prefix in the marks' order: " + counts);
		check(ConfigChecklist.markCounts(checklist(ids("minecraft:the_end"), ids())).isEmpty(), "marked: a plain list has no prefix counts");
		ConfigChecklist gone = new ConfigChecklist(marked(ids("+gone:thing")));
		check(!gone.items().getFirst().offered() && "+".equals(gone.markOf("gone:thing")),
				"marked: a stored item the server no longer offers shows, with its prefix, to take away");
		boolean refused = false;
		try {
			new rotp.core.config.editor.ConfigChoices.Mark("", "a", "b");
		}
		catch (IllegalArgumentException expected) {
			refused = true;
		}
		check(refused, "marked: a mark needs a prefix");
	}

	private static void aVerdictSaysWhichMarksAnItemTakes() {
		rotp.core.config.editor.ConfigChoices.Detail detail = new rotp.core.config.editor.ConfigChoices.Detail("test.verdict",
				rotp.core.config.editor.ConfigChoices.Tone.REFUSED,
				List.of(rotp.core.config.editor.ConfigChoices.MarkUse.blocked("+", "test.why"),
						rotp.core.config.editor.ConfigChoices.MarkUse.usable("-")));
		check(!detail.usable("+") && detail.usable("-") && detail.usable("?"), "verdict: a blocked mark is not usable, one it does not name is");
		check("test.why".equals(detail.reasonKey("+")) && detail.reasonKey("-") == null, "verdict: a blocked mark says why");
		rotp.core.config.editor.ConfigChoices.Choice plain = new rotp.core.config.editor.ConfigChoices.Choice("a:b", "B", null);
		check(plain.icon() == rotp.core.config.editor.ConfigChoices.IconKind.NONE && plain.detail() == null,
				"verdict: the three-part choice has no icon and no verdict");
		ConfigChecklist.Item item = new ConfigChecklist.Item("a:b", "B", null, true);
		check(item.icon() == rotp.core.config.editor.ConfigChoices.IconKind.NONE, "verdict: a four-part item has no icon");
	}

	private static void aPlayerWithoutTheRightSendsNothing() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, false);
		check(session.access() == Access.READ_ONLY, "a player the server says cannot edit must see the page read-only");
		int sent = server.sent.size();
		check(!session.set(RANGE, new JsonPrimitive(4)), "a read-only page must refuse a set");
		check(!session.reset(RANGE), "a read-only page must refuse a reset");
		check(!session.resetAll(null), "a read-only page must refuse a reset of the tab");
		check(!session.previewPreset("pvp", result -> {}), "a read-only page must not ask for a preview: the server would refuse it");
		check(!session.applyPreset("pvp", result -> {}), "a read-only page must refuse a preset");
		check(!session.resetPreset("pvp", null), "a read-only page must refuse a preset's reset");
		check(server.sent.size() == sent, "a read-only page sent a write: " + server.sent);
		check(session.pending(RANGE) == null, "a refused edit must leave nothing pending");
		check(session.entry(RANGE).value().getAsInt() == 12, "a read-only page must still show the value");
	}

	private static void aPreviewAsksAndChangesNothing() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, true);
		List<ConfigEditResult> seen = new ArrayList<>();
		check(session.previewPreset("pvp", seen::add), "an editor may preview");
		check(server.last().operation == Operation.PREVIEW_PRESET, "the preview must be sent as a preview, not " + server.last().operation);
		server.answer(session, true, ConfigEditResult.ok(List.of(change(RANGE, 12, 4))), List.of());
		check(seen.size() == 1 && seen.getFirst().changes().size() == 1, "the preview's diff must reach the dialog");
		check(session.entry(RANGE).value().getAsInt() == 12, "a preview changed the shown value");
		check(session.pending(RANGE) == null, "a preview left a value pending");
		check(server.sent.stream().noneMatch(request -> request.operation == Operation.APPLY_PRESET), "a preview applied the preset");
		check(session.applyPreset("pvp", seen::add), "the confirm applies");
		check(server.last().operation == Operation.APPLY_PRESET, "the confirm must apply");
		server.answer(session, true, ConfigEditResult.ok(List.of(change(RANGE, 12, 4))), List.of());
		check(session.entry(RANGE).value().getAsInt() == 4, "an applied preset's accepted change must show");
	}

	private static void aValueCountsOnlyOnceAccepted() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, true);
		check(session.set(RANGE, new JsonPrimitive(4)), "an editor may set");
		check(session.entry(RANGE).value().getAsInt() == 12, "the widget's value moved before the server accepted it");
		check(session.pending(RANGE) != null && session.pending(RANGE).getAsInt() == 4, "the request must show as pending");
		check(session.busy(), "the store must say a request is out");
		server.answer(session, true, ConfigEditResult.ok(List.of(change(RANGE, 12, 4))), List.of());
		check(session.entry(RANGE).value().getAsInt() == 4 && session.pending(RANGE) == null && !session.busy(),
				"the accepted value must show and nothing stay pending");
		ConfigStore.Notice notice = session.takeNotice();
		check(notice != null && notice.severity() == ConfigStore.Severity.OK, "an accepted edit must be reported");
		check(notice.textKey() == null, "an accepted edit has no line of its own: " + notice);
	}

	private static void aRefusalLeavesTheOldValueAndSaysSo() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, true);
		session.set(RANGE, new JsonPrimitive(-1));
		server.answer(session, true, ConfigEditResult.error(Status.INVALID_VALUE, null), List.of());
		check(session.entry(RANGE).value().getAsInt() == 12, "a refused value must not show");
		check(session.pending(RANGE) == null, "a refused value must not stay pending");
		ConfigStore.Notice notice = session.takeNotice();
		check(notice != null && notice.severity() == ConfigStore.Severity.ERROR && notice.textKey().endsWith("status.invalid_value"),
				"a refusal must show, and say why: " + notice);
		check(RANGE.equals(notice.flashKey()), "the refusal must name the row it is about");
		check(session.access() == Access.EDITABLE, "a refused value does not take away the right to edit");
	}

	private static void aRefusedPrefixSaysWhy() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, true);
		session.set(RANGE, new JsonPrimitive(4));
		server.answer(session, true, ConfigEditResult.error(Status.INVALID_VALUE, RANGE, "test.why_not"), List.of());
		ConfigStore.Notice notice = session.takeNotice();
		check(notice != null && "test.why_not".equals(notice.textKey()) && "test.why_not".equals(session.refusal(RANGE)),
				"refusal: the server's reason is shown, not only the status: " + notice);
		session.set(RANGE, new JsonPrimitive(4));
		server.answer(session, true, ConfigEditResult.ok(List.of(change(RANGE, 12, 4))), List.of());
		check(session.refusal(RANGE) == null, "refusal: a write taken since forgets the reason");
		session.set(RANGE, new JsonPrimitive(-1));
		server.answer(session, true, ConfigEditResult.error(Status.INVALID_VALUE, null), List.of());
		check(session.refusal(RANGE) == null && session.takeNotice().textKey().endsWith("status.invalid_value"),
				"refusal: one without a reason says the status");
	}

	private static void aForbiddenReplyTurnsThePageReadOnly() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, true);
		session.set(RANGE, new JsonPrimitive(4));
		session.set(DAMAGE, new JsonPrimitive(0.5));
		server.answer(session, false, ConfigEditResult.error(Status.FORBIDDEN, null), List.of());
		check(session.access() == Access.READ_ONLY, "an operator who lost the right must see the page turn read-only");
		check(session.pending(DAMAGE) == null, "what waited behind the refused request must not stay pending");
		check(!server.wasSent(DAMAGE), "what waited behind the refused request must not be sent");
	}

	private static void oneRequestAtATime() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, true);
		int before = server.sent.size();
		session.set(RANGE, new JsonPrimitive(4));
		session.set(DAMAGE, new JsonPrimitive(0.5));
		check(server.sent.size() == before + 1, "a second request went out before the first was answered");
		session.tick(100);
		check(server.sent.size() == before + 1, "a tick sent the second request before the first was answered");
		server.answer(session, true, ConfigEditResult.ok(List.of(change(RANGE, 12, 4))), List.of());
		check(server.sent.size() == before + 2 && server.last().key.equals(DAMAGE), "the second request must go out after the first's answer");
	}

	private static void silenceReleasesTheQueueAndAsksAgain() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, true);
		session.set(RANGE, new JsonPrimitive(4));
		session.tick(ConfigEditSession.ANSWER_TIMEOUT_MILLIS + 1);
		check(session.pending(RANGE) == null, "a request nobody answered must not stay pending");
		check(session.entry(RANGE).value().getAsInt() == 12, "a request nobody answered must not show as accepted");
		check(server.last().operation == Operation.READ, "after a silence the screen must ask what the server holds");
		check(session.takeNotice() != null, "a silence must show");
	}

	private static void noWorldShowsTheFileReadOnly() {
		FakeServer server = new FakeServer();
		server.world = false;
		ConfigEditSession session = new ConfigEditSession(server, ConfigScreenLogicSmokeTest::catalog);
		session.open(0);
		check(session.access() == Access.NO_WORLD, "with no world the page must say so");
		check(session.entry(RANGE) != null, "with no world the local values must still show");
		check(!session.set(RANGE, new JsonPrimitive(4)) && server.sent.isEmpty(), "with no world nothing may be sent");
	}

	private static void aServerWithoutTheChannelSaysSo() {
		FakeServer server = new FakeServer();
		server.channel = false;
		ConfigEditSession session = new ConfigEditSession(server, ConfigScreenLogicSmokeTest::catalog);
		session.open(0);
		check(session.access() == Access.UNSUPPORTED && session.entries().isEmpty(), "a server without the editor must not show values it did not give");
	}

	private static void theRightWidgetForEachKind() {
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.BOOLEAN, new JsonPrimitive(true), null, List.of())) == WidgetKind.TOGGLE, "a boolean is a toggle");
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.ENUM, new JsonPrimitive("A"), null, List.of("A", "B"))) == WidgetKind.CYCLE, "an enum cycles");
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.STRING, new JsonPrimitive("A"), null, List.of("A", "B"))) == WidgetKind.CYCLE, "a string with choices cycles");
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.STRING, new JsonPrimitive("A"), null, List.of())) == WidgetKind.TEXT, "a free string is typed");
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.LIST, new JsonArray(), null, List.of())) == WidgetKind.LIST, "a list opens its editor");
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.DECIMAL, new JsonPrimitive(1.0), new Bounds(0, 1), List.of())) == WidgetKind.SLIDER, "a small decimal range slides");
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.DECIMAL, new JsonPrimitive(1.0), new Bounds(0, 5000), List.of())) == WidgetKind.NUMBER, "a multiplier up to 5000 is typed");
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.INTEGER, new JsonPrimitive(12), new Bounds(0, Integer.MAX_VALUE), List.of())) == WidgetKind.NUMBER, "an unbounded integer is typed");
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.INTEGER, new JsonPrimitive(1), new Bounds(-1, 100), List.of())) == WidgetKind.SLIDER, "a small integer range slides");
		check(ConfigWidgetRules.widgetKind(entry("a", Kind.DECIMAL, new JsonPrimitive(1.0), null, List.of())) == WidgetKind.NUMBER, "a number with no bounds is typed");
	}

	private static void numbersSnapAndParseWithinTheirBounds() {
		ConfigEntry charge = entry("timeStopChargeSeconds", Kind.DECIMAL, new JsonPrimitive(1.5), new Bounds(0.5, 5.0), List.of());
		check(ConfigWidgetRules.sliderValue(charge, 0).getAsDouble() == 0.5, "a slider's left end is the minimum");
		check(ConfigWidgetRules.sliderValue(charge, 1).getAsDouble() == 5.0, "a slider's right end is the maximum");
		check(Math.abs(ConfigWidgetRules.sliderFraction(charge, new JsonPrimitive(2.75)) - 0.5) < 1e-9, "a value sits at its place on the slider");
		check(ConfigWidgetRules.sliderText(charge, new JsonPrimitive(1.5)).equals("1.5"), "a decimal reads short");
		check(ConfigWidgetRules.sliderValue(charge, 0.12).getAsDouble() == 1.05, "a rule's slider lands on round numbers");
		ConfigEntry percent = new ConfigEntry("standTransparency", "standDisplay", Side.CLIENT, Kind.DECIMAL, null, new JsonPrimitive(25F),
				new JsonPrimitive(25F), new Bounds(0, 100), null, List.of(), Restart.NONE, false, null);
		check(ConfigWidgetRules.sliderText(percent, new JsonPrimitive(25F)).equals("25"), "a percentage reads without decimals");
		check(ConfigWidgetRules.parseScalar(Kind.DECIMAL, new Bounds(0.5, 5.0), "0.25") == null, "a typed value under the minimum must not pass");
		check(ConfigWidgetRules.parseScalar(Kind.DECIMAL, new Bounds(0.5, 5.0), "5.5") == null, "a typed value over the maximum must not pass");
		check(ConfigWidgetRules.parseScalar(Kind.INTEGER, new Bounds(0, 10), "1.5") == null, "a fraction must not pass as an integer");
		check(ConfigWidgetRules.parseScalar(Kind.INTEGER, new Bounds(0, 10), "abc") == null, "words must not pass as a number");
		check(ConfigWidgetRules.parseScalar(Kind.INTEGER, new Bounds(0, 10), " 7 ").getAsInt() == 7, "a clean integer passes");
		check(ConfigWidgetRules.parseScalar(Kind.STRING, null, "  ") == null, "a blank text must not pass");
		check(ConfigWidgetRules.formatNumber(Kind.DECIMAL, new JsonPrimitive(1.0)).equals("1.0"), "a decimal keeps one decimal");
		check(ConfigWidgetRules.formatNumber(Kind.INTEGER, new JsonPrimitive(48000)).equals("48000"), "an integer keeps its digits");
	}

	private static void labelsLoseTheirValuePlaceholder() {
		check(ConfigWidgetRules.labelWithoutValue("Aim assist: %s").equals("Aim assist"), "an English label with a value");
		check(ConfigWidgetRules.labelWithoutValue("Own stand transparency: %s%%").equals("Own stand transparency"), "a percentage label");
		check(ConfigWidgetRules.labelWithoutValue("瞄准辅助：%s").equals("瞄准辅助"), "a full-width colon");
		check(ConfigWidgetRules.labelWithoutValue("Stand side").equals("Stand side"), "a plain label stays");
		check(ConfigWidgetRules.fallbackName("Stand settings.Time Stop.timeStopChunkRange").equals("Time Stop Chunk Range"), "a key with no text still reads");
	}

	private static void everyKnownKeyHasItsSectionAndAnUnknownOneStillShows() {
		List<ConfigEntry> entries = new ArrayList<>(catalog());
		entries.add(entry("Stand settings.someFutureKey", Kind.BOOLEAN, new JsonPrimitive(true), null, List.of()));
		List<Section> sections = ConfigWidgetRules.sections(Side.SERVER, entries);
		check(sections.stream().anyMatch(section -> section.id().equals("time_stop")
				&& section.entries().stream().anyMatch(row -> row.key().equals(RANGE))), "a known key has its section");
		check(sections.getLast().id().equals(ConfigWidgetRules.OTHER_SECTION)
				&& sections.getLast().entries().getFirst().key().equals("Stand settings.someFutureKey"),
				"a key added later must appear without code");
		long rows = sections.stream().mapToLong(section -> section.entries().size()).sum();
		check(rows == entries.size(), "every entry appears exactly once: " + rows + " of " + entries.size());
	}

	private static void deadSwitchesAreNotShown() {
		ConfigEntry dead = new ConfigEntry("hudLayout.version", "hudLayout", Side.CLIENT, Kind.INTEGER, null, new JsonPrimitive(1),
				new JsonPrimitive(1), null, null, List.of(), Restart.NONE, false, null);
		ConfigEntry live = new ConfigEntry("standFadeInView", "standDisplay", Side.CLIENT, Kind.BOOLEAN, null, new JsonPrimitive(false),
				new JsonPrimitive(false), null, null, List.of(), Restart.NONE, false, null);
		List<Section> sections = ConfigWidgetRules.sections(Side.CLIENT, List.of(dead, live));
		check(sections.size() == 1 && sections.getFirst().entries().size() == 1 && sections.getFirst().entries().getFirst() == live,
				"a file format's version must not be offered as a setting");
	}

	private static void theFadeWorksWithATranslucentStandOnly() {
		check("standInView".equals(ConfigWidgetRules.enabledBy("standFadeInView")), "the fade belongs to the Stand in View choice");
		check(ConfigWidgetRules.enabledBy("standFadeAtCamera") == null, "the fade at the camera works with every choice");
		List<String> choices = java.util.Arrays.stream(rotp.core.config.client.StandInView.values()).map(Enum::name).toList();
		for (String choice : choices) {
			ConfigEntry view = new ConfigEntry("standInView", "standDisplay", Side.CLIENT, Kind.ENUM, null, new JsonPrimitive("TRANSLUCENT"),
					new JsonPrimitive(choice), null, null, choices, Restart.NONE, false, "jojo_ripples.stand_display.stand_in_view");
			check(ConfigWidgetRules.isEnabledBy("standFadeInView", view) == choice.equals("TRANSLUCENT"), "the fade's row with " + choice);
			check(ConfigWidgetRules.optionKey(view, choice).equals("jojo_ripples.stand_display.stand_in_view." + choice.toLowerCase(java.util.Locale.ROOT)),
					"the editor names the choices as the JoJo menu does");
		}
		ConfigEntry off = entry("hitStop", Kind.BOOLEAN, new JsonPrimitive(false), null, List.of());
		check(!ConfigWidgetRules.isEnabledBy("hitStopStrength", off), "a switch that is off still greys out its row");
	}

	private static void aPresetIsNamedCurrentOnlyByItsValues() {
		List<ConfigEntry> entries = catalog();
		check(ConfigWidgetRules.holdsValues(Map.of(RANGE, new JsonPrimitive(12)), entries), "the values match, so it is the current one");
		check(!ConfigWidgetRules.holdsValues(Map.of(RANGE, new JsonPrimitive(4)), entries), "another value, so it is not");
		check(!ConfigWidgetRules.holdsValues(Map.of("no.such.key", new JsonPrimitive(4)), entries), "an unknown key cannot be held");
		check(!ConfigWidgetRules.holdsValues(Map.of(), entries), "an empty preset is nobody's current");
	}

	private static void anAddonGetsABlockAndNeverTheCoresRules() {
		List<ConfigEntry> entries = new ArrayList<>(catalog());
		ConfigEntry power = addon("rotp_x/Stand settings.standPowerMultiplier", Kind.DECIMAL, new JsonPrimitive(1.0), new Bounds(0, 5000));
		ConfigEntry blood = addon("rotp_x/maxBloodMultiplier", Kind.LIST, new JsonArray(), null);
		ConfigEntry banned = addon("rotp_x/bannedStands", Kind.LIST, new JsonArray(), null);
		ConfigEntry mode = new ConfigEntry("rotp_x/accelerationMode", "rotp_x/", Side.SERVER, Kind.ENUM, null, new JsonPrimitive("TICK_RATE"),
				new JsonPrimitive("TICK_RATE"), null, null, List.of("TICK_RATE", "SPEED"), Restart.NONE, false, "rotp_x.configuration.accelerationMode");
		entries.addAll(List.of(power, blood, banned, mode));
		List<Section> sections = ConfigWidgetRules.sections(Side.SERVER, entries);
		check(sections.stream().flatMap(section -> section.entries().stream()).noneMatch(ConfigWidgetRules::isAddon),
				"an add-on's value must never land in a core section or in Other: " + sections);
		check(sections.stream().noneMatch(section -> section.id().equals(ConfigWidgetRules.OTHER_SECTION)), "no add-on in Other");
		List<ConfigWidgetRules.Block> blocks = ConfigWidgetRules.blocks(entries, mod -> mod);
		check(blocks.size() == 1 && blocks.getFirst().keys().size() == 4, "the add-on's values must be its block: " + blocks);
		check(!ConfigWidgetRules.isByDifficulty(blood) && !ConfigWidgetRules.listItemsAreIds(banned),
				"a leaf named as a core one must not take the core's rule");
		check(ConfigWidgetRules.optionKey(mode, "TICK_RATE").equals("rotp_x.configuration.accelerationMode.tick_rate"),
				"an add-on's choice has its own text: " + ConfigWidgetRules.optionKey(mode, "TICK_RATE"));
		check(ConfigWidgetRules.fallbackChoice("TICK_RATE").equals("Tick rate"), "a choice without text still reads");
		check(ConfigWidgetRules.leaf("rotp_x/top").equals("top") && ConfigWidgetRules.fallbackName("rotp_x/top").equals("Top"),
				"a top-level add-on key reads by its leaf");
		check(ConfigWidgetRules.fallbackName("rotp_x/King Crimson Time Erase Config").equals("King Crimson Time Erase Config"),
				"a name with spaces keeps one: " + ConfigWidgetRules.fallbackName("rotp_x/King Crimson Time Erase Config"));
		check(ConfigWidgetRules.fallbackName("maxHP").equals("Max HP"), "an acronym stays whole: " + ConfigWidgetRules.fallbackName("maxHP"));
		ConfigEntry wide = new ConfigEntry("rotp_x/wide", "rotp_x/", Side.CLIENT, Kind.DECIMAL, null, new JsonPrimitive(1.0),
				new JsonPrimitive(1.0), new Bounds(0, 5000), null, List.of(), Restart.NONE, false, null);
		check(ConfigWidgetRules.widgetKind(wide) == WidgetKind.NUMBER, "an add-on's wide client range is typed, not a slider");
	}

	private static void addonBlocksSortByNameAndKeepTheirGroupsInFileOrder() {
		// the catalog's order and the ids' both put rotp_a first; only the names put it last
		List<ConfigEntry> entries = List.of(
				addon("rotp_a/only.one", Kind.BOOLEAN, new JsonPrimitive(true), null),
				addon("rotp_z/b.one", Kind.BOOLEAN, new JsonPrimitive(true), null),
				addon("rotp_z/a.two", Kind.BOOLEAN, new JsonPrimitive(true), null),
				addon("rotp_z/top", Kind.BOOLEAN, new JsonPrimitive(true), null));
		Map<String, String> names = Map.of("rotp_z", "Alpha", "rotp_a", "Zulu");
		List<ConfigWidgetRules.Block> blocks = ConfigWidgetRules.blocks(entries, names::get);
		check(blocks.size() == 2 && blocks.getFirst().modId().equals("rotp_z"), "blocks sort by the name shown, not the id");
		List<String> groups = blocks.getFirst().groups().stream().map(ConfigWidgetRules.Group::path).toList();
		check(groups.equals(List.of("", "b", "a")), "the top of the file first, then the file's own order: " + groups);
	}

	private static void addonTitlesReadAsNames() {
		Map<String, String> titles = Map.ofEntries(Map.entry("RotP King Crimson Configuration", "King Crimson"),
				Map.entry("RotP - Lovers Configuration", "Lovers"), Map.entry("RotP: Sex Pistols Configuration", "Sex Pistols"),
				Map.entry("The Grateful Dead", "The Grateful Dead"), Map.entry("NextAlbum", "NextAlbum"),
				Map.entry("Configuración de RotP Made in Heaven", "Made in Heaven"), Map.entry("Настройки RotP King Crimson", "King Crimson"),
				Map.entry("Настройки бутылочки с кровью", "Бутылочки с кровью"), Map.entry("RotP：性感手枪配置", "性感手枪"),
				Map.entry("天堂製造設定", "天堂製造"), Map.entry("暗藍之月之設", "暗藍之月"), Map.entry("Tournament 附属配置", "Tournament"),
				Map.entry("Ripples of the Past Reworked 配置", "Ripples of the Past Reworked"), Map.entry("Configuration", "Configuration"));
		titles.forEach((title, name) -> check(ConfigWidgetRules.blockName(title).equals(name),
				title + " must read " + name + ", not " + ConfigWidgetRules.blockName(title)));
		check(ConfigWidgetRules.blockNameFromDisplayName("RotP Spin").equals("Spin")
				&& ConfigWidgetRules.blockNameFromDisplayName("Blood Bottle RotP Addon").equals("Blood Bottle"), "a display name reads as a name too");
	}

	private static void hiddenAddonValuesAreNotShownNorResetByResetAll() {
		String hidden = "rotp_kingcrimson/King Crimson Time Erase Config.timeEraseDynamicCooldown";
		ConfigEntry dead = new ConfigEntry(hidden, "rotp_kingcrimson/King Crimson Time Erase Config", Side.SERVER, Kind.BOOLEAN, null,
				new JsonPrimitive(true), new JsonPrimitive(false), null, null, List.of(), Restart.NONE, false, null);
		check(!ConfigWidgetRules.isShown(dead) && ConfigWidgetRules.blocks(List.of(dead), mod -> mod).isEmpty(), "a dead add-on switch must not show");
		FakeServer server = new FakeServer();
		ConfigEditSession session = new ConfigEditSession(server, List::of);
		session.open(0);
		server.answer(session, true, ConfigEditResult.ok(List.of()), List.of(dead));
		check(!session.resetAll(null) && server.sent.size() == 1, "Reset All must not send a reset for what it never listed");
	}

	private static ConfigEntry stand(String stand, String field, Kind kind, JsonElement value, @Nullable Bounds bounds) {
		return new ConfigEntry("@" + stand + "/" + field, "@" + stand, Side.SERVER, kind, null, value, value, bounds, null,
				field.equals("miningTier") ? List.of("by_strength", "none") : List.of(), Restart.NONE, false,
				"jojo_ripples.config.stand." + field);
	}

	private static List<ConfigEntry> standsAndAddons() {
		List<ConfigEntry> entries = new ArrayList<>(catalog());
		entries.add(stand("rotp_kc:king_crimson", "obtainable", Kind.BOOLEAN, new JsonPrimitive(true), null));
		entries.add(stand("rotp_kc:king_crimson", "power", Kind.DECIMAL, new JsonPrimitive(16.0), new Bounds(0, 1000)));
		entries.add(stand("rotp_kc:king_crimson", "cooldowns", Kind.INTEGER, new JsonPrimitive(100), new Bounds(0, 500)));
		entries.add(stand("rotp_kc:king_crimson", "miningTier", Kind.STRING, new JsonPrimitive("by_strength"), null));
		entries.add(stand("rotp_echoes:echoes_act1", "speed", Kind.DECIMAL, new JsonPrimitive(8.0), new Bounds(0, 1000)));
		entries.add(stand("rotp_echoes:echoes_act2", "speed", Kind.DECIMAL, new JsonPrimitive(9.0), new Bounds(0, 1000)));
		entries.add(stand("jojo_ripples:star_platinum", "special.timeStopSeconds", Kind.DECIMAL, new JsonPrimitive(5.0), new Bounds(0.25, 120)));
		entries.add(addon("rotp_kc/King Crimson Time Erase Config.eraseTicks", Kind.INTEGER, new JsonPrimitive(100), new Bounds(0, 1000)));
		entries.add(addon("rotp_echoes/actSwitchCooldown", Kind.INTEGER, new JsonPrimitive(20), new Bounds(0, 100)));
		entries.add(addon("rotp_bb/bottleSize", Kind.INTEGER, new JsonPrimitive(3), new Bounds(0, 10)));
		entries.add(new ConfigEntry("rotp_kc/client.voice", "rotp_kc/client", Side.CLIENT, Kind.BOOLEAN, null, new JsonPrimitive(true),
				new JsonPrimitive(true), null, null, List.of(), Restart.NONE, false, null));
		return entries;
	}

	private static void aStandsRowsAndItsAddonsGoToTheStandsPageOnly() {
		List<ConfigEntry> entries = standsAndAddons();
		java.util.Set<ResourceLocation> ids = ConfigWidgetRules.standIds(entries);
		check(ids.equals(java.util.Set.of(id("rotp_kc:king_crimson"), id("rotp_echoes:echoes_act1"), id("rotp_echoes:echoes_act2"),
				id("jojo_ripples:star_platinum"))), "the listed Stands: " + ids);
		StandConfigBindings.Stands stands = new StandConfigBindings.Stands(ids, java.util.Set.of());
		List<Section> sections = ConfigWidgetRules.sections(Side.SERVER, entries);
		check(sections.stream().flatMap(section -> section.entries().stream()).noneMatch(ConfigWidgetRules::isStand),
				"a Stand's row is never in a core section or in Other");
		List<ConfigEntry> gameplay = entries.stream().filter(entry -> !ConfigWidgetRules.isOnStandsPage(entry, stands)).toList();
		List<ConfigWidgetRules.Block> blocks = ConfigWidgetRules.blocks(gameplay, mod -> mod);
		check(blocks.size() == 2 && blocks.stream().map(ConfigWidgetRules.Block::modId).toList().containsAll(List.of("rotp_bb", "rotp_kc")),
				"an add-on without Stands stays on Gameplay; one with Stands leaves only its client values: " + blocks);
		check(blocks.stream().filter(block -> block.modId().equals("rotp_kc")).allMatch(block -> block.keys().equals(List.of("rotp_kc/client.voice"))),
				"an add-on's CLIENT value is not the server's to move");
		check(!ConfigWidgetRules.isAddon(entries.stream().filter(ConfigWidgetRules::isStand).findFirst().orElseThrow()),
				"a Stand's key is no add-on's");
	}

	private static void aStandsBlockHasItsGroupsAndItsAddonsSettings() {
		List<ConfigWidgetRules.StandBlock> stands = ConfigWidgetRules.standBlocks(standsAndAddons());
		ConfigWidgetRules.StandBlock kc = stands.stream().filter(block -> block.standId().toString().equals("rotp_kc:king_crimson")).findFirst().orElseThrow();
		check(kc.groups().stream().map(ConfigWidgetRules.Group::path).toList().equals(List.of("obtaining", "stats", "shares", "blocks",
						"rotp_kc/King Crimson Time Erase Config")),
				"a Stand's rows in the page's groups and order, then its add-on's own groups: " + kc.groups());
		check(kc.shared() == null && kc.groups().getLast().entries().stream().map(ConfigEntry::key).toList()
						.equals(List.of("rotp_kc/King Crimson Time Erase Config.eraseTicks")),
				"its add-on's server settings join its card, its client one does not: " + kc.groups());
		check(kc.keys().size() == 5, "the card's reset names its own rows and its add-on's: " + kc.keys());
		List<ConfigWidgetRules.StandBlock> echoes = stands.stream().filter(block -> block.standId().getNamespace().equals("rotp_echoes")).toList();
		check(echoes.size() == 2 && echoes.stream().allMatch(block -> block.shared() != null && block.sharedBy() == 2
						&& block.shared().keys().equals(List.of("rotp_echoes/actSwitchCooldown"))),
				"an add-on with two Stands shows its settings in both, saying it shares them");
		ConfigWidgetRules.StandBlock sp = stands.stream().filter(block -> block.standId().getPath().equals("star_platinum")).findFirst().orElseThrow();
		check(sp.groups().size() == 1 && sp.groups().getFirst().path().equals("special") && sp.shared() == null,
				"a core Stand's own values; the core is no add-on");
		check(ConfigWidgetRules.matchesSearch("crim", "King Crimson", kc.standId(), "King Crimson")
				&& ConfigWidgetRules.matchesSearch("ROTP_KC", "Some name", kc.standId(), null)
				&& ConfigWidgetRules.matchesSearch("spin", "Ball Breaker", kc.standId(), "Spin")
				&& !ConfigWidgetRules.matchesSearch("platinum", "King Crimson", kc.standId(), null),
				"a search finds a Stand by its name, its id or its add-on's name");
	}

	private static void aStandsShareSlidesInFivesWithItsSign() {
		ConfigEntry share = stand("rotp_kc:king_crimson", "cooldowns", Kind.INTEGER, new JsonPrimitive(100), new Bounds(0, 500));
		check(ConfigWidgetRules.widgetKind(share) == WidgetKind.SLIDER && ConfigWidgetRules.sliderStep(share).intValue() == 5,
				"a share is a slider in fives");
		check(ConfigWidgetRules.sliderValue(share, 0.303).getAsInt() == 150 && ConfigWidgetRules.sliderText(share, new JsonPrimitive(150)).equals("150%"),
				"a share snaps to fives and reads with its sign: " + ConfigWidgetRules.sliderValue(share, 0.303));
		ConfigEntry power = stand("rotp_kc:king_crimson", "power", Kind.DECIMAL, new JsonPrimitive(16.0), new Bounds(0, 1000));
		check(ConfigWidgetRules.widgetKind(power) == WidgetKind.NUMBER && ConfigWidgetRules.valueNumber(power, new JsonPrimitive(16.0)).equals("16.0"),
				"a stat is typed, with no sign");
		check(ConfigWidgetRules.optionKey(stand("rotp_kc:king_crimson", "miningTier", Kind.STRING, new JsonPrimitive("none"), null), "none")
				.equals("jojo_ripples.config.option.miningTier.none"), "a tier's choice has the core's text");
	}

	private static void resetAllResetsOnlyItsOwnPage() {
		List<ConfigEntry> entries = new ArrayList<>(standsAndAddons());
		entries.replaceAll(entry -> entry.key().endsWith("cooldowns") || entry.key().equals(RANGE)
				? new ConfigEntry(entry.key(), entry.group(), entry.side(), entry.kind(), entry.elementKind(), entry.defaultValue(),
						entry.kind() == Kind.INTEGER && entry.key().startsWith("@") ? new JsonPrimitive(50) : new JsonPrimitive(3),
						entry.bounds(), entry.listSize(), entry.choices(), entry.restart(), entry.synced(), entry.translationKey())
				: entry);
		FakeServer server = new FakeServer();
		ConfigEditSession session = new ConfigEditSession(server, List::of);
		session.open(0);
		server.answer(session, true, ConfigEditResult.ok(List.of()), entries);
		StandConfigBindings.Stands stands = new StandConfigBindings.Stands(ConfigWidgetRules.standIds(entries), java.util.Set.of());
		check(session.resetAll(entry -> ConfigWidgetRules.isOnStandsPage(entry, stands), null), "the Stands page has a change to reset");
		check(server.sent.size() == 2 && server.last().key().equals("@rotp_kc:king_crimson") && session.pending(RANGE) == null
				&& session.pending("@rotp_kc:king_crimson/cooldowns") != null,
				"Reset All on the Stands page resets the Stands' groups alone: " + server.sent);
	}

	private static ResourceLocation id(String id) {
		return ResourceLocation.parse(id);
	}

	private static ConfigEntry flag(String key, Side side) {
		String group = key.indexOf('/') > 0 ? rotp.core.config.editor.AddonConfigKeys.group(key)
				: key.lastIndexOf('.') < 0 ? "" : key.substring(0, key.lastIndexOf('.'));
		return new ConfigEntry(key, group, side, Kind.BOOLEAN, null, new JsonPrimitive(true), new JsonPrimitive(true), null, null,
				List.of(), Restart.NONE, false, null);
	}

	private static final List<String> STANDS = List.of("jojo_ripples:star_platinum", "jojo_ripples:the_world", "jojo_ripples:silver_chariot",
			"jojo_ripples:crazy_diamond", "jojo_ripples:gold_experience", "jojo_ripples:hierophant_green", "jojo_ripples:mr_president",
			"jojo_ripples:boy_ii_man",
			"rotp_nextalbum:the_grateful_dead", "rotp_nextalbum:the_sun", "rotp_nextalbum:silver_chariot_requiem", "rotp_spin:ball_breaker",
			"rotp_t:tusk", "rotp_d4c:d4c", "rotp_zkq:killer_queen", "rotp_rhcp:rhcp", "rotp_ph:purple_haze", "rotp_ctr:catch_the_rainbow",
			"rotp_echoes:echoes_act1", "rotp_echoes:echoes_act2", "rotp_mih:made_in_heaven");
	private static final List<String> INTERPLAY_OWN = List.of("rapierContactResolve", "rapier_deflect", "rapier_hit", "rapier_block",
			"rapier_projectile", "sunRadius", "sun_light", "rhcp_water_field", "purple_haze_light", "catch_rain_field", "sheer_heart_heat");
	// the Gameplay page's interplay section, in the order it shows them
	private static final List<String> INTERPLAY_GENERAL = List.of("disabledRules", "fire_light", "fire_melt", "fire_prime_tnt",
			"fire_stand_furnace", "cold_freeze", "cold_douse", "water_douse", "water_hydrate", "water_soak", "water_fill", "sun_weakness",
			"barrage_creeper_daze", "wall_slam", "stand_redstone", "beyond_calamity");

	/** The server's rows of a game with the core, Spin, D4C, Next Album and its two split add-ons, and a few more. */
	private static List<ConfigEntry> serverWorld() {
		List<ConfigEntry> entries = new ArrayList<>(catalog());
		for (String key : List.of("saveDestroyedBlocks", "spawnCocoJumboTurtle", "cocoJumboTurtleChance", "goldExperienceLifeformExceptions",
				"goldExperience.lifeformAllowUndead", "lifeformReturn.fluids", "lifeClassifierExceptions", "plantSpread",
				"Whole-world rewind.wholeWorldEnabled",
				"rotp_spin/steel_ball.rope.length", "rotp_spin/compat.curios.enabled", "rotp_spin/compat.tusk.enabled",
				"rotp_spin/compat.tusk.herbDurationTicks", "rotp_spin/compat.d4c.enabled", "rotp_spin/ball_breaker.enabled",
				"rotp_spin/ball_breaker.aging.speed", "rotp_d4c/parallelDimensions", "rotp_d4c/loveTrain.mangaMode",
				"rotp_d4c/saintCorpse.spawnChance", "rotp_d4c/devilPalm.enabled", "rotp_nextalbum/Stand Settings.unyieldingForSoulUsers",
				"rotp_grateful_dead/Stand Settings.agingSpeedMultiplier", "rotp_echoes/actSwitchCooldown", "rotp_mih/aging.rate",
				"rotp_mwp/Settings.spawnBoy2Man", "rotp_mwp/Settings.mobChance", "rotp_bb/bottleSize",
				"rejojo/Ripples of the Past Reworked.enableTSResolve", "Stand settings.puppetOnPlayers")) {
			entries.add(flag(key, Side.SERVER));
		}
		// the interplay file's own order mixes the two kinds
		INTERPLAY_OWN.forEach(leaf -> entries.add(flag("jojo_ripples/interplay." + leaf, Side.SERVER)));
		INTERPLAY_GENERAL.reversed().forEach(leaf -> entries.add(flag("jojo_ripples/interplay." + leaf, Side.SERVER)));
		STANDS.forEach(stand -> entries.add(stand(stand, "obtainable", Kind.BOOLEAN, new JsonPrimitive(true), null)));
		return entries;
	}

	private static List<ConfigEntry> clientWorld() {
		List<ConfigEntry> entries = new ArrayList<>();
		for (String key : List.of("phantomMomentLeadTicks", "timeStopAnimation", "hitStop", "rotp_grateful_dead/Stand Settings.agingAuraMistParticles",
				"rotp_nextalbum/Stand Settings.standResolveAura", "rotp_mih/Client config.skipUniverseCinematic",
				"rejojo/Ripples of the Past Reworked.enableNewTSIcons", "rotp_time_stop_number/timestop_bar.colorPreset", "rotp_echoes/client.voice")) {
			entries.add(flag(key, Side.CLIENT));
		}
		return entries;
	}

	private static StandConfigBindings.Stands allStands() {
		java.util.Set<ResourceLocation> ids = new java.util.LinkedHashSet<>();
		STANDS.forEach(stand -> ids.add(id(stand)));
		return new StandConfigBindings.Stands(ids, ids);
	}

	/** Where each row of both stores shows: a page's section or add-on block, or a Stand's card and group. */
	private static Map<String, List<String>> places(StandConfigBindings.Stands stands) {
		Map<String, List<String>> places = new java.util.LinkedHashMap<>();
		java.util.function.BiConsumer<String, String> at = (key, place) -> places.computeIfAbsent(key, k -> new ArrayList<>()).add(place);
		for (Side side : Side.values()) {
			List<ConfigEntry> entries = side == Side.CLIENT ? clientWorld() : serverWorld();
			for (Section section : ConfigWidgetRules.sections(side, entries, stands)) {
				section.entries().forEach(entry -> at.accept(entry.key(), side + "/" + section.id()));
			}
			List<ConfigEntry> inBlocks = entries.stream().filter(entry -> ConfigWidgetRules.inAddonBlock(entry, stands)).toList();
			for (ConfigWidgetRules.Block block : ConfigWidgetRules.blocks(inBlocks, mod -> mod)) {
				block.keys().forEach(key -> at.accept(key, side + "/addon:" + block.modId()));
			}
		}
		List<ConfigEntry> both = new ArrayList<>(serverWorld());
		both.addAll(clientWorld());
		for (ConfigWidgetRules.StandBlock card : ConfigWidgetRules.standBlocks(both, stands)) {
			card.groups().forEach(group -> group.entries().forEach(entry -> at.accept(entry.key(), card.standId() + "/" + group.path())));
			if (card.shared() != null) {
				card.shared().keys().forEach(key -> at.accept(key, card.standId() + "/shared"));
			}
		}
		return places;
	}

	private static void everyRowHasOneOwner() {
		for (StandConfigBindings.Stands stands : List.of(allStands(), StandConfigBindings.Stands.NONE)) {
			Map<String, List<String>> places = places(stands);
			List<ConfigEntry> both = new ArrayList<>(serverWorld());
			both.addAll(clientWorld());
			for (ConfigEntry entry : both) {
				List<String> at = places.getOrDefault(entry.key(), List.of());
				boolean shared = !at.isEmpty() && at.stream().allMatch(place -> place.endsWith("/shared"));
				check(at.size() == 1 || shared && at.size() == 2, "a row shows in one place, or on each Stand that shares it: " + entry.key() + " " + at);
				check(!at.contains("SERVER/other") && !at.contains("CLIENT/other"), "no row of these is left to Other: " + entry.key());
			}
		}
	}

	private static void theInterplaySwitchesAreSplitNotCopied() {
		Map<String, List<String>> places = places(allStands());
		Map<String, String> owners = Map.ofEntries(Map.entry("rapierContactResolve", "jojo_ripples:silver_chariot"),
				Map.entry("rapier_deflect", "jojo_ripples:silver_chariot"), Map.entry("rapier_hit", "jojo_ripples:silver_chariot"),
				Map.entry("rapier_block", "jojo_ripples:silver_chariot"), Map.entry("rapier_projectile", "jojo_ripples:silver_chariot"),
				Map.entry("sunRadius", "rotp_nextalbum:the_sun"), Map.entry("sun_light", "rotp_nextalbum:the_sun"),
				Map.entry("rhcp_water_field", "rotp_rhcp:rhcp"), Map.entry("purple_haze_light", "rotp_ph:purple_haze"),
				Map.entry("catch_rain_field", "rotp_ctr:catch_the_rainbow"), Map.entry("sheer_heart_heat", "rotp_zkq:killer_queen"));
		owners.forEach((leaf, stand) -> check(places.get("jojo_ripples/interplay." + leaf).equals(List.of(stand + "/interplay")),
				"a one-Stand interplay switch is on that Stand's card alone: " + leaf + " " + places.get("jojo_ripples/interplay." + leaf)));
		Section section = ConfigWidgetRules.sections(Side.SERVER, serverWorld(), allStands()).stream()
				.filter(candidate -> candidate.id().equals("interplay")).findFirst().orElseThrow();
		check(section.entries().stream().map(entry -> ConfigWidgetRules.leaf(entry.key())).toList().equals(INTERPLAY_GENERAL),
				"the sixteen general switches are the Gameplay page's interplay section, in its order: " + section.entries());
		check(ConfigWidgetRules.standBlocks(serverWorld(), allStands()).stream()
						.filter(card -> !List.of("jojo_ripples:silver_chariot").contains(card.standId().toString()))
						.filter(card -> card.standId().getNamespace().equals("jojo_ripples"))
						.allMatch(card -> card.shared() == null && card.keys().stream().noneMatch(key -> key.startsWith("jojo_ripples/"))),
				"no core Stand's card carries the interplay file");
		Map<String, List<String>> alone = places(StandConfigBindings.Stands.NONE);
		check(INTERPLAY_OWN.stream().allMatch(leaf -> alone.get("jojo_ripples/interplay." + leaf).equals(List.of("SERVER/interplay"))),
				"with its Stand not there, a one-Stand switch stays in the Gameplay page's interplay section");
	}

	private static void spinsRowsGoToSpinAndTheirOwnStands() {
		Map<String, List<String>> places = places(allStands());
		check(places.get("rotp_spin/steel_ball.rope.length").equals(List.of("SERVER/spin"))
						&& places.get("rotp_spin/compat.curios.enabled").equals(List.of("SERVER/spin")),
				"Spin's general rows are the Gameplay page's Spin section: " + places.get("rotp_spin/steel_ball.rope.length"));
		check(places.get("rotp_spin/compat.tusk.enabled").equals(List.of("rotp_t:tusk/spin_compat"))
						&& places.get("rotp_spin/compat.tusk.herbDurationTicks").equals(List.of("rotp_t:tusk/spin_compat"))
						&& places.get("rotp_spin/compat.d4c.enabled").equals(List.of("rotp_d4c:d4c/spin_compat")),
				"Spin's Tusk and D4C rows are on those Stands: " + places.get("rotp_spin/compat.tusk.enabled"));
		check(places.get("rotp_spin/ball_breaker.enabled").equals(List.of("rotp_spin:ball_breaker/rotp_spin/ball_breaker"))
						&& places.get("rotp_spin/ball_breaker.aging.speed").equals(List.of("rotp_spin:ball_breaker/rotp_spin/ball_breaker.aging")),
				"Ball Breaker keeps its own groups: " + places.get("rotp_spin/ball_breaker.aging.speed"));
		ConfigWidgetRules.StandBlock ballBreaker = ConfigWidgetRules.standBlocks(serverWorld(), allStands()).stream()
				.filter(card -> card.standId().equals(id("rotp_spin:ball_breaker"))).findFirst().orElseThrow();
		check(ballBreaker.keys().stream().allMatch(key -> key.startsWith("rotp_spin/ball_breaker.") || key.startsWith("@")),
				"Ball Breaker's card holds only Ball Breaker's rows: " + ballBreaker.keys());
		check(places.get("rotp_d4c/saintCorpse.spawnChance").equals(List.of("SERVER/sbr_world"))
						&& places.get("rotp_d4c/devilPalm.enabled").equals(List.of("SERVER/sbr_world"))
						&& places.get("rotp_d4c/loveTrain.mangaMode").equals(List.of("rotp_d4c:d4c/rotp_d4c/loveTrain"))
						&& places.get("rotp_d4c/parallelDimensions").equals(List.of("rotp_d4c:d4c/special")),
				"the Saint's Corpse and the Devil's Palm are the world's; D4C keeps its own: " + places.get("rotp_d4c/loveTrain.mangaMode"));
		Map<String, List<String>> alone = places(StandConfigBindings.Stands.NONE);
		check(alone.get("rotp_spin/compat.tusk.enabled").equals(List.of("SERVER/spin")) && alone.get("rotp_spin/ball_breaker.enabled").equals(List.of("SERVER/spin")),
				"without its Stands every Spin row is in the Spin section");
	}

	private static void theGratefulDeadAndNextAlbumRowsFindTheirOwners() {
		Map<String, List<String>> places = places(allStands());
		check(places.get("rotp_grateful_dead/Stand Settings.agingSpeedMultiplier").equals(List.of("rotp_nextalbum:the_grateful_dead/special")),
				"The Grateful Dead's rule is on its card, though its Stand keeps the Next Album id: "
						+ places.get("rotp_grateful_dead/Stand Settings.agingSpeedMultiplier"));
		check(places.get("rotp_grateful_dead/Stand Settings.agingAuraMistParticles").equals(List.of("rotp_nextalbum:the_grateful_dead/client_display")),
				"and its look in the card's client display group");
		check(places.get("rotp_nextalbum/Stand Settings.unyieldingForSoulUsers").equals(List.of("SERVER/stand")),
				"Next Album's general rule is the Gameplay page's, not on its three Stands: " + places.get("rotp_nextalbum/Stand Settings.unyieldingForSoulUsers"));
		check(places.get("rotp_nextalbum/Stand Settings.standResolveAura").equals(List.of("CLIENT/addon:rotp_nextalbum")),
				"Next Album's look for every Stand stays on the Client page");
		Map<String, List<String>> alone = places(new StandConfigBindings.Stands(allStands().server(), java.util.Set.of()));
		check(alone.get("rotp_grateful_dead/Stand Settings.agingAuraMistParticles").equals(List.of("CLIENT/addon:rotp_grateful_dead")),
				"a client row whose Stand the client has not got stays on the Client page");
	}

	private static void theCoresStandRulesJoinTheirStands() {
		Map<String, List<String>> places = places(allStands());
		Map<String, String> expected = Map.ofEntries(Map.entry("saveDestroyedBlocks", "jojo_ripples:crazy_diamond/blocks"),
				Map.entry("spawnCocoJumboTurtle", "jojo_ripples:mr_president/obtaining"),
				Map.entry("cocoJumboTurtleChance", "jojo_ripples:mr_president/obtaining"),
				Map.entry("goldExperienceLifeformExceptions", "jojo_ripples:gold_experience/special"),
				Map.entry("goldExperience.lifeformAllowUndead", "jojo_ripples:gold_experience/special"),
				Map.entry("lifeformReturn.fluids", "jojo_ripples:gold_experience/lifeform_return"),
				Map.entry("Stand settings.puppetOnPlayers", "jojo_ripples:hierophant_green/special"),
				Map.entry("phantomMomentLeadTicks", "rotp_zkq:killer_queen/client_display"),
				Map.entry("timeStopAnimation", "CLIENT/time_stop_client"),
				Map.entry("rejojo/Ripples of the Past Reworked.enableNewTSIcons", "CLIENT/time_stop_client"),
				Map.entry("rotp_time_stop_number/timestop_bar.colorPreset", "CLIENT/time_stop_client"),
				Map.entry("rejojo/Ripples of the Past Reworked.enableTSResolve", "jojo_ripples:the_world/special"),
				Map.entry("rotp_mwp/Settings.spawnBoy2Man", "jojo_ripples:boy_ii_man/obtaining"),
				Map.entry("rotp_mwp/Settings.mobChance", "SERVER/addon:rotp_mwp"),
				Map.entry("rotp_mih/aging.rate", "rotp_mih:made_in_heaven/rotp_mih/aging"),
				Map.entry("rotp_mih/Client config.skipUniverseCinematic", "rotp_mih:made_in_heaven/client_display"),
				Map.entry("rotp_echoes/client.voice", "CLIENT/addon:rotp_echoes"),
				Map.entry("lifeClassifierExceptions", "SERVER/world"), Map.entry("plantSpread", "SERVER/world"),
				Map.entry("hitStop", "CLIENT/effects"));
		expected.forEach((key, place) -> check(places.get(key).equals(List.of(place)), key + " shows at " + places.get(key) + ", not " + place));
		Map<String, List<String>> alone = places(StandConfigBindings.Stands.NONE);
		for (String key : List.of("saveDestroyedBlocks", "spawnCocoJumboTurtle", "cocoJumboTurtleChance", "goldExperienceLifeformExceptions",
				"goldExperience.lifeformAllowUndead", "lifeformReturn.fluids")) {
			check(alone.get(key).equals(List.of("SERVER/world")), "without its Stand a Stand's core rule stays in World: " + key + " " + alone.get(key));
		}
		check(alone.get("phantomMomentLeadTicks").equals(List.of("CLIENT/effects")), "and Killer Queen's lead time in Effects");
		check(alone.get("Stand settings.puppetOnPlayers").equals(List.of("SERVER/stand")), "and Hierophant Green's in the Stand section");
	}

	private static void resetAllLeavesAnotherPagesRowsOfASharedGroup() {
		List<ConfigEntry> entries = new ArrayList<>(serverWorld());
		List<String> changed = List.of("jojo_ripples/interplay.fire_light", "jojo_ripples/interplay.rapier_deflect", "saveDestroyedBlocks",
				"lifeClassifierExceptions", "@jojo_ripples:silver_chariot/obtainable");
		entries.replaceAll(entry -> changed.contains(entry.key())
				? new ConfigEntry(entry.key(), entry.group(), entry.side(), entry.kind(), entry.elementKind(), entry.defaultValue(),
						new JsonPrimitive(false), entry.bounds(), entry.listSize(), entry.choices(), entry.restart(), entry.synced(), entry.translationKey())
				: entry);
		FakeServer server = new FakeServer();
		ConfigEditSession session = new ConfigEditSession(server, List::of);
		session.open(0);
		server.answer(session, true, ConfigEditResult.ok(List.of()), entries);
		StandConfigBindings.Stands stands = allStands();
		int before = server.sent.size();
		check(session.resetAll(entry -> !ConfigWidgetRules.isOnStandsPage(entry, stands), null), "the Gameplay page has changes to reset");
		for (int i = 0; i < 10 && session.busy(); i++) {
			server.answer(session, true, ConfigEditResult.ok(List.of()), List.of());
		}
		List<FakeServer.Sent> sent = List.copyOf(server.sent.subList(before, server.sent.size()));
		check(sent.size() == 2 && sent.stream().allMatch(request -> request.operation() == Operation.RESET)
						&& java.util.Set.copyOf(sent.stream().map(FakeServer.Sent::key).toList())
								.equals(java.util.Set.of("jojo_ripples/interplay.fire_light", "lifeClassifierExceptions")),
				"Reset All on Gameplay resets its rows of a group a Stand shares one by one: " + sent);
		check(!server.wasSent("jojo_ripples/interplay.rapier_deflect") && !server.wasSent("saveDestroyedBlocks")
						&& session.pending("jojo_ripples/interplay.rapier_deflect") == null && session.pending("saveDestroyedBlocks") == null,
				"and never the rows on a Stand's card: " + sent);
	}

	private static void aStandCardsClientRowsAreTheClientsToEdit() {
		FakeServer server = new FakeServer();
		ConfigEditSession session = new ConfigEditSession(server, List::of);
		session.open(0);
		// a player who is not an operator: the server's rows are read only
		server.answer(session, false, ConfigEditResult.ok(List.of()), serverWorld());
		LocalStore client = new LocalStore(clientWorld());
		StandConfigBindings.Stands stands = allStands();
		StandConfigBindings.Stands cards = new StandConfigBindings.Stands(java.util.Set.of(), stands.client());
		StandsPageStore page = new StandsPageStore(session, client, entry -> ConfigWidgetRules.isOnStandsPage(entry, cards));
		List<String> keys = page.entries().stream().map(ConfigEntry::key).toList();
		check(keys.containsAll(List.of("phantomMomentLeadTicks", "rotp_grateful_dead/Stand Settings.agingAuraMistParticles",
						"rotp_mih/Client config.skipUniverseCinematic", "saveDestroyedBlocks"))
						&& !keys.contains("hitStop") && !keys.contains("timeStopAnimation") && !keys.contains("rotp_echoes/client.voice"),
				"the Stands page has the server's rows and the client's rows of a Stand's card, not the Client page's: " + keys);
		check(page.storeFor("phantomMomentLeadTicks") == client && page.storeFor("saveDestroyedBlocks") == session,
				"each row is read and written in its own store");
		check(page.access() == Access.READ_ONLY && page.storeFor("phantomMomentLeadTicks").access() == Access.EDITABLE,
				"a card's client rows stay editable where the server's are read only");
		int sentBefore = server.sent.size();
		check(page.set("phantomMomentLeadTicks", new JsonPrimitive(false)) && !client.entry("phantomMomentLeadTicks").value().getAsBoolean()
						&& server.sent.size() == sentBefore, "a card's client row is saved here, and nothing goes to the server");
		check(!page.set("saveDestroyedBlocks", new JsonPrimitive(false)), "a read-only server row takes no edit");
		ConfigWidgetRules.StandBlock killerQueen = ConfigWidgetRules.standBlocks(page.entries(), stands).stream()
				.filter(card -> card.standId().equals(id("rotp_zkq:killer_queen"))).findFirst().orElseThrow();
		check(killerQueen.groups().getFirst().path().equals(StandConfigBindings.CLIENT_DISPLAY)
						&& killerQueen.groups().getFirst().entries().stream().anyMatch(entry -> entry.key().equals("phantomMomentLeadTicks")),
				"the card's client display group comes first: " + killerQueen.groups());

		client.set("hitStop", new JsonPrimitive(false));
		check(page.resetAll(entry -> ConfigWidgetRules.isOnStandsPage(entry, stands), null)
						&& client.resets.equals(List.of("phantomMomentLeadTicks")) && !client.entry("hitStop").value().equals(new JsonPrimitive(true)),
				"Reset All on the Stands page resets the cards' client rows, never the Client page's: " + client.resets);
		client.set("phantomMomentLeadTicks", new JsonPrimitive(false));
		client.resets.clear();
		check(page.resetKeys(List.of("phantomMomentLeadTicks", "saveDestroyedBlocks"), null) && client.resets.equals(List.of("phantomMomentLeadTicks"))
						&& !server.wasSent("saveDestroyedBlocks"), "a card's reset sends each row to its own store: " + client.resets);
	}

	// the screen's own part, which needs the game: the Stands page reads both stores, and the Client page knows the Stands
	private static void theScreenGivesTheStandsPageBothStores() {
		String screen = compactSource("src/main/java/rotp/core/config/client/screen/ModConfigScreen.java");
		check(screen.contains("caseSTANDS->standsStore();") && screen.contains("newStandsPageStore(serverStore(),clientStore(),")
						&& screen.contains("returnnewStandConfigBindings.Stands(server,clientStands());"),
				"the Stands page's store is both stores, and every page knows the client's Stands");
		String rows = compactSource("src/main/java/rotp/core/config/client/screen/ConfigRowList.java");
		check(rows.contains("booleancanEdit=host.editable(key);") && !rows.contains("booleaneditable=host.editable()&&enabled;"),
				"a row asks whether it can be changed itself");
	}

	/**
	 * Reset All resets the rows its dialog listed. On the Stands page while the server was still loading, the dialog listed
	 * the cards' client rows; the server's answer came in behind it, and Reset All reset its changed Stand rows unseen. The
	 * screen's part, which needs the game: what the page would reset is worked out again on confirming, and when it is no
	 * longer what the dialog listed, only the listed rows are reset.
	 */
	private static void aResetAllResetsOnlyTheRowsItListed() {
		String screen = compactSource("src/main/java/rotp/core/config/client/screen/ModConfigScreen.java");
		check(screen.contains("List<String>modified=resettable(target,onPage);")
						&& screen.contains("Set<String>shown=Set.copyOf(modified);Predicate<ConfigEntry>listed=onPage.and(entry->shown.contains(entry.key()));")
						&& screen.contains("done->target.resetAll(resettable(target,onPage).equals(modified)?onPage:listed,done)")
						&& !screen.contains("done->target.resetAll(onPage,done)"),
				"Reset All resets the page only when the rows to reset are still the ones listed, else the listed rows");
		// the stores' part: the Stands page listed its cards' client rows while the server was loading
		FakeServer server = new FakeServer();
		ConfigEditSession session = new ConfigEditSession(server, List::of);
		session.open(0);
		LocalStore client = new LocalStore(clientWorld());
		StandConfigBindings.Stands stands = allStands();
		StandConfigBindings.Stands cards = new StandConfigBindings.Stands(java.util.Set.of(), stands.client());
		StandsPageStore page = new StandsPageStore(session, client, entry -> ConfigWidgetRules.isOnStandsPage(entry, cards));
		client.set("phantomMomentLeadTicks", new JsonPrimitive(false));
		java.util.function.Predicate<ConfigEntry> onPage = entry -> ConfigWidgetRules.isOnStandsPage(entry, stands);
		List<String> listed = page.entries().stream().filter(entry -> onPage.test(entry) && ConfigWidgetRules.isModified(entry))
				.map(ConfigEntry::key).toList();
		check(listed.equals(List.of("phantomMomentLeadTicks")), "premise: the dialog lists the card's client row: " + listed);
		List<ConfigEntry> rows = new ArrayList<>(serverWorld());
		rows.replaceAll(entry -> entry.key().equals("saveDestroyedBlocks")
				? new ConfigEntry(entry.key(), entry.group(), entry.side(), entry.kind(), entry.elementKind(), entry.defaultValue(),
						new JsonPrimitive(false), entry.bounds(), entry.listSize(), entry.choices(), entry.restart(), entry.synced(), entry.translationKey())
				: entry);
		server.answer(session, true, ConfigEditResult.ok(List.of()), rows);
		int sentBefore = server.sent.size();
		check(page.resetAll(onPage.and(entry -> listed.contains(entry.key())), null) && client.resets.equals(List.of("phantomMomentLeadTicks"))
						&& server.sent.size() == sentBefore,
				"the listed rows' reset leaves the server's row that came in behind the dialog: " + server.sent);
	}

	/**
	 * Closing waits for the server's last answer, as long as answers come: a request with none ends the wait with its notice
	 * (the session's own timeout), which keeps the screen open. A deadline from the first Esc left a long queue unsent, the
	 * new look waited only for the page's own store (none on the Client page), and an edit refused on its way out (a client
	 * file that cannot be saved) was told to a screen already gone. The screens' part, which needs the game.
	 */
	private static void closingWaitsForTheServersLastAnswer() {
		String classic = compactSource("src/main/java/rotp/core/config/client/screen/ClassicConfigScreen.java");
		String modern = compactSource("src/main/java/rotp/core/config/client/screen/ModConfigScreen.java");
		for (String screen : List.of(classic, modern)) {
			check(!screen.contains("closingSince") && screen.contains("if(serverStore!=null&&serverStore.busy()){closing=true;return;}leave();"),
					"closing waits for the server's store with no deadline of its own");
		}
		check(classic.contains("publicvoidonClose(){applyUnsavedChanges();//")
						&& classic.contains("booleanrefused=serverStore!=null&&readNotice(serverStore);if(clientStore!=null&&readNotice(clientStore)||refused){return;}")
						&& classic.contains("if(closing&&!serverStore().busy()){onClose();}")
						&& classic.contains("closing=false;setStatus(Component.translatable(notice.textKey(),notice.args().toArray()),true);returntrue;}returnfalse;"),
				"the classic look tells an edit refused on its way out and stays, and sends what was edited while it waited");
		check(modern.contains("list.sendUnsentEdits();}//")
						&& modern.contains("longnow=Util.getMillis();booleanrefused=serverStore!=null&&readNotice(serverStore,now);"
								+ "if(clientStore!=null&&readNotice(clientStore,now)||refused){return;}")
						&& modern.contains("if(closing&&(serverStore==null||!serverStore.busy())){onClose();}")
						&& modern.contains("refusedAt.put(notice.flashKey(),now);}}returnerror;}"),
				"the new look does the same, waiting for the server whichever page is open");
		// what bounds the wait: the session's own timeout of a request, whose error notice clears the screen's closing
		FakeServer server = new FakeServer();
		ConfigEditSession session = opened(server, true);
		session.set(RANGE, new JsonPrimitive(13));
		session.tick(2);
		check(session.busy() && session.takeNotice() == null, "a request on its way keeps the session busy");
		session.tick(1 + ConfigEditSession.ANSWER_TIMEOUT_MILLIS);
		ConfigStore.Notice notice = session.takeNotice();
		check(notice != null && notice.severity() == ConfigStore.Severity.ERROR, "a request with no answer ends in an error notice");
	}

	/**
	 * A card's reset whose client part cannot be saved answers with that failure, and its server part is not sent after it:
	 * the dialog was told the server's result, and the client's failure was lost.
	 */
	private static void aCardsResetStopsWhereTheClientsFileFails() {
		List<ConfigEntry> rows = new ArrayList<>(serverWorld());
		rows.replaceAll(entry -> entry.key().equals("saveDestroyedBlocks")
				? new ConfigEntry(entry.key(), entry.group(), entry.side(), entry.kind(), entry.elementKind(), entry.defaultValue(),
						new JsonPrimitive(false), entry.bounds(), entry.listSize(), entry.choices(), entry.restart(), entry.synced(), entry.translationKey())
				: entry);
		FakeServer server = new FakeServer();
		ConfigEditSession session = new ConfigEditSession(server, List::of);
		session.open(0);
		server.answer(session, true, ConfigEditResult.ok(List.of()), rows);
		LocalStore client = new LocalStore(clientWorld());
		StandConfigBindings.Stands stands = allStands();
		StandConfigBindings.Stands cards = new StandConfigBindings.Stands(java.util.Set.of(), stands.client());
		StandsPageStore page = new StandsPageStore(session, client, entry -> ConfigWidgetRules.isOnStandsPage(entry, cards));
		client.set("phantomMomentLeadTicks", new JsonPrimitive(false));
		client.refusal = Status.UNAVAILABLE;
		int sentBefore = server.sent.size();
		List<ConfigEditResult> told = new ArrayList<>();
		check(!page.resetKeys(List.of("phantomMomentLeadTicks", "saveDestroyedBlocks"), told::add) && server.sent.size() == sentBefore
						&& told.size() == 1 && told.getFirst().status() == Status.UNAVAILABLE,
				"a card's reset that fails in the client's file says so, and sends nothing to the server: " + told);
		told.clear();
		check(!page.resetAll(entry -> ConfigWidgetRules.isOnStandsPage(entry, stands), told::add) && server.sent.size() == sentBefore
						&& told.size() == 1 && told.getFirst().status() == Status.UNAVAILABLE,
				"so does Reset All on the Stands page: " + told);
		client.refusal = null;
		told.clear();
		check(page.resetKeys(List.of("phantomMomentLeadTicks", "saveDestroyedBlocks"), told::add) && server.wasSent("saveDestroyedBlocks")
						&& told.isEmpty(), "a client part that is saved lets the server's part go, whose answer is the one told");
	}

	private static String compactSource(String path) {
		try {
			return java.nio.file.Files.readString(java.nio.file.Path.of(System.getProperty("rotp.reset.root", "."), path)).replaceAll("\\s+", "");
		}
		catch (java.io.IOException unreadable) {
			throw new AssertionError("cannot read " + path, unreadable);
		}
	}

	/** The client's own store: saved at once, never pending. */
	private static final class LocalStore implements ConfigStore {
		private final Map<String, ConfigEntry> entries = new java.util.LinkedHashMap<>();
		private final List<String> resets = new ArrayList<>();
		// a file that cannot be saved: a reset answers with this
		private @Nullable Status refusal;

		LocalStore(List<ConfigEntry> entries) {
			entries.forEach(entry -> this.entries.put(entry.key(), entry));
		}

		@Override
		public Access access() {
			return Access.EDITABLE;
		}

		@Override
		public List<ConfigEntry> entries() {
			return List.copyOf(entries.values());
		}

		@Override
		public @Nullable ConfigEntry entry(String key) {
			return entries.get(key);
		}

		@Override
		public @Nullable JsonElement pending(String key) {
			return null;
		}

		@Override
		public boolean busy() {
			return false;
		}

		@Override
		public boolean set(String key, JsonElement value) {
			ConfigEntry entry = entries.get(key);
			if (entry == null) {
				return false;
			}
			entries.put(key, new ConfigEntry(key, entry.group(), entry.side(), entry.kind(), entry.elementKind(), entry.defaultValue(), value,
					entry.bounds(), entry.listSize(), entry.choices(), entry.restart(), entry.synced(), entry.translationKey()));
			return true;
		}

		@Override
		public boolean reset(String key) {
			ConfigEntry entry = entries.get(key);
			resets.add(key);
			return entry != null && set(key, entry.defaultValue());
		}

		@Override
		public boolean resetKeys(List<String> keys, @Nullable java.util.function.Consumer<ConfigEditResult> done) {
			if (refusal != null) {
				if (done != null) {
					done.accept(ConfigEditResult.error(refusal, keys.isEmpty() ? null : keys.getFirst()));
				}
				return false;
			}
			keys.forEach(this::reset);
			if (done != null) {
				done.accept(ConfigEditResult.ok(List.of()));
			}
			return true;
		}

		@Override
		public boolean resetAll(java.util.function.Predicate<ConfigEntry> onPage, @Nullable java.util.function.Consumer<ConfigEditResult> done) {
			return resetKeys(entries.values().stream().filter(entry -> onPage.test(entry) && ConfigWidgetRules.isModified(entry))
					.map(ConfigEntry::key).toList(), done);
		}

		@Override
		public void tick(long nowMillis) {}

		@Override
		public @Nullable Notice takeNotice() {
			return null;
		}
	}

	private static ConfigEntry addon(String key, Kind kind, JsonElement value, @Nullable Bounds bounds) {
		return new ConfigEntry(key, rotp.core.config.editor.AddonConfigKeys.group(key), Side.SERVER, kind, kind == Kind.LIST ? Kind.STRING : null,
				value, value, bounds, null, List.of(), Restart.NONE, false, null);
	}

	private static ConfigEditSession opened(FakeServer server, boolean canEdit) {
		ConfigEditSession session = new ConfigEditSession(server, List::of);
		session.open(0);
		check(session.access() == Access.LOADING && server.last().operation == Operation.READ, "opening must ask the server");
		server.answer(session, canEdit, ConfigEditResult.ok(List.of()), catalog());
		return session;
	}

	private static List<ConfigEntry> catalog() {
		return List.of(
				entry(RANGE, Kind.INTEGER, new JsonPrimitive(12), new Bounds(0, Integer.MAX_VALUE), List.of()),
				entry(DAMAGE, Kind.DECIMAL, new JsonPrimitive(1.0), new Bounds(0, 1), List.of()));
	}

	private static ConfigEntry entry(String key, Kind kind, JsonElement value, @Nullable Bounds bounds, List<String> choices) {
		int dot = key.lastIndexOf('.');
		return new ConfigEntry(key, dot < 0 ? "" : key.substring(0, dot), Side.SERVER, kind, kind == Kind.LIST ? Kind.STRING : null,
				value, value, bounds, null, choices, Restart.NONE, false, null);
	}

	private static Change change(String key, int before, int after) {
		return new Change(key, new JsonPrimitive(before), new JsonPrimitive(after), Restart.NONE);
	}

	// D-P14A-02: in the classic column the add-ons without a Stand (Ripples Reworked, Blood Bottle) were blank buttons
	private static void anAddonWithoutAStandShowsItsItemOrItsName() {
		check(ClassicConfigLayout.modMark(ClassicConfigLayout.CORE, true, true) == ClassicConfigLayout.ModMark.LOGO,
				"the core shows its logo");
		check(ClassicConfigLayout.modMark("rotp_test", true, true) == ClassicConfigLayout.ModMark.STAND,
				"a Stand add-on shows its first Stand");
		check(ClassicConfigLayout.modMark("rotp_bb", false, true) == ClassicConfigLayout.ModMark.ITEM,
				"Blood Bottle, with no Stand, shows its own item");
		check(ClassicConfigLayout.modMark("rejojo", false, false) == ClassicConfigLayout.ModMark.NAME,
				"Ripples Reworked, with neither, shows its name's letter");
		check(ClassicConfigLayout.nameMark("Ripples of the Past Reworked", "rejojo").equals("R"), "the name's first letter");
		check(ClassicConfigLayout.nameMark("[ripples] reworked", "rejojo").equals("R"),
				"the first letter, in capitals, past what is not one");
		check(ClassicConfigLayout.nameMark("\u8840\u74f6", "rotp_bb").equals("\u8840"), "a zh_cn name's first character");
		check(ClassicConfigLayout.nameMark(" - ", "rejojo").equals("R"), "a name with no letter takes the id's");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private static final class FakeServer implements ConfigEditSession.Transport {
		private record Sent(Operation operation, String key, @Nullable JsonElement value) {}

		private final List<Sent> sent = new ArrayList<>();
		private boolean world = true;
		private boolean channel = true;
		private long nextId;
		private long waitingId;
		private @Nullable Answer waiting;

		@Override
		public boolean hasWorld() {
			return world;
		}

		@Override
		public boolean supported() {
			return channel;
		}

		@Override
		public long send(Operation operation, String key, @Nullable JsonElement value) {
			sent.add(new Sent(operation, key, value));
			return ++nextId;
		}

		@Override
		public @Nullable Answer answer(long id) {
			return waitingId == id ? waiting : null;
		}

		Sent last() {
			return sent.getLast();
		}

		boolean wasSent(String key) {
			return sent.stream().anyMatch(request -> request.key.equals(key));
		}

		void answer(ConfigEditSession session, boolean canEdit, ConfigEditResult result, List<ConfigEntry> entries) {
			waitingId = nextId;
			waiting = new Answer(canEdit, result, entries);
			session.tick(1);
			waiting = null;
		}
	}
}
