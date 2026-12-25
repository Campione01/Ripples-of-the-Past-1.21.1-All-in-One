package rotp.core.config.client.screen;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.core.ConfigResetHooks;

/**
 * The Reset button of NeoForge's settings page, on the page of a ROTP mod, asks before it resets (the add-ons' settings
 * screens are NeoForge's ConfigurationScreen). Which pages it covers, that the hooks it hangs on are checked and a missing
 * one is said once in a fixed line, and that the sources and the text are in place. On the same pages a setting without a
 * tooltip shows no comment of its config file. The sources are read from
 * {@code rotp.config.reset.root} (the project directory by default), so that a mutant copy can be checked.
 */
public final class ConfigResetGuardSmokeTest {
	private static final Path ROOT = Path.of(System.getProperty("rotp.config.reset.root", "."));
	private static final String GUI = "src/main/java/rotp/core/mixin/client/gui/";

	private ConfigResetGuardSmokeTest() {}

	public static void main(String[] args) throws IOException {
		onlyRotpPagesAsk();
		everyHookPresentSaysNothing();
		aMissingHookIsNamed();
		theWarningLineIsFixed();
		theGuardAsksBeforeItResets();
		theMixinsAreRegisteredAndGatedByTheHooks();
		theFilesCommentStaysOffARotpPage();
		theTextIsInThreeLanguages();
		System.out.println("ConfigResetGuardSmokeTest passed");
	}

	private static void onlyRotpPagesAsk() {
		Set<String> addons = Set.of("rotp_theworldoverheaven", "rotp_cream");
		check(ConfigResetGuard.isRotp("jojo_ripples", id -> false), "the core's own page asks");
		check(ConfigResetGuard.isRotp("rotp_cream", addons::contains), "an add-on's page asks");
		check(!ConfigResetGuard.isRotp("sodium", addons::contains), "another mod's page is left alone");
		check(!ConfigResetGuard.isRotp("", addons::contains), "a page of no mod is left alone");
	}

	private static ClassNode section(boolean method, boolean button, boolean context) {
		ClassNode node = new ClassNode();
		if (method) node.methods.add(new MethodNode(4, "createResetButton", "()V", null, null));
		if (button) node.fields.add(new FieldNode(4, "resetButton", "Lnet/minecraft/client/gui/components/Button;", null, null));
		if (context) node.fields.add(new FieldNode(20, "context", "Ljava/lang/Object;", null, null));
		return node;
	}

	private static ClassNode list(boolean method) {
		ClassNode node = new ClassNode();
		if (method) node.methods.add(new MethodNode(4, "createResetButton", "()V", null, null));
		return node;
	}

	private static void everyHookPresentSaysNothing() {
		check(ConfigResetHooks.missing(section(true, true, true), list(true)).isEmpty(), "all hooks there: nothing is missing");
	}

	private static final String SECTION = "net/neoforged/neoforge/client/gui/ConfigurationScreen$ConfigurationSectionScreen";
	private static final String LIST = "net/neoforged/neoforge/client/gui/ConfigurationScreen$ConfigurationListScreen";
	private static final String PREFIX = "[jojo_ripples] hook unavailable: config-reset-confirm -> ";

	private static List<String> lines(ClassNode section, ClassNode list) {
		return ConfigResetHooks.missing(section, list).stream().map(ConfigResetHooks.Missing::line).toList();
	}

	private static void aMissingHookIsNamed() {
		check(lines(section(false, true, true), list(true)).equals(List.of(PREFIX + SECTION + "#createResetButton()V (method createResetButton()V)")),
				"the section's method: " + lines(section(false, true, true), list(true)));
		check(lines(section(true, false, true), list(true)).equals(List.of(
				PREFIX + SECTION + "#createResetButton()V (field resetButton:Lnet/minecraft/client/gui/components/Button;)")), "the section's button field");
		check(lines(section(true, true, false), list(true)).equals(List.of(PREFIX + SECTION + "#createResetButton()V (field context)")),
				"the section's context field");
		check(lines(section(true, true, true), list(false)).equals(List.of(PREFIX + LIST + "#createResetButton()V (method createResetButton()V)")),
				"the list's method");
		check(lines(null, null).equals(List.of(PREFIX + SECTION + "#createResetButton()V (class " + SECTION + ")",
				PREFIX + LIST + "#createResetButton()V (class " + LIST + ")")), "a class that is gone: " + lines(null, null));
		check(lines(section(false, false, false), list(false)).size() == 4, "each missing hook is a line of its own");
	}

