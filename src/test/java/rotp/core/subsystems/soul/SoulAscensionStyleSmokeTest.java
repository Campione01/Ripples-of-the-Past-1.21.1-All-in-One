package rotp.core.subsystems.soul;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.SoulAscensionStyle;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.config.editor.client.ClientConfigEditor;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.subsystems.soul.client.SoulCloudGlowSmokeTest;
import rotp.core.subsystems.soul.client.SoulDescentQuadsSmokeTest;
import rotp.core.subsystems.soul.client.SoulFormSmokeTest;
import rotp.core.subsystems.soul.client.SoulOwnViewThreadsSmokeTest;
import rotp.core.subsystems.soul.client.SoulPackLateSmokeTest;
import rotp.core.subsystems.soul.client.SoulSlantedQuadsSmokeTest;
import rotp.core.subsystems.soul.client.real.SoulRealSmokeTest;

/** The setting that picks the golden ascension's look: realistic by default, kept in the settings file, on the Effects page. */
public final class SoulAscensionStyleSmokeTest {
	private static final String KEY = "soulAscensionStyle";

	private SoulAscensionStyleSmokeTest() {}

	public static void run() throws IOException {
		setting();
		row();
		// the slanted path, the way it takes, its clouds' and light's geometry and the body's pose
		SoulAscensionMotionSmokeTest.run();
		// the soul descent, whose look by default is the player's choice made here
		SoulDescentSmokeTest.run();
		// the pixel look's clouds melting into light as they fade
		SoulCloudGlowSmokeTest.run();
		// the pixel look along the slanted path, and the soul's body posed on it
		SoulSlantedQuadsSmokeTest.run();
		SoulFormSmokeTest.run();
		// a descent's clouds and light, which hang right over the body as before
		SoulDescentQuadsSmokeTest.run();
		// the pixel look's threads left out of the dying player's own view
		SoulOwnViewThreadsSmokeTest.run();
		// the pixel look's light under a shader pack, drawn after the pack's final image
		SoulPackLateSmokeTest.run();
		// the realistic look's parts that run without a GPU, its fallback among them
		SoulRealSmokeTest.run();
	}

	public static void main(String[] args) throws IOException {
		run();
		System.out.println("Soul ascension style: the default, the settings file and the Effects row checked");
	}

	private static void setting() throws IOException {
		check(SoulAscensionStyle.DEFAULT == SoulAscensionStyle.REALISTIC
				&& new ClientModSettings.Settings().soulAscensionStyle == SoulAscensionStyle.REALISTIC,
				"the golden ascension takes the realistic look by default (owner, 12-31)");
		Path dir = Files.createTempDirectory("rotp-soul-style");
		try {
			check(read(dir, "{\"soulAscensionStyle\":\"PIXEL\",\"standFadeAtCamera\":true}") == SoulAscensionStyle.PIXEL,
					"the pixel look, once chosen, is kept in the settings file");
			check(read(dir, "{\"soulAscensionStyle\":\"PIXEL\"}") == SoulAscensionStyle.REALISTIC,
					"the pixel look of a file from before the realistic default gives way to it");
			check(read(dir, "{\"soulAscensionStyle\":\"REALISTIC\"}") == SoulAscensionStyle.REALISTIC,
					"the realistic look is kept in the settings file");
			check(read(dir, "{\"soulAscensionStyle\":\"PAINTED\"}") == SoulAscensionStyle.REALISTIC,
					"an unknown look reads as the realistic one");
			check(read(dir, "{\"soulAscensionStyle\":null}") == SoulAscensionStyle.REALISTIC, "a missing look reads as the realistic one");
			check(read(dir, "{}") == SoulAscensionStyle.REALISTIC, "a file from before the setting reads as the realistic look");
		}
		finally {
			try (var files = Files.list(dir)) {
				for (Path file : files.toList()) {
					Files.deleteIfExists(file);
				}
			}
			Files.deleteIfExists(dir);
		}
	}

	private static void row() {
		List<ConfigEntry> client = ClientConfigEditor.catalog().stream().filter(ConfigWidgetRules::isCore).toList();
		ConfigEntry entry = client.stream().filter(candidate -> candidate.key().equals(KEY)).findFirst().orElse(null);
		check(entry != null, "the settings screen has no row for " + KEY);
		check(entry.kind() == Kind.ENUM && entry.choices().equals(List.of("PIXEL", "REALISTIC"))
				&& "REALISTIC".equals(entry.defaultValue().getAsString()) && ConfigWidgetRules.isShown(entry),
				"the row offers " + entry.choices() + " with " + entry.defaultValue() + " as its default, shown "
						+ ConfigWidgetRules.isShown(entry) + "; expected PIXEL and REALISTIC, REALISTIC, shown");
		String section = ConfigWidgetRules.sections(Side.CLIENT, client).stream()
				.filter(candidate -> candidate.entries().contains(entry)).map(ConfigWidgetRules.Section::id).findFirst().orElse(null);
		check("effects".equals(section), "the row is in the section " + section + ", not Effects");
		check(ConfigWidgetRules.labelKey(entry).equals("jojo_ripples.config.client." + KEY)
				&& ConfigWidgetRules.optionKey(entry, "PIXEL").equals("jojo_ripples.config.option." + KEY + ".pixel")
				&& ConfigWidgetRules.optionKey(entry, "REALISTIC").equals("jojo_ripples.config.option." + KEY + ".realistic"),
				"the row's text keys are " + ConfigWidgetRules.labelKey(entry) + ", " + ConfigWidgetRules.optionKey(entry, "PIXEL")
						+ ", " + ConfigWidgetRules.optionKey(entry, "REALISTIC") + "; LANG-REQUESTS names other keys");
	}

	private static SoulAscensionStyle read(Path dir, String json) throws IOException {
		File file = dir.resolve("settings.json").toFile();
		Files.writeString(file.toPath(), json, StandardCharsets.UTF_8);
		return ClientModSettings.readDetached(file).soulAscensionStyle;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
