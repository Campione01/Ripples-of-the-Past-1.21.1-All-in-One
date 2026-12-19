package rotp.core.client.ui;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.impl.npc.rps.RockPaperScissorsGame.Pick;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * R774 player audit, the screens and texts of the core outside the follower and lifeform panels: the wheel's reach mark,
 * the tutorial toast's wrapping, the canon rank line, rock-paper-scissors, the pose screens, the explorer map, and the
 * texts that lost their development and 1.16 words. Package-private rules are reached by reflection.
 */
public final class PlayerAuditUiSmokeTest {
	private static final Map<String, Runnable> CHECKS = new LinkedHashMap<>();
	private static final List<String> LOCALES = List.of("en_us", "zh_tw", "zh_cn");

	static {
		CHECKS.put("verifyWheel", PlayerAuditUiSmokeTest::verifyWheel);
		CHECKS.put("verifyTutorialToast", PlayerAuditUiSmokeTest::verifyTutorialToast);
		CHECKS.put("verifyCanonRank", PlayerAuditUiSmokeTest::verifyCanonRank);
		CHECKS.put("verifyRockPaperScissors", PlayerAuditUiSmokeTest::verifyRockPaperScissors);
		CHECKS.put("verifyRockPaperScissorsInput", PlayerAuditUiSmokeTest::verifyRockPaperScissorsInput);
		CHECKS.put("verifyPoses", PlayerAuditUiSmokeTest::verifyPoses);
		CHECKS.put("verifyExplorerMap", PlayerAuditUiSmokeTest::verifyExplorerMap);
		CHECKS.put("verifyTexts", PlayerAuditUiSmokeTest::verifyTexts);
	}

	private PlayerAuditUiSmokeTest() {}

	public static void main(String[] args) {
		List<String> names = args.length == 0 ? List.copyOf(CHECKS.keySet()) : List.of(args);
		for (String name : names) {
			Runnable check = CHECKS.get(name);
			if (check == null) {
				throw new IllegalArgumentException("no check " + name);
			}
			check.run();
			System.out.println("PASS " + name);
		}
	}

	// P-CORE-03/04: the wheel draws its own texture, and a dotted line marks where the pointer passes to the add-on's arc
	private static void verifyWheel() {
		List<int[]> dots = WheelReachCue.dots(200, 150, 1.0F, 3);
		check(dots.size() > 2, "the reach line has no dots");
		for (int[] dot : dots) {
			double distance = Math.hypot(dot[0] - 200, dot[1] - 150);
			check(Math.abs(distance - WheelExtraRowRules.REACH_RADIUS) <= 1.5, "a dot off the reach line: " + distance);
		}
		check(WheelReachCue.dots(200, 150, 1.0F, 0).isEmpty(), "a reach line without an arc");
		String wheel = squash(source("client/ui/AbilitySelectionWheel.java"));
		check(!wheel.contains("ResourceLocationtexture=DEFAULT_TEXTURE;") && wheel.contains("WheelReachCue.dots("),
				"the wheel hides its texture behind a local default, or draws no reach line");
	}

	// P-CORE-15: a long tutorial line wraps and the toast grows by whole lines
	private static void verifyTutorialToast() {
		String type = "rotp.core.client.ui.tutorial_toast.TutorialToast";
		check(intCall(type, "heightFor", 1) == 32 && intCall(type, "heightFor", 2) == 32 && intCall(type, "heightFor", 3) == 43
				&& intCall(type, "heightFor", 4) == 54, "the toast does not grow by whole lines");
		check(intField(type, "MAX_LINES") == 4, "the toast keeps another number of lines");
	}

	// P-CORE-16: the canon panel's rank says it is the original's rank, not the live stats
	private static void verifyCanonRank() {
		String key = (String) staticField("rotp.core.client.ui.CanonStandPanels", "CANON_RANK_KEY");
		check("jojo_ripples.stand_stat.canon_rank".equals(key), "the canon rank line key");
		for (String locale : LOCALES) {
			check(lang(locale).has(key), locale + " misses " + key);
		}
		check(squash(source("client/ui/CanonStandPanels.java")).contains("lines.add(Component.translatable(CANON_RANK_KEY)"),
				"the rank's tooltip does not carry the line");
	}

