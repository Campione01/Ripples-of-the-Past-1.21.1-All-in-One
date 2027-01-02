package rotp.addons.twoh;

import java.nio.charset.StandardCharsets;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.config.editor.CommonConfigEditor;

/** A server file with old defaults that are wrong by now gets the new ones once; a chosen value stays. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOldServerFileGameTests {
    private static final List<String> LIMITS = List.of("maxWorldRulesPerUser", "maxWorldRulesPerDimension", "maxUniverseRules");
    private static final List<Integer> OLD_DEFAULTS = List.of(3, 32, 8);

    private TwohOldServerFileGameTests() {}

    @GameTest(template = "empty", batch = "twoh_old_server_file")
    public static void oldRuleLimitsAreRaisedOnceAndChosenOnesStay(GameTestHelper helper) {
        ModConfig registered = ModConfigs.getModConfigs(TheWorldOverHeavenAddon.MOD_ID).stream()
                .filter(config -> config.getSpec() == TwohConfig.SERVER).findFirst().orElseThrow();
        ILoadedConfig original = registered.getLoadedConfig();
        try {
            check(helper, OLD_DEFAULTS, List.of(-1, -1, -1));
            check(helper, List.of(5, 32, 0), List.of(5, -1, 0));
        } finally {
            TwohConfig.SERVER.acceptConfig(original);
        }
        var shown = CommonConfigEditor.entries().stream().map(entry -> entry.key()).filter(key -> key.startsWith("rotp_twoh/")).toList();
        helper.assertTrue(shown.contains("rotp_twoh/maxWorldRulesPerUser") && !shown.contains("rotp_twoh/worldRuleLimitsVersion"),
                "The settings screen must show the limits and not the mark that they were raised");
        helper.succeed();
    }

    /** From when the Corpse had ten parts: ten keep nothing that takes all eleven, unless somebody chose it so. */
    @GameTest(template = "empty", batch = "twoh_old_server_file")
    public static void whatTenPartsGaveIsMovedToTheWholeCorpseOnce(GameTestHelper helper) {
        ModConfig registered = ModConfigs.getModConfigs(TheWorldOverHeavenAddon.MOD_ID).stream()
                .filter(config -> config.getSpec() == TwohConfig.SERVER).findFirst().orElseThrow();
        ILoadedConfig original = registered.getLoadedConfig();
        var mod = ModList.get().getModContainerById(TheWorldOverHeavenAddon.MOD_ID).orElseThrow();
        try {
            ModConfig server = memoryFile(mod);
            var file = server.getLoadedConfig();
            file.config().clear();
            TwohConfig.SERVER.correct(file.config());
            file.config().set("worldRuleLimitsVersion", 1);
            writeTen(file);
            file.config().set("maxUniverseRules", 8);
            TwohConfig.SERVER.acceptConfig(file);
            mod.acceptEvent(new ModConfigEvent.Loading(server));
            helper.assertValueEqual(List.copyOf(TwohConfig.EROSION_TIER_PARTS.get()), List.of(1, 4, 11), "the steps of erosion");
            helper.assertValueEqual(TwohConfig.markDurationTicks(10), 30_720L * 20, "a mark with ten parts");
            helper.assertValueEqual(TwohConfig.markDurationTicks(11), Long.MAX_VALUE, "a mark with every part");
            helper.assertValueEqual(TwohConfig.MAX_UNIVERSE_RULES.get(), 8, "a limit chosen since the first step");

            writeTen(file);
            TwohConfig.SERVER.acceptConfig(file);
            mod.acceptEvent(new ModConfigEvent.Reloading(server));
            mod.acceptEvent(new ModConfigEvent.Loading(server));
            helper.assertValueEqual(List.copyOf(TwohConfig.EROSION_TIER_PARTS.get()), List.of(1, 4, 10), "steps chosen after the update");
            helper.assertValueEqual(TwohConfig.markDurationTicks(10), Long.MAX_VALUE, "a duration chosen after the update");
        } finally {
            TwohConfig.SERVER.acceptConfig(original);
        }
        helper.succeed();
    }

    private static void writeTen(ILoadedConfig file) {
        file.config().set("erosionTierParts", List.of(1, 4, 10));
        file.config().set("markDuration10Seconds", -1);
    }

    private static void check(GameTestHelper helper, List<Integer> old, List<Integer> expected) {
        var mod = ModList.get().getModContainerById(TheWorldOverHeavenAddon.MOD_ID).orElseThrow();
        ModConfig server = memoryFile(mod);
        ILoadedConfig file = server.getLoadedConfig();
        file.config().clear();
        write(file, old);
        TwohConfig.SERVER.correct(file.config());
        TwohConfig.SERVER.acceptConfig(file);
        mod.acceptEvent(new ModConfigEvent.Loading(server));
        helper.assertValueEqual(limits(), expected, "limits read from a file that holds " + old);
        helper.assertValueEqual(LIMITS.stream().map(file.config()::getInt).toList(), expected, "limits saved to a file that held " + old);

        write(file, OLD_DEFAULTS);
        TwohConfig.SERVER.acceptConfig(file);
        mod.acceptEvent(new ModConfigEvent.Reloading(server));
        mod.acceptEvent(new ModConfigEvent.Loading(server));
        helper.assertValueEqual(limits(), OLD_DEFAULTS, "limits chosen after the update");
    }

    private static List<Integer> limits() {
        return List.of(TwohConfig.MAX_WORLD_RULES_PER_USER.get(), TwohConfig.MAX_WORLD_RULES_PER_DIMENSION.get(), TwohConfig.MAX_UNIVERSE_RULES.get());
    }

    private static void write(ILoadedConfig file, List<Integer> values) {
        for (int index = 0; index < LIMITS.size(); index++) file.config().set(LIMITS.get(index), values.get(index));
    }

    /** It has no path and a tracker of its own, so that no test's settings reach the server's own file. */
    private static ModConfig memoryFile(ModContainer mod) {
        var file = new ConfigTracker().registerConfig(ModConfig.Type.SERVER, TwohConfig.SERVER, mod, "rotp_twoh-gametest.toml");
        ConfigTracker.acceptSyncedConfig(file, "memory = true".getBytes(StandardCharsets.UTF_8));
        return file;
    }
}
