package rotp.addons.spin.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.io.ParsingMode;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
import com.mojang.logging.LogUtils;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import org.slf4j.Logger;
import rotp.addons.spin.SpinAddon;

/** Until R774 the Spin Masters were Gyro teachers, and their settings had a section of that name in the same file. */
public final class SpinMasterOldSettings {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String OLD_SECTION = "gyro_teacher";

    private record Carried(ConfigValue<?> setting, Object r774Default) {}

    // R774 wrote its defaults into every file, so a value equal to them is nobody's choice.
    // uniqueRadius, villageSpawnChance and villageCheckIntervalTicks mean something else since and must not come back.
    private static final List<Carried> CARRIED = List.of(
            new Carried(SpinConfig.MASTER_NATURAL_SPAWN, true),
            new Carried(SpinConfig.MASTER_SPAWN_WEIGHT, 1),
            new Carried(SpinConfig.MASTER_BIOME_CATEGORIES, List.of("PLAINS", "SAVANNA")),
            new Carried(SpinConfig.MASTER_MIN_LIGHT, 9),
            new Carried(SpinConfig.MASTER_VILLAGE_SPAWN, true),
            new Carried(SpinConfig.MASTER_VILLAGE_BIOME_CATEGORIES, List.of("PLAINS", "SAVANNA", "DESERT")),
            new Carried(SpinConfig.MASTER_VILLAGE_RADIUS, 64.0),
            new Carried(SpinConfig.MASTER_VILLAGE_SPAWN_SPREAD, 8),
            new Carried(SpinConfig.MASTER_VILLAGE_SPAWN_ATTEMPTS, 8),
            new Carried(SpinConfig.MASTER_SPAWN_WITH_HORSE, true),
            new Carried(SpinConfig.MASTER_HORSE_OFFSET, 1.5));

    private SpinMasterOldSettings() {}

    /**
     * Copies what somebody had changed in the old section into the new one, where that does not have it yet. Call it
     * before the common settings are registered: as they load, the game takes the old section out of the file.
     */
    public static void migrate(Path configDirectory) {
        Path file = configDirectory.resolve(SpinAddon.MOD_ID + "-common.toml");
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            // The plain parse(String) loses the order of the settings, and the whole file is written back.
            CommentedConfig config = CommentedConfig.of(LinkedHashMap::new, TomlFormat.instance());
            new TomlParser().parse(Files.readString(file), config, ParsingMode.REPLACE);
            List<String> carried = carry(config);
            if (!carried.isEmpty()) {
                new TomlWriter().write(config, file, WritingMode.REPLACE_ATOMIC);
                LOGGER.info("Carried {} from {} into {} in {}", carried, OLD_SECTION,
                        SpinConfig.MASTER_NATURAL_SPAWN.getPath().getFirst(), file);
            }
        } catch (IOException | RuntimeException error) {
            LOGGER.warn("Could not carry the settings of {} over in {}", OLD_SECTION, file, error);
        }
    }

    private static List<String> carry(CommentedConfig config) {
        List<String> carried = new ArrayList<>();
        for (Carried entry : CARRIED) {
            List<String> path = entry.setting().getPath();
            Object written = config.get(List.of(OLD_SECTION, path.getLast()));
            if (written == null) {
                continue;
            }
            var spec = entry.setting().getSpec();
            // What R774 made of it as it loaded: a number out of range became the limit, a wrong type the default.
            Object old = spec.test(written) ? written : spec.correct(written);
            if (same(old, entry.r774Default())) {
                continue;
            }
            Object now = config.get(path);
            if (now == null) {
                config.set(path, old);
                carried.add(path.getLast());
            } else if (!same(now, old)) {
                LOGGER.info("{} is set already, so {} of {} is not carried over", String.join(".", path), old, OLD_SECTION);
            }
        }
        return carried;
    }

    // TOML has 64 as well as 64.0 for the same setting.
    private static boolean same(Object first, Object second) {
        return first instanceof Number a && second instanceof Number b
                ? a.doubleValue() == b.doubleValue() : first.equals(second);
    }
}
