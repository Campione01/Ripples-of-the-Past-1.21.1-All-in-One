package rotp.addons.scarymonsters.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;

/**
 * NeoForge's ConfigurationScreen names the screen, each config file's section, every config level and every value
 * by translation key, and takes a value's tooltip from its ".tooltip" key; a missing key shows raw or in English.
 */
@GameTestHolder("scary_monsters_bleeding")
@PrefixGameTestTemplate(false)
public final class ScaryConfigScreenGameTests {
    private ScaryConfigScreenGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void everyConfigScreenEntryIsNamedInEveryShippedLanguage(GameTestHelper helper) {
        // the screen lists every file the addon registers (common and client), each under its own section
        List<ModConfig> configs = ModConfigs.getModConfigs(ScaryMonstersAddon.MOD_ID);
        helper.assertTrue(!configs.isEmpty(), "Scary Monsters registers no config file");
        Set<String> keys = new LinkedHashSet<>();
        for (ModConfig config : configs) {
            keys.addAll(screenKeys(ScaryMonstersAddon.MOD_ID, config));
        }
        helper.assertTrue(keys.contains("scary_monsters.configuration.dragonFormDamageReduction")
                        && keys.contains("scary_monsters.configuration.dinosaurizedTeeth"),
                "The config spec walk missed a value of the " + configs.size() + " config files: " + keys);
        List<String> locales = shippedLocales(ScaryMonstersAddon.MOD_ID);
        helper.assertTrue(locales.containsAll(List.of("en_us", "zh_cn", "zh_tw")),
                "The shipped languages were not found: " + locales);
        for (String locale : locales) {
            JsonObject lang = lang(ScaryMonstersAddon.MOD_ID, locale);
            for (String key : keys) {
                helper.assertTrue(lang.has(key) && !lang.get(key).getAsString().isBlank()
                                && !lang.get(key).getAsString().equals(key),
                        locale + " has no text for the config screen key " + key);
            }
        }
        helper.succeed();
    }

    static Set<String> screenKeys(String modId, ModConfig config) {
        ModConfigSpec spec = (ModConfigSpec) config.getSpec();
        Set<String> keys = new LinkedHashSet<>();
        keys.add(modId + ".configuration.title");
        String section = modId + ".configuration.section." + config.getFileName()
                .replaceAll("[^a-zA-Z0-9]+", ".").replaceFirst("^\\.", "").replaceFirst("\\.$", "")
                .toLowerCase(Locale.ENGLISH);
        keys.add(section);
        keys.add(section + ".title");
        collect(modId, spec, spec.getSpec(), List.of(), keys);
        return keys;
    }

    private static void collect(String modId, ModConfigSpec spec, UnmodifiableConfig level, List<String> path,
            Set<String> keys) {
        for (Map.Entry<String, Object> entry : level.valueMap().entrySet()) {
            List<String> entryPath = new ArrayList<>(path);
            entryPath.add(entry.getKey());
            if (entry.getValue() instanceof ModConfigSpec.ValueSpec value) {
                String key = value.getTranslationKey() != null ? value.getTranslationKey()
                        : modId + ".configuration." + entry.getKey();
                keys.add(key);
                if (value.getComment() != null && !value.getComment().isBlank()) {
                    keys.add(key + ".tooltip");
                }
            }
            else if (entry.getValue() instanceof UnmodifiableConfig child) {
                String levelKey = spec.getLevelTranslationKey(entryPath);
                String key = levelKey != null ? levelKey : modId + ".configuration." + entry.getKey();
                keys.add(key);
                String comment = spec.getLevelComment(entryPath);
                if (comment != null && !comment.isBlank()) {
                    keys.add(key + ".tooltip");
                }
                collect(modId, spec, child, entryPath, keys);
            }
        }
    }

    private static List<String> shippedLocales(String modId) {
        Path dir = ModList.get().getModFileById(modId).getFile().findResource("assets", modId, "lang");
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".json"))
                    .map(name -> name.substring(0, name.length() - ".json".length())).sorted().toList();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not list the " + modId + " languages", e);
        }
    }

    private static JsonObject lang(String modId, String locale) {
        Path path = ModList.get().getModFileById(modId).getFile()
                .findResource("assets", modId, "lang", locale + ".json");
        try {
            return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + modId + " " + locale, e);
        }
    }
}
