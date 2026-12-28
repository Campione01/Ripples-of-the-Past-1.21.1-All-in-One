package rotp.addons.lonesomeme;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.lonesomeme.client.LonesomeHudRules;

/**
 * R774: the rope gauge shows only with a rope out, right of the hotbar and under the subtitles; the detached arm leaves
 * pick-block to the body; a blocked destination has its refusal in every language.
 */
@GameTestHolder(LonesomeMeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LonesomeHudGameTests {
    private static final List<String> LOCALES = List.of("en_us", "zh_cn", "zh_tw", "ru_ru");

    private LonesomeHudGameTests() {}

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 20)
    public static void theRopeGaugeKeepsClearOfVanillasHud(GameTestHelper helper) {
        helper.assertTrue(!LonesomeHudRules.gaugeShown(true, false), "the gauge shows with no rope out");
        helper.assertTrue(LonesomeHudRules.gaugeShown(true, true) && !LonesomeHudRules.gaugeShown(false, true),
                "the gauge follows the rope and the Stand");
        for (int width = 320; width <= 960; width++) {
            int left = LonesomeHudRules.gaugeLeft(width);
            int right = left + LonesomeHudRules.gaugeWidth(width);
            helper.assertTrue(left >= width / 2 + 91 + 6 + 18 && right <= width,
                    "at GUI width " + width + " the gauge spans " + left + " to " + right
                            + ", over the hotbar, its attack indicator or past the edge");
        }
        helper.assertTrue(LonesomeHudRules.LABEL_FROM_BOTTOM < LonesomeHudRules.SUBTITLES_BOTTOM_FROM_BOTTOM
                        && LonesomeHudRules.BAR_FROM_BOTTOM < LonesomeHudRules.LABEL_FROM_BOTTOM,
                "the gauge reaches up into the subtitles");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 20)
    public static void theArmTakesClicksAndABlockedDestinationIsExplained(GameTestHelper helper) {
        helper.assertTrue(!LonesomeHudRules.cancelsClick(false, true, true), "the arm takes pick-block");
        helper.assertTrue(LonesomeHudRules.cancelsClick(false, true, false), "the arm lets attack and use through");
        helper.assertTrue(LonesomeHudRules.cancelsClick(true, false, true), "travel lets pick-block through");
        for (String locale : LOCALES) {
            helper.assertTrue(lang(locale).has("jojo.message.action_condition.lonesome_me_destination_blocked"),
                    locale + " lacks the blocked-destination refusal");
        }
        helper.succeed();
    }

    private static JsonObject lang(String locale) {
        Path path = ModList.get().getModFileById(LonesomeMeAddon.MOD_ID).getFile()
                .findResource("assets", LonesomeMeAddon.MOD_ID, "lang", locale + ".json");
        try {
            return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + locale, e);
        }
    }
}