	// P-CORE-17..19, R775 the 1.16 window again: a pick is the 18 pixel button under the mouse, the window keeps the
	// decided rounds a match can have, and the history's words name its icons on hover
	private static void verifyRockPaperScissors() {
		String type = "rotp.core.client.ui.screen_jojomenu.RockPaperScissorsScreen";
		Class<?>[] at = { int.class, int.class, int.class, int.class };
		check("ROCK".equals(String.valueOf(call(type, "pickAt", at, 10, 20, 10, 20)))
				&& "ROCK".equals(String.valueOf(call(type, "pickAt", at, 10, 20, 27, 37)))
				&& "PAPER".equals(String.valueOf(call(type, "pickAt", at, 10, 20, 28, 20)))
				&& "SCISSORS".equals(String.valueOf(call(type, "pickAt", at, 10, 20, 63, 30))),
				"a pick's button does not pick it");
		check(call(type, "pickAt", at, 10, 20, 64, 20) == null && call(type, "pickAt", at, 10, 20, 9, 20) == null
				&& call(type, "pickAt", at, 10, 20, 20, 38) == null && call(type, "pickAt", at, 10, 20, 20, 19) == null,
				"the mouse beside the picks picks one");
		check(intCall(type, "firstShownRound", 3) == 0 && intCall(type, "firstShownRound", 8) == 4,
				"the window does not keep the last four decided rounds");
		for (String locale : LOCALES) {
			JsonObject lang = lang(locale);
			for (String key : List.of("jojo.rps.history_row", "jojo.rps.cheat_button.mind_read", "jojo.rps.cheat_button.force_rock",
					"jojo.rps.round", "jojo.rps.current_picks", "jojo.rps.opponent_leaning", "jojo.rps.your_thoughts_visible")) {
				check(lang.has(key), locale + " misses " + key);
			}
		}
		check("贏".equals(lang("zh_tw").get("jojo.rps.result.win").getAsString()), "zh_tw says a win as a win");
	}

	// R775 UI review 2, 05/06/09/14: the arrow keys choose a pick and Enter makes it while the chat line is empty; a click on
	// the window never reaches the chat under it; only the left button's release makes a pick; a sent line is the first
	// that Up brings back
	private static void verifyRockPaperScissorsInput() {
		String type = "rotp.core.client.ui.screen_jojomenu.RockPaperScissorsScreen";
		Class<?>[] step = { Pick.class, int.class };
		int right = 262;
		int left = 263;
		check(call(type, "keyStep", step, null, right) == Pick.ROCK && call(type, "keyStep", step, null, left) == Pick.SCISSORS
				&& call(type, "keyStep", step, Pick.ROCK, right) == Pick.PAPER
				&& call(type, "keyStep", step, Pick.PAPER, right) == Pick.SCISSORS
				&& call(type, "keyStep", step, Pick.SCISSORS, right) == Pick.ROCK
				&& call(type, "keyStep", step, Pick.ROCK, left) == Pick.SCISSORS
				&& call(type, "keyStep", step, Pick.SCISSORS, left) == Pick.PAPER,
				"Left and Right do not step through the picks round the row");
		check(call(type, "keyStep", step, Pick.ROCK, 65) == null && call(type, "keyStep", step, null, 257) == null,
				"a key other than Left and Right steps the picks");
		Class<?>[] on = { int.class, int.class, double.class, double.class };
		check((Boolean) call(type, "onWindow", on, 100, 50, 100.0, 50.0)
				&& (Boolean) call(type, "onWindow", on, 100, 50, 272.9, 178.9)
				&& !(Boolean) call(type, "onWindow", on, 100, 50, 99.9, 60.0)
				&& !(Boolean) call(type, "onWindow", on, 100, 50, 273.0, 60.0)
				&& !(Boolean) call(type, "onWindow", on, 100, 50, 150.0, 49.9)
				&& !(Boolean) call(type, "onWindow", on, 100, 50, 150.0, 179.0), "the window's 173 x 129 rectangle");
		String screen = squash(source("client/ui/screen_jojomenu/RockPaperScissorsScreen.java"));
		String click = body(screen, "publicbooleanmouseClicked(doublemouseX,doublemouseY,intbutton){");
		check(click.substring(0, click.indexOf("}")).contains("if(!onWindow(") && click.contains(squash("if (!onWindow(windowX, windowY, mouseX, mouseY)) { return super.mouseClicked(mouseX, mouseY, button); }"
				+ " if (((ChatScreenSuggestionsAccessor) this).jojo_ripples$commandSuggestions().mouseClicked(mouseX, mouseY, button)) {"
				+ " return true; }")) && click.contains(squash("cheatButton.mouseClicked(mouseX, mouseY, button); } return true; }")),
				"a click on the window reaches the chat under it");
		check(body(screen, "publicbooleanmouseReleased(doublemouseX,doublemouseY,intbutton){")
				.startsWith(squash("if (button != 0) { return super.mouseReleased(mouseX, mouseY, button); } Pick clicked = pickClicked;")),
				"another button's release makes or drops the left button's pick");
		String keys = body(screen, "publicbooleankeyPressed(intkeyCode,intscanCode,intmodifiers){");
		int picks = keys.indexOf(squash("if (picking() && input.getValue().isEmpty()) { Pick stepped = keyStep(keyPick, keyCode);"));
		int chat = keys.indexOf(squash("if (enter) { handleChatInput(input.getValue(), true);"));
		check(picks >= 0 && chat > picks && keys.contains(squash("if (enter && keyPick != null) { sendPick(keyPick);")),
				"the picks have no keys before the chat line takes them");
		int history = keys.indexOf(squash("moveInHistory(minecraft.gui.getChat().getRecentChat().size());"));
		check(history > chat && history < keys.indexOf("returnsuper.keyPressed("), "Up after a sent line skips it");
	}