	// the line every add-on's guard writes, which the hook registry's scan for "hook unavailable" finds
	private static void theWarningLineIsFixed() throws IOException {
		check(ConfigResetHooks.BRANCH.equals("config-reset-confirm"), "the branch the registry lists the hooks under");
		String line = lines(null, list(true)).getFirst();
		check(line.matches("\\[jojo_ripples\\] hook unavailable: config-reset-confirm -> [\\w/$]+#\\w+\\(\\)V \\(.+\\)"), "the fixed format: " + line);
		String hooks = read("src/main/java/rotp/core/core/ConfigResetHooks.java");
		check(hooks.contains("LOGGER.warn(\"{}\", lacking.line());"), "the line is logged as it is, once per missing hook");
	}

	private static void theGuardAsksBeforeItResets() throws IOException {
		String guard = read("src/main/java/rotp/core/config/client/screen/ConfigResetGuard.java");
		int ask = guard.indexOf("ResetConfirmation.ask(");
		int press = guard.indexOf("original::onPress");
		check(ask > 0 && press > ask && guard.indexOf("original.onPress()") < 0 && guard.indexOf("original::onPress", press + 1) < 0,
				"the original press runs only as the confirmed action");
		check(guard.contains("isRotp(access.rotp$context().modId())"), "only a ROTP mod's page is guarded");
		check(read(GUI + "ConfigSectionResetConfirmMixin.java").contains("ConfigResetGuard.guard(")
				&& read(GUI + "ConfigListResetConfirmMixin.java").contains("ConfigResetGuard.guard("), "both pages' Reset buttons are guarded");
	}

	private static void theMixinsAreRegisteredAndGatedByTheHooks() throws IOException {
		String json = read("src/main/resources/jojo_ripples.mixins.json");
		for (String name : List.of("ConfigSectionScreenAccessor", "ConfigSectionResetConfirmMixin", "ConfigListResetConfirmMixin",
				"ConfigSectionCommentMixin")) {
			check(json.contains("\"client.gui." + name + "\""), name + " is registered on the client");
		}
		String plugin = read("src/main/java/rotp/core/core/RipplesMixinConfigPlugin.java");
		check(plugin.contains("return ConfigResetHooks.present();") && plugin.contains("ResetConfirmMixin")
				&& plugin.contains("ConfigSectionCommentMixin"), "the plugin applies them only when the hooks are there");
	}

	private static void theFilesCommentStaysOffARotpPage() throws IOException {
		String mixin = read(GUI + "ConfigSectionCommentMixin.java");
		check(mixin.contains("ConfigResetGuard.isRotp(") && mixin.contains("method = \"getComment\""), "only a ROTP mod's page goes without the comment");
		try (InputStream page = ConfigResetGuardSmokeTest.class.getClassLoader().getResourceAsStream(SECTION + ".class")) {
			check(page != null, SECTION + " is not on the class path");
			ClassNode node = new ClassNode();
			new ClassReader(page).accept(node, ClassReader.SKIP_CODE);
			check(node.methods.stream().anyMatch(method -> method.name.equals("getComment")
					&& method.desc.equals("(Ljava/lang/String;)Ljava/lang/String;")), "NeoForge's settings page has no getComment(String)");
		}
	}

	private static void theTextIsInThreeLanguages() throws IOException {
		for (String locale : List.of("en_us", "zh_cn", "zh_tw")) {
			JsonObject lang = JsonParser.parseString(read("src/main/resources/assets/jojo_ripples/lang/" + locale + ".json")).getAsJsonObject();
			check(lang.has(ConfigResetGuard.TITLE) && !lang.get(ConfigResetGuard.TITLE).getAsString().isBlank(),
					locale + " lacks " + ConfigResetGuard.TITLE);
			check(!lang.has("jojo_ripples.config.neoforge_reset.confirm"), locale + " still explains the reset under its question");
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
