package rotp.addons.yellowtemperance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
import com.mojang.logging.LogUtils;

final class YellowTemperanceClientPreferences {
    private YellowTemperanceClientPreferences() {}

    // Common config correction removes the old client section when the new spec loads.
    static void migrate(Path directory) {
        Path common = directory.resolve(YellowTemperanceAddon.MOD_ID + "-common.toml");
        Path client = directory.resolve(YellowTemperanceAddon.MOD_ID + "-client.toml");
        if (!Files.isRegularFile(common)) {
            return;
        }
        try {
            TomlParser parser = new TomlParser();
            var old = parser.parse(Files.readString(common));
            if (!old.contains("client")) {
                return;
            }
            var current = Files.exists(client) ? parser.parse(Files.readString(client)) : CommentedConfig.inMemory();
            if (copyMissing(old, current)) {
                new TomlWriter().write(current, client, WritingMode.REPLACE_ATOMIC);
            }
        }
        catch (IOException | RuntimeException error) {
            LogUtils.getLogger().warn("Could not import Yellow Temperance client preferences from {}", common, error);
        }
    }

    static boolean copyMissing(UnmodifiableConfig old, CommentedConfig current) {
        boolean changed = false;
        for (String key : List.of("client.enableFoodBarOverlay", "client.enableAppleSkinIntegration",
                "client.showMangaSlime")) {
            Object value = old.get(key);
            if (value instanceof Boolean && !current.contains(key)) {
                current.set(key, value);
                changed = true;
            }
        }
        return changed;
    }
}