	// the method's body from its opening brace on, as squashed source
	private static String body(String squashed, String head) {
		int at = squashed.indexOf(head);
		check(at >= 0, "no " + head);
		return squashed.substring(at + head.length());
	}

	// P-CORE-22: the pose key closes the pose screen (an unbound one never does); the pose chat list shows its arrows
	private static void verifyPoses() {
		// a KeyMapping loads GLFW, which this JavaExec has no natives for: the key rule is read from the source
		String screen = squash(source("mechanics/jojopose/client/JojoPoseScreen.java"));
		check(screen.contains(squash("static boolean isPoseKey(KeyMapping key, int keyCode, int scanCode) {"
				+ " return !key.isUnbound() && key.matches(keyCode, scanCode); }")),
				"only a bound pose key that matches the press closes the pose screen");
		String press = screen.substring(screen.indexOf(squash("public boolean keyPressed(int keyCode, int scanCode, int modifiers) {")));
		check(press.startsWith(squash("public boolean keyPressed(int keyCode, int scanCode, int modifiers) {"
				+ " if (isPoseKey(JojoPoseKey.KEY, keyCode, scanCode)) { onClose(); return true; }")),
				"the pose key does not close the pose screen before anything else takes it");
		String chat = "rotp.core.mechanics.jojopose.client.JojoPoseChatUI";
		Class<?>[] cue = { int.class, int.class, int.class };
		boolean[] top = (boolean[]) call(chat, "scrollCues", cue, 0, 5, 8);
		boolean[] bottom = (boolean[]) call(chat, "scrollCues", cue, 3, 5, 8);
		boolean[] all = (boolean[]) call(chat, "scrollCues", cue, 0, 5, 5);
		check(!top[0] && top[1] && bottom[0] && !bottom[1] && !all[0] && !all[1], "the pose list's arrows");
		// R775: each pose list holds its chat screen, so a closed chat must leave both lists or it is never collected
		check(squash(source("mechanics/jojopose/client/JojoPoseChatUI.java")).contains(
				squash("@SubscribeEvent public static void forgetClosedScreen(ScreenEvent.Closing event) {")),
				"nothing takes a closed chat screen out of the pose lists");
		Screen closed = new Screen(Component.empty()) {};
		Map<Object, Object> columns = staticMap(chat, "COLUMNS");
		Map<Object, Object> classic = staticMap(chat, "CLASSIC_COLUMNS");
		columns.put(closed, closed);
		classic.put(closed, closed);
		call(chat, "forgetClosedScreen", new Class<?>[] { ScreenEvent.Closing.class }, new ScreenEvent.Closing(closed));
		check(!columns.containsKey(closed) && !classic.containsKey(closed),
				"a closed chat screen stays in the pose lists: plain " + columns.containsKey(closed)
						+ ", classic " + classic.containsKey(closed));
	}

