package rotp.addons.twoh.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.FileToIdConverter;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandInstance;

/**
 * UD-D15 (R773f2: the World tab's two crop-slowdown buttons showed the raw ids half_growth and quarter_growth): the
 * page names a world rule's option by overwrite.rotp_twoh.option.&lt;id&gt; (WorldModel.Rule.option) and falls back to the
 * id itself, so every option a rule offers needs that key, with a text, in each language file. The same holds for
 * the other keys the code asks for with an id as the fallback (the key scan of r773f3). The season and weather rules of
 * the two foreign mods leave the catalogue where that mod is not installed (so not in this JVM): their options are read
 * from the rule files.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWorldRuleOptionNamesGameTests {
    private static final String KEY = "overwrite.rotp_twoh.option.";
    private static final List<String> LANGS = List.of("en_us", "zh_tw", "zh_cn");
    private static final String HEAVEN_OWN = "rotp_twoh.dimension.over_heaven";
    private static final String HEAVEN_ASKED = "dimension.rotp_twoh.over_heaven";
    private static final List<String> RAW_ID_KEYS = List.of("overwrite.rotp_twoh.process.rotp_twoh.time_stop");

    private TwohWorldRuleOptionNamesGameTests() {}

    @GameTest(template = "empty", batch = "twoh_world_option_names")
    public static void cropSlowdownOptionsHaveANameInEveryLanguage(GameTestHelper helper) {
        var rule = WorldRuleViews.definition(TheWorldOverHeavenAddon.id("crop_slowdown"));
        helper.assertTrue(rule != null && rule.options().equals(List.of("half_growth", "quarter_growth")),
                "UD-D15: the crop slowdown rule does not offer half_growth and quarter_growth: "
                        + (rule == null ? null : rule.options()));
        for (String lang : LANGS) {
            Map<String, String> names = names(lang);
            for (String option : rule.options()) {
                String text = names.get(KEY + option);
                helper.assertTrue(text != null && !text.isBlank() && !text.equals(option),
                        "UD-D15: " + lang + " has no name for the crop slowdown option " + option + ": " + text);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_option_names")
    public static void everyWorldRuleOptionHasANameInEveryLanguage(GameTestHelper helper) {
        Map<String, String> offered = new TreeMap<>();
        for (var rule : WorldRuleViews.definitions()) {
            rule.options().forEach(option -> offered.putIfAbsent(option, rule.id().toString()));
        }
        var files = FileToIdConverter.json("rotp_twoh/world_rules")
                .listMatchingResources(helper.getLevel().getServer().getResourceManager());
        helper.assertTrue(files.size() >= 20, "UD-D15: the rule files were not found: " + files.keySet());
        files.forEach((file, resource) -> {
            try (var reader = resource.openAsReader()) {
                JsonElement options = JsonParser.parseReader(reader).getAsJsonObject().get("options");
                if (options != null) {
                    options.getAsJsonArray().forEach(option -> offered.putIfAbsent(option.getAsString(), file.toString()));
                }
            }
            catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        helper.assertTrue(offered.containsKey("ecliptic_winter") && offered.containsKey("starlight_aurora"),
                "UD-D15: the season and weather rules of the foreign mods were not read: " + offered.keySet());
        List<String> missing = new ArrayList<>();
        offered.forEach((option, from) -> {
            for (String lang : LANGS) {
                String text = names(lang).get(KEY + option);
                if (text == null || text.isBlank()) {
                    missing.add(lang + ":" + KEY + option + " (" + from + ")");
                }
            }
        });
        helper.assertTrue(missing.isEmpty(), "UD-D15: world rule options shown as raw ids, " + missing.size()
                + " names missing: " + missing);
        helper.succeed();
    }

    /**
     * Where the page asks for a text with a fallback and the language file had none, the player read the raw id: the
     * dimension names of the Heaven place in the diary (the Heaven's own name is the one the dimension already has), the
     * process list's time stop and the name of every ability the Stand has. One the core brings is named by the core.
     */
    @GameTest(template = "empty", batch = "twoh_world_option_names")
    public static void theOtherRawIdKeysHaveTextsInEveryLanguage(GameTestHelper helper) {
        List<String> keys = new ArrayList<>(RAW_ID_KEYS);
        var power = PowerClass.STAND.attachGet(new TwohMockPlayer(helper));
        power.setStandInstance(Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
        power.getMoveset().abilities.values().stream().map(Ability::getTranslationKey)
                .filter(key -> key.startsWith(TheWorldOverHeavenAddon.MOD_ID + ".ability.")).distinct().forEach(keys::add);
        helper.assertTrue(keys.contains("rotp_twoh.ability.realm_copy"), "The abilities were not found: " + keys);
        List<String> missing = new ArrayList<>();
        for (String lang : LANGS) {
            Map<String, String> names = names(lang);
            for (String key : keys) {
                String text = names.get(key);
                if (text == null || text.isBlank() || key.endsWith(text)) {
                    missing.add(lang + ":" + key + " = " + text);
                }
            }
            names.keySet().stream().filter(key -> key.startsWith("dimension.") && !key.startsWith("dimension.rotp_twoh."))
                    .forEach(key -> missing.add(lang + ":" + key + " names a dimension of another mod"));
            String own = names.get(HEAVEN_OWN);
            if (own == null || own.isBlank() || !own.equals(names.get(HEAVEN_ASKED))) {
                missing.add(lang + ":" + HEAVEN_ASKED + " = " + names.get(HEAVEN_ASKED) + ", the dimension's own name is "
                        + own);
            }
        }
        helper.assertTrue(missing.isEmpty(), "UD-D15: raw ids shown for lack of a text, " + missing.size()
                + " missing: " + missing);
        helper.succeed();
    }

    private static Map<String, String> names(String lang) {
        String path = "/assets/rotp_twoh/lang/" + lang + ".json";
        try (InputStream in = TheWorldOverHeavenAddon.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("No language file " + path);
            }
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> names = new HashMap<>();
            json.entrySet().forEach(entry -> names.put(entry.getKey(), entry.getValue().getAsString()));
            return names;
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
