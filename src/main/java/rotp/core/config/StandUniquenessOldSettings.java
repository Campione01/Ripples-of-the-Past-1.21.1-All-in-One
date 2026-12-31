package rotp.core.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;

import org.slf4j.Logger;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.io.ParsingMode;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
import com.mojang.logging.LogUtils;

import rotp.core.core.JojoMod;

/** Until R778 the setting multiplayerMode said where two players may not share a Stand; now uniquePlayerStands says it alone. */
public final class StandUniquenessOldSettings {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final List<String> SECTION = List.of("Stand settings", "Stand uniqueness");
	private static final String OLD_MODE = "multiplayerMode";
	private static final String UNIQUE = "uniquePlayerStands";

	private StandUniquenessOldSettings() {}

	/**
	 * Whoever had turned the rule off by the old setting has it off. Call it before the common settings are registered: as
	 * they load, the game takes the old setting out of the file.
	 */
	public static void migrate(Path configDirectory) {
		Path file = configDirectory.resolve(JojoMod.MOD_ID + "-common.toml");
		if (!Files.isRegularFile(file)) {
			return;
		}
		try {
			// the plain parse(String) loses the order of the settings, and the whole file is written back
			CommentedConfig config = CommentedConfig.of(LinkedHashMap::new, TomlFormat.instance());
			new TomlParser().parse(Files.readString(file), config, ParsingMode.REPLACE);
			Object mode = config.get(in(OLD_MODE));
			if (mode instanceof String written && written.equalsIgnoreCase("NEVER")) {
				config.set(in(UNIQUE), false);
				config.remove(in(OLD_MODE));
				new TomlWriter().write(config, file, WritingMode.REPLACE_ATOMIC);
				LOGGER.info("{} was NEVER in {}: {} is off now", OLD_MODE, file, UNIQUE);
			}
		}
		catch (IOException | RuntimeException error) {
			LOGGER.warn("Could not carry {} over in {}", OLD_MODE, file, error);
		}
	}

	private static List<String> in(String setting) {
		return List.of(SECTION.get(0), SECTION.get(1), setting);
	}
}
