package rotp.addons.tusk.gametest;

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
import rotp.addons.tusk.TuskAddon;

/** The settings call each move by the name its skill shows, and every ACT skin's text is the base text. */
@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskTextGameTests {
    private static final String CONFIG = "rotp_t.configuration.";
    // the move names on the skill bar, and the older words the settings used for the same moves
    private static final Map<String, List<String>> RETIRED = Map.of(
            "zh_tw", List.of("指甲彈", "空氣刃", "指甲抓擊", "洞", "釘刺"),
            "zh_cn", List.of("指甲弹", "空气刃", "指甲抓击", "洞", "钉刺"));
    private static final List<String> SKINS = List.of("tusk", "tusk_act_2", "tusk_act_3", "tusk_act_4");

    private TuskTextGameTests() {}

    @GameTest(template = "empty", batch = "tusk_text", timeoutTicks = 20)
    public static void chineseSettingsUseTheSkillNames(GameTestHelper helper) {
        for (Map.Entry<String, List<String>> locale : RETIRED.entrySet()) {
            JsonObject lang = lang("lang", locale.getKey());
            for (String key : lang.keySet()) {
                if (!key.startsWith(CONFIG) && !key.startsWith("rotp_t.ability.")) {
                    continue;
                }
                String text = lang.get(key).getAsString();
                for (String word : locale.getValue()) {
                    helper.assertTrue(!text.contains(word), locale.getKey() + " " + key + " still says " + word);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "tusk_text", timeoutTicks = 20)
    public static void actSkinsCarryTheBaseText(GameTestHelper helper) {
        for (String locale : List.of("en_us", "zh_cn", "zh_tw", "ru_ru")) {
            JsonObject base = lang("lang", locale);
            for (String skin : SKINS) {
                helper.assertTrue(base.equals(lang("stand_skins/" + skin + "/assets/rotp_t/lang", locale)),
                        skin + " " + locale + " differs from the base text");
            }
        }
        helper.succeed();
    }

    private static JsonObject lang(String folder, String locale) {
        String[] parts = ("assets/rotp_t/" + folder + "/" + locale + ".json").split("/");
        Path path = ModList.get().getModFileById(TuskAddon.MOD_ID).getFile().findResource(parts);
        try {
            return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + folder + " " + locale, e);
        }
    }
}
