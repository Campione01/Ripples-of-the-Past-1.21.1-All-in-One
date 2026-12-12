package rotp.addons.thefool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.thefool.client.SandHudLayout;

/** R774 P-FOOL-01/03: when the sand HUD shows, how it counts the armor down, and the clone and shortage texts. */
@GameTestHolder(TheFoolAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TheFoolHudGameTests {
    private static final List<String> LOCALES = List.of("en_us", "zh_cn", "zh_tw", "ru_ru");

    private TheFoolHudGameTests() {}

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void sandHudHidesInCreativeAndCountsStartedSeconds(GameTestHelper helper) {
        helper.assertTrue(SandHudLayout.shown(true, false) && !SandHudLayout.shown(true, true)
                        && !SandHudLayout.shown(false, false), "the sand HUD shows in Creative or to a non-owner");
        helper.assertTrue(!SandHudLayout.full(false) && SandHudLayout.full(true),
                "before the summon the HUD is not just the sand count and bar");
        for (Map.Entry<Integer, Integer> tick : Map.of(0, 0, 1, 1, 19, 1, 20, 1, 21, 2, 200, 10).entrySet()) {
            helper.assertTrue(SandHudLayout.seconds(tick.getKey()) == tick.getValue(),
                    tick.getKey() + " armor ticks show " + SandHudLayout.seconds(tick.getKey()) + " s");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void cloneNamesAndShortagesReadPlainly(GameTestHelper helper) {
        for (String locale : LOCALES) {
            JsonObject lang = lang(locale);
            for (String clone : List.of("sand_clone_animal", "sand_clone_animal_attack", "sand_clone_player",
                    "sand_clone_player_attack")) {
                for (String prefix : List.of("action.rotp_the_fool.", "rotp_the_fool.ability.")) {
                    if (!lang.has(prefix + clone)) {
                        continue;
                    }
                    String name = lang.get(prefix + clone).getAsString();
                    helper.assertTrue(!name.contains(") (") && !name.contains("）（"),
                            locale + " " + prefix + clone + " stacks brackets: " + name);
                }
            }
            String shortage = "rotp_the_fool.message.not_enough_sand_for";
            helper.assertTrue(lang.has(shortage) && lang.get(shortage).getAsString().contains("%s"),
                    locale + " has no ability sand shortage line");
        }
        helper.assertTrue(lang("zh_tw").get("rotp_the_fool.message.not_enough_stamina").getAsString().contains("耐力"),
                "zh_tw calls stamina something other than the core does");
        helper.succeed();
    }

    private static JsonObject lang(String locale) {
        Path path = ModList.get().getModFileById(TheFoolAddon.MOD_ID).getFile()
                .findResource("assets", TheFoolAddon.MOD_ID, "lang", locale + ".json");
        try {
            return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + locale, e);
        }
    }
}
