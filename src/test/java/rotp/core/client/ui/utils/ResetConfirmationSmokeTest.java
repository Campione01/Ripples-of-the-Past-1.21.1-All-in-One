package rotp.core.client.ui.utils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * A reset that cannot be undone asks first: the Reset Controls button of the control scheme tab and the Stand Aura FX
 * Reset button, through {@link ResetConfirmation}, and the settings screen's own resets, through its confirm screen.
 * The sources are read from {@code rotp.reset.root} (the project directory by default), so that a mutant copy can be checked.
 */
public final class ResetConfirmationSmokeTest {
	private static final Path ROOT = Path.of(System.getProperty("rotp.reset.root", "."));
	private static final String CONTROLS = "src/main/java/rotp/core/client/ui/screen_jojomenu/ControlSchemeScreen.java";
	private static final String AURA = "src/main/java/rotp/core/powersystem/standpower/client_screens/StandDisplaySettingsScreen.java";
	private static final String CONFIG = "src/main/java/rotp/core/config/client/screen/ModConfigScreen.java";
	private static final String CONFIRM_SCREEN = "src/main/java/rotp/core/client/ui/utils/ResetConfirmScreen.java";
	private static final String LANG = "src/main/resources/assets/jojo_ripples/lang/";

	private ResetConfirmationSmokeTest() {}

	public static void main(String[] args) throws IOException {
		pressingAsksAndResetsNothing();
		confirmingResetsOnce();
		cancellingChangesNothing();
		theControlSchemeButtonAsksFirst();
		theAuraButtonAsksFirst();
		theSettingsScreenResetsStayBehindTheirConfirmScreen();
		escapeIsACancel();
		theDialogTextIsInThreeLanguages();
		System.out.println("ResetConfirmationSmokeTest passed");
	}

	private static void pressingAsksAndResetsNothing() {
		Dialog dialog = new Dialog();
		int[] resets = new int[1];
		ResetConfirmation.ask(dialog, () -> resets[0]++);
		check(dialog.shown == 1, "a press shows the question once");
		check(resets[0] == 0, "a press alone resets nothing");
	}

	private static void confirmingResetsOnce() {
		Dialog dialog = new Dialog();
		int[] resets = new int[1];
		ResetConfirmation.ask(dialog, () -> resets[0]++);
		dialog.answer.accept(true);
		check(resets[0] == 1, "a yes resets");
		dialog.answer.accept(true);
		dialog.answer.accept(false);
		check(resets[0] == 1, "the answer counts once: " + resets[0]);
	}

	private static void cancellingChangesNothing() {
		Dialog dialog = new Dialog();
		int[] resets = new int[1];
		ResetConfirmation.ask(dialog, () -> resets[0]++);
		dialog.answer.accept(false);
		dialog.answer.accept(true);
		check(resets[0] == 0, "a no resets nothing, and a late yes does not count: " + resets[0]);
	}

	private static void theControlSchemeButtonAsksFirst() throws IOException {
		String source = read(CONTROLS);
		int button = source.indexOf("Component.translatable(\"jojo.screen.edit_hud_layout.reset\")");
		int reset = source.indexOf("AllControlSchemes.reset(");
		check(button >= 0 && reset > button && source.indexOf("AllControlSchemes.reset(", reset + 1) < 0,
				"the Reset Controls button resets once, after its label");
		String between = source.substring(button, reset);
		check(between.contains("ResetConfirmation.ask(") && between.contains("new ResetConfirmScreen("),
				"the button asks through the confirm screen before it resets");
		check(between.contains("edit_hud_layout.reset.title") && between.contains("edit_hud_layout.reset.confirm"),
				"the question says what is reset and what happens");
	}

	private static void theAuraButtonAsksFirst() throws IOException {
		String source = read(AURA);
		int button = source.indexOf("\"jojo_ripples.stand_display.aura_reset\"");
		int reset = source.indexOf(".resetParameters()");
		check(button >= 0 && reset > button && source.indexOf(".resetParameters()", reset + 1) < 0,
				"the Aura FX Reset button resets once, after its label");
		String between = source.substring(button, reset);
		check(between.contains("ResetConfirmation.ask(") && between.contains("new PaperConfirmScreen("),
				"the Aura FX button asks through the paper confirm card before it resets");
		check(between.contains("aura_reset.title") && between.contains("aura_reset.confirm"),
				"the Aura FX question says what is reset and what happens");
	}

	// the screen's Reset all, a section's reset and the Defaults button open a screen that resets on its confirm button only
	private static void theSettingsScreenResetsStayBehindTheirConfirmScreen() throws IOException {
		String source = read(CONFIG);
		check(source.contains("resetText, button -> confirmResetAll())"), "Reset all opens the confirm screen");
		for (String call : List.of("target.resetAll(", "target.resetKeys(")) {
			int at = source.indexOf(call);
			check(at > 0 && source.indexOf(call, at + 1) < 0 && source.substring(Math.max(0, at - 20), at).contains("done ->"),
					call + " runs only from the confirm screen's callback");
		}
		int preset = source.indexOf("session.resetPreset(");
		check(preset > 0 && source.substring(Math.max(0, preset - 200), preset).contains("done ->"),
				"the Defaults button's reset runs only from the confirm screen's callback");
		String diff = read("src/main/java/rotp/core/config/client/screen/ConfigDiffScreen.java");
		int run = diff.indexOf("confirm.accept(");
		check(run > 0 && diff.indexOf("confirm.accept(", run + 1) < 0 && diff.contains("button -> runConfirm()"),
				"the diff screen confirms from its confirm button alone");
	}

	private static void escapeIsACancel() throws IOException {
		String source = read(CONFIRM_SCREEN);
		check(source.contains("shouldCloseOnEsc() {\n\t\treturn true;") && source.contains("onClose() {\n\t\tdone.accept(false);"),
				"Esc closes the confirm screen as a no");
	}

	private static void theDialogTextIsInThreeLanguages() throws IOException {
		List<String> keys = List.of("jojo.screen.edit_hud_layout.reset.title", "jojo.screen.edit_hud_layout.reset.confirm",
				"jojo_ripples.stand_display.aura_reset.title", "jojo_ripples.stand_display.aura_reset.confirm");
		for (String locale : List.of("en_us", "zh_cn", "zh_tw")) {
			JsonObject lang = JsonParser.parseString(read(LANG + locale + ".json")).getAsJsonObject();
			for (String key : keys) {
				check(lang.has(key) && !lang.get(key).getAsString().isBlank(), locale + " lacks " + key);
			}
		}
	}

	private static final class Dialog implements ResetConfirmation.Dialog {
		int shown;
		Consumer<Boolean> answer;

		@Override
		public void show(Consumer<Boolean> answer) {
			shown++;
			this.answer = answer;
		}
	}

	private static String read(String path) throws IOException {
		return Files.readString(ROOT.resolve(path));
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
