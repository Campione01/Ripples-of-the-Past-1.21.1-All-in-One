package rotp.core.config.client.screen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Bounds;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.ConfigEntry.Restart;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.config.editor.client.ConfigWidgetRules;

/**
 * R775: Cream's void ball lasts Integer.MAX_VALUE ticks by default, and the settings screen wrote its value and its
 * default as "107374182.35 s". A number from a hundred million up, of a setting whose maximum is that large too (the
 * range line's and the number boxes' rule, ConfigWidgetRules.noLimitValue), reads "No limit" wherever
 * PaperUi.valueText writes a value.
 */
public final class ConfigNoLimitSmokeTest {
	private static int checks;

	private ConfigNoLimitSmokeTest() {}

	public static void main(String[] args) throws IOException {
		verifyRule();
		verifyWiring();
		System.out.println("Config no limit smoke test passed (" + checks + " checks: the void ball's duration and its "
				+ "default, the hundred million line, settings with a real maximum, the value text's wiring).");
	}

	private static void verifyRule() {
		ConfigEntry voidBall = number("rotp_cream/voidBall.duration", Kind.INTEGER, new JsonPrimitive(Integer.MAX_VALUE),
				new Bounds(1, Integer.MAX_VALUE));
		require(ConfigNoLimit.reads(voidBall, voidBall.value()) && ConfigNoLimit.reads(voidBall, voidBall.defaultValue()),
				"the void ball's duration and its default read as a number");
		// a value parsed from the server's answer
		require(ConfigNoLimit.reads(voidBall, JsonParser.parseString("2147483647")), "a value read from JSON reads as a number");
		require(ConfigNoLimit.reads(voidBall, new JsonPrimitive(100_000_000))
						&& !ConfigNoLimit.reads(voidBall, new JsonPrimitive(99_999_999))
						&& !ConfigNoLimit.reads(voidBall, new JsonPrimitive(6000)),
				"the line is not at a hundred million, or a time a player sets reads \"No limit\"");
		ConfigEntry decimal = number("rotp_x/budget", Kind.DECIMAL, new JsonPrimitive(5e8), new Bounds(0, 1e9));
		require(ConfigNoLimit.reads(decimal, decimal.value()) && !ConfigNoLimit.reads(decimal, new JsonPrimitive(1.5)),
				"a decimal goes by the same line");
		// a maximum below the line is a real one: its value is a number to read, however large
		ConfigEntry bounded = number("rotp_x/memory", Kind.INTEGER, new JsonPrimitive(99_999_999), new Bounds(0, 99_999_999));
		ConfigEntry unbounded = number("rotp_x/free", Kind.DECIMAL, new JsonPrimitive(5e8), null);
		ConfigEntry color = number("rotp_x/auraColor", Kind.INTEGER, new JsonPrimitive(0xFFFFFF), new Bounds(0, 0xFFFFFF));
		require(!ConfigNoLimit.reads(bounded, bounded.value()) && !ConfigNoLimit.reads(unbounded, unbounded.value())
						&& !ConfigNoLimit.reads(color, color.value()),
				"a setting with a real maximum, or none known, reads \"No limit\"");
		require(ConfigWidgetRules.noUpperLimit(voidBall) && ConfigWidgetRules.noUpperLimit(decimal)
						&& !ConfigWidgetRules.noUpperLimit(bounded) && !ConfigWidgetRules.noUpperLimit(unbounded),
				"the range line's rule is not a maximum of a hundred million or more");
		ConfigEntry toggle = new ConfigEntry("rotp_x/enabled", "rotp_x", Side.SERVER, Kind.BOOLEAN, null,
				new JsonPrimitive(true), new JsonPrimitive(true), new Bounds(0, 1e9), null, List.of(), Restart.NONE, false, null);
		require(!ConfigNoLimit.reads(toggle, toggle.value()) && !ConfigNoLimit.reads(voidBall, new JsonPrimitive("2147483647"))
						&& !ConfigNoLimit.reads(voidBall, null),
				"a value that is no number reads \"No limit\"");
	}

	private static void verifyWiring() throws IOException {
		String paper = compact("src/main/java/rotp/core/config/client/screen/PaperUi.java");
		int text = paper.indexOf("staticComponentvalueText(ConfigEntryentry,JsonElementvalue){");
		require(text >= 0 && paper.startsWith("if(ConfigNoLimit.reads(entry,value)){returnComponent.translatableWithFallback("
				+ "ConfigNoLimit.TEXT,\"Nolimit\");}", text + "staticComponentvalueText(ConfigEntryentry,JsonElementvalue){"
				.length()), "the value text does not write \"No limit\" first");
		require(ConfigNoLimit.TEXT.equals("jojo_ripples.config.screen.no_limit"), "the text's key moved");
		// one rule for the value text, the range line and the number boxes (R775 merge of the UI and settings lanes)
		String own = compact("src/main/java/rotp/core/config/client/screen/ConfigNoLimit.java");
		require(own.contains("&&ConfigWidgetRules.noLimitValue(entry,value);") && !own.contains("1e8")
						&& !own.contains("bounds()") && !own.contains("getAsDouble"),
				"the value text keeps a no-limit line of its own");
		require(compact("src/main/java/rotp/core/config/client/screen/ConfigTooltips.java")
						.contains("lines.add(Component.translatable(TEXT+\"default\",PaperUi.valueText(entry,entry.defaultValue())));")
						&& compact("src/main/java/rotp/core/config/client/screen/ConfigRowList.java")
								.contains("PaperUi.valueText(entry,entry.defaultValue())"),
				"the default's line does not go by the value text");
	}

	private static ConfigEntry number(String key, Kind kind, JsonElement value, Bounds bounds) {
		return new ConfigEntry(key, key.substring(0, key.indexOf('/')), Side.SERVER, kind, null, value, value, bounds, null,
				List.of(), Restart.NONE, false, null);
	}

	private static String compact(String path) throws IOException {
		return Files.readString(Path.of(System.getProperty("user.dir")).resolve(path)).replaceAll("\\s+", "");
	}

	private static void require(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