	@SuppressWarnings("unchecked")
	private static Map<Object, Object> staticMap(String type, String name) {
		try {
			Field field = Class.forName(type).getDeclaredField(name);
			field.setAccessible(true);
			return (Map<Object, Object>) field.get(null);
		}
		catch (ReflectiveOperationException exception) {
			throw new AssertionError(type + "#" + name, exception);
		}
	}

	// P-CORE-23: the map's icons are named, and the coordinate hover gives the value really used
	private static void verifyExplorerMap() {
		String type = "rotp.core.mechanics.explorer_map_creation.client.ExplorerMapScreen";
		Class<?>[] args = { String.class, int.class };
		check(call(type, "differingEffective", args, "12", 12) == null, "a value used as typed is shown again");
		check(Integer.valueOf(20).equals(call(type, "differingEffective", args, "12", 20))
				&& Integer.valueOf(5).equals(call(type, "differingEffective", args, "x", 5)), "the value used is not shown");
		Component name = (Component) call(type, "iconName", new Class<?>[] { ResourceLocation.class },
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "hamon_temple"));
		check(name.getContents() instanceof TranslatableContents contents
				&& contents.getKey().equals("jojo_ripples.map_icon.jojo_ripples.hamon_temple")
				&& "Hamon temple".equals(contents.getFallback()), "an icon is named by its id");
		for (String locale : LOCALES) {
			JsonObject lang = lang(locale);
			for (String key : List.of("jojo_ripples.map_icon.jojo_ripples.hamon_temple",
					"jojo_ripples.map_icon.jojo_ripples.pillarman_temple", "jojo_ripples.explorer_map.back",
					"jojo_ripples.explorer_map.range", "jojo_ripples.explorer_map.effective")) {
				check(lang.has(key), locale + " misses " + key);
			}
		}
	}

	// P-CORE-02, P-TS-04, P-CORE-21: no development or 1.16 words left; Mr. President's names as the series gives them
	private static void verifyTexts() {
		for (String locale : LOCALES) {
			JsonObject lang = lang(locale);
			for (String key : List.of("jojo_ripples.key.stand_mode", "jojo_ripples.key.stand_mode.desc")) {
				String text = lang.get(key).getAsString();
				check(!text.contains("WIP") && !text.contains("In development") && !text.contains("§o")
						&& !text.contains("開發中") && !text.contains("开发中"), locale + " " + key + ": " + text);
			}
			for (String key : List.of("jojo.config.timeStopTempCancelOpenerTicks", "jojo.config.timeStopTempCancelOpenerTicks.hover",
					"jojo_ripples.config.option.ownerMovementMode.legacy_sprint_float")) {
				check(!lang.get(key).getAsString().contains("1.16"), locale + " " + key + " names 1.16");
			}
			check(lang.has("item.jojo_ripples.mr_president_master_key.hint"), locale + " misses the master key hint");
		}
		check(!lang("zh_tw").get("jojo.config.timeStopTempCancelOpenerTicks").getAsString().contains("『"),
				"a setting's label is not a named move");
		check(lang("en_us").get("item.jojo_ripples.mr_president_master_key.hint").getAsString().contains("Insert Key"),
				"the master key hint does not name the Insert Key");
	}

	private static Object call(String type, String name, Class<?>[] parameters, Object... args) {
		try {
			Method method = Class.forName(type).getDeclaredMethod(name, parameters);
			method.setAccessible(true);
			return method.invoke(null, args);
		}
		catch (ReflectiveOperationException exception) {
			throw new AssertionError(type + "#" + name, exception);
		}
	}

	private static int intCall(String type, String name, int value) {
		return (Integer) call(type, name, new Class<?>[] { int.class }, value);
	}

	private static Object staticField(String type, String name) {
		try {
			Field field = Class.forName(type).getDeclaredField(name);
			field.setAccessible(true);
			return field.get(null);
		}
		catch (ReflectiveOperationException exception) {
			throw new AssertionError(type + "." + name, exception);
		}
	}

	private static int intField(String type, String name) {
		return (Integer) staticField(type, name);
	}

	private static JsonObject lang(String locale) {
		Reader reader = new InputStreamReader(PlayerAuditUiSmokeTest.class.getClassLoader()
				.getResourceAsStream("assets/jojo_ripples/lang/" + locale + ".json"), StandardCharsets.UTF_8);
		try (reader) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	private static String source(String relative) {
		try {
			return Files.readString(Path.of("src", "main", "java", "rotp", "core").resolve(relative));
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	private static String squash(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
