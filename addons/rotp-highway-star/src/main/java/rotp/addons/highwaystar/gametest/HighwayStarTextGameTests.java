package rotp.addons.highwaystar.gametest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.highwaystar.HighwayStarAddon;
import rotp.addons.highwaystar.client.TrackingGrid;
import rotp.addons.highwaystar.room.HighwayStarRoomService;

/** Room text quotes no number the code can change apart from it; the tracking grid reaches its last row. */
@GameTestHolder(HighwayStarAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HighwayStarTextGameTests {
    private static final List<String> LOCALES = List.of("en_us", "zh_cn", "zh_tw", "ru_ru", "uk_ua");
    private static final List<String> DESCRIPTIONS = List.of("jojo_ripples.skill.highway_star_room.desc",
            "action.highwaystar.highway_star_room.desc", "highwaystar.ability.highway_star_room.desc");

    private HighwayStarTextGameTests() {}

    @GameTest(template = "empty", templateNamespace = HighwayStarAddon.MOD_ID, timeoutTicks = 20)
    public static void roomDescriptionsQuoteOnlyThePlacementRange(GameTestHelper helper) {
        String range = String.valueOf((int) HighwayStarRoomService.PLACEMENT_RANGE);
        Pattern number = Pattern.compile("\\d+");
        for (String locale : LOCALES) {
            JsonObject lang = lang(locale);
            for (String key : DESCRIPTIONS) {
                helper.assertTrue(lang.has(key), locale + " names " + key);
                Matcher found = number.matcher(lang.get(key).getAsString());
                while (found.find()) {
                    helper.assertTrue(found.group().equals(range),
                            locale + " " + key + " quotes " + found.group() + ", which the code does not own here");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HighwayStarAddon.MOD_ID, timeoutTicks = 20)
    public static void trackingGridScrollsToItsLastPartialRow(GameTestHelper helper) {
        int tile = 20;
        int step = 24;
        int view = 95;
        for (int columns = 1; columns <= 8; columns++) {
            for (int count = 0; count <= 60; count++) {
                int rows = (count + columns - 1) / columns;
                int lastBottom = rows == 0 ? 0 : (rows - 1) * step + tile;
                int max = TrackingGrid.maxScroll(count, columns, tile, step, view);
                helper.assertTrue(lastBottom <= max + view,
                        count + " targets in " + columns + " columns: the last row ends at " + lastBottom
                                + " but the list scrolls only to " + (max + view));
                helper.assertTrue(max == 0 || lastBottom == max + view,
                        count + " targets in " + columns + " columns scroll past the last row: " + max);
            }
        }
        helper.succeed();
    }

    private static JsonObject lang(String locale) {
        Path path = ModList.get().getModFileById(HighwayStarAddon.MOD_ID).getFile()
                .findResource("assets", HighwayStarAddon.MOD_ID, "lang", locale + ".json");
        try {
            return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + locale, e);
        }
    }
}
