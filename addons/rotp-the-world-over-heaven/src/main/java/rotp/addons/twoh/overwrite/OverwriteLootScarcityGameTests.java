package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteLootScarcityGameTests {
    private OverwriteLootScarcityGameTests() {}

    @GameTest(template = "empty")
    public static void ordinaryDropConditionsUseUnenchantedOdds(GameTestHelper helper) {
        var skipped = new ArrayList<String>();
        var chances = read("""
                {"pools":[
                  {"conditions":[{"condition":"minecraft:killed_by_player"},
                    {"condition":"minecraft:random_chance_with_enchanted_bonus","unenchanted_chance":0.5}],
                    "entries":[{"type":"minecraft:item","name":"minecraft:shulker_shell"}]},
                  {"entries":[{"type":"minecraft:alternatives","children":[
                    {"type":"minecraft:item","name":"minecraft:flint","conditions":[
                      {"condition":"minecraft:table_bonus","chances":[0.1,0.5,1]}]},
                    {"type":"minecraft:item","name":"minecraft:gravel"}]}]},
                  {"conditions":[{"condition":"minecraft:random_chance","chance":0.25}],
                    "entries":[{"type":"minecraft:item","name":"minecraft:stick"}]},
                  {"conditions":[{"condition":"minecraft:weather_check","raining":true}],
                    "entries":[{"type":"minecraft:item","name":"minecraft:diamond"}]}
                ]}
                """, skipped).all();
        helper.assertTrue(skipped.isEmpty(), "Every pool can be read: " + skipped);
        helper.assertValueEqual(named(chances), Map.of("shulker_shell", 0.5, "flint", 0.1, "gravel", 0.9, "stick", 0.25,
                "diamond", 1.0), "Ordinary chances, the remaining alternatives branch and a pool that waits for rain");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o21LootDirectWeightsDeduplicateAndChooseTheBestRoll(GameTestHelper helper) {
        var errors = new ArrayList<String>();
        var chances = read("""
                {"pools":[
                  {"entries":[
                    {"type":"minecraft:item","name":"minecraft:iron_ingot"},
                    {"type":"minecraft:item","name":"minecraft:iron_ingot","weight":2},
                    {"type":"minecraft:item","name":"minecraft:gold_ingot"},
                    {"type":"minecraft:empty","weight":2}
                  ]},
                  {"entries":[
                    {"type":"minecraft:item","name":"minecraft:iron_ingot"},
                    {"type":"minecraft:item","name":"minecraft:gold_ingot","weight":9}
                  ]}
                ]}
                """, errors).plain();
        helper.assertTrue(errors.isEmpty(), "A direct fixed-weight pool must be readable");
        helper.assertValueEqual(chances.get(ResourceLocation.withDefaultNamespace("iron_ingot")), 0.5,
                "Duplicate direct entries add their weights and the empty roll stays in the denominator");
        helper.assertValueEqual(chances.get(ResourceLocation.withDefaultNamespace("gold_ingot")), 0.9,
                "Keep the best single-pool weight share");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o21LootPricesConditionalPoolsButKeepsThemApart(GameTestHelper helper) {
        var skipped = new ArrayList<String>();
        var drops = read("""
                {"pools":[
                  {"conditions":[{"condition":"minecraft:killed_by_player"}],
                   "entries":[{"type":"minecraft:item","name":"minecraft:diamond"}]},
                  {"entries":[{"type":"minecraft:alternatives","children":[]}]},
                  {"entries":[{"type":"minecraft:item","name":"minecraft:sugar"}]}
                ]}
                """, skipped);
        helper.assertTrue(skipped.isEmpty(), "Alternatives without a child give nothing, as in the game: " + skipped);
        helper.assertValueEqual(named(drops.all()), Map.of("diamond", 1.0, "sugar", 1.0), "The conditional pool is read");
        helper.assertValueEqual(named(drops.plain()), Map.of("sugar", 1.0), "A block's own table counts by this pool only");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nestedTablesTagsAndUnknownEntriesKeepTheirWeight(GameTestHelper helper) {
        var skipped = new ArrayList<String>();
        var chances = read(Map.of("start", """
                {"pools":[
                  {"entries":[
                    {"type":"minecraft:item","name":"minecraft:stick","quality":-2},
                    {"type":"minecraft:loot_table","value":"minecraft:inner"},
                    {"type":"fixture:strange","weight":2}]},
                  {"entries":[
                    {"type":"minecraft:item","name":"minecraft:flint"},
                    {"type":"minecraft:loot_table","value":"minecraft:start"},
                    {"type":"minecraft:loot_table","value":"minecraft:missing"},
                    {"type":"minecraft:loot_table","value":{"pools":[
                      {"entries":[{"type":"minecraft:item","name":"minecraft:sugar"}]}]}}]},
                  {"conditions":[{"condition":"minecraft:random_chance","chance":0.5}],
                   "entries":[{"type":"minecraft:tag","name":"minecraft:boats","expand":true}]},
                  {"entries":[{"type":"minecraft:tag","name":"minecraft:coals","expand":false},
                    {"type":"minecraft:dynamic","name":"minecraft:contents"}]}
                ]}
                """, "inner", """
                {"pools":[{"entries":[
                  {"type":"minecraft:item","name":"minecraft:diamond"},{"type":"minecraft:empty"}]}]}
                """), skipped).all();
        helper.assertTrue(skipped.size() == 1 && skipped.getFirst().contains("fixture:strange"),
                "Only the entry of an unknown kind is left out: " + skipped);
        var names = named(chances);
        helper.assertValueEqual(names.get("stick"), 0.25, "The unknown entry keeps its weight and quality does not count");
        helper.assertValueEqual(names.get("diamond"), 0.125, "The chance of the entry times the chance inside");
        helper.assertValueEqual(names.get("flint"), 0.25, "A table within itself and one that is not there are empty draws");
        helper.assertValueEqual(names.get("sugar"), 0.25, "A table written inside the entry");
        int boats = BuiltInRegistries.ITEM.getTag(ItemTags.BOATS).orElseThrow().size();
        helper.assertValueEqual(names.get("oak_boat"), 0.5 / boats, "Each item of an expanded tag is an entry of its own");
        helper.assertValueEqual(names.get("charcoal"), 0.5, "The items of a tag that is not expanded come together");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void situationsGiveEachItemItsBestChance(GameTestHelper helper) {
        String rain = "{\"condition\":\"minecraft:weather_check\",\"raining\":true}";
        String struck = "{\"condition\":\"minecraft:killed_by_player\"}";
        var skipped = new ArrayList<String>();
        var chances = read("""
                {"pools":[
                  {"entries":[
                    {"type":"minecraft:item","name":"minecraft:magma_cream","conditions":[
                      {"condition":"minecraft:inverted","term":RAIN},STRUCK]},
                    {"type":"minecraft:item","name":"minecraft:ochre_froglight","conditions":[RAIN]}]},
                  {"entries":[{"type":"minecraft:alternatives","children":[
                    {"type":"minecraft:item","name":"minecraft:flint","conditions":[
                      {"condition":"minecraft:any_of","terms":[RAIN,STRUCK]}]},
                    {"type":"minecraft:item","name":"minecraft:gravel"}]}]},
                  {"entries":[
                    {"type":"minecraft:item","name":"minecraft:stick","weight":3},
                    {"type":"minecraft:item","name":"minecraft:diamond","conditions":[STRUCK]}]}
                ]}
                """.replace("RAIN", rain).replace("STRUCK", struck), skipped).all();
        helper.assertTrue(skipped.isEmpty(), "Every pool can be read: " + skipped);
        helper.assertValueEqual(named(chances), Map.of("magma_cream", 1.0, "ochre_froglight", 1.0, "flint", 1.0, "gravel", 1.0,
                "stick", 1.0, "diamond", 0.25), "A situation and its opposite can both be brought about, but not at once");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aModsOwnConditionPricesOnlyWhatStandsBesideIt(GameTestHelper helper) {
        var skipped = new ArrayList<String>();
        var chances = read("""
                {"pools":[
                  {"conditions":[{"condition":"fixture:once"}],
                   "entries":[{"type":"minecraft:item","name":"minecraft:diamond"}]},
                  {"entries":[
                    {"type":"minecraft:item","name":"minecraft:emerald","conditions":[
                      {"condition":"minecraft:inverted","term":{"condition":"fixture:once"}}]},
                    {"type":"minecraft:item","name":"minecraft:sugar"}]},
                  {"entries":[{"type":"minecraft:alternatives","children":[
                    {"type":"minecraft:item","name":"minecraft:flint","conditions":[{"condition":"fixture:once"}]},
                    {"type":"minecraft:item","name":"minecraft:gravel"}]}]}
                ]}
                """, skipped).all();
        helper.assertValueEqual(skipped.size(), 3, "Each pool names the condition once");
        helper.assertValueEqual(named(chances), Map.of("sugar", 1.0, "gravel", 1.0),
                "Neither the condition nor its opposite gives a price, and the rest is read as if it were not given");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void groupsAndSequencesRunAsInTheGame(GameTestHelper helper) {
        var skipped = new ArrayList<String>();
        var chances = read("""
                {"pools":[
                  {"entries":[{"type":"minecraft:group","children":[
                    {"type":"minecraft:item","name":"minecraft:stick"},
                    {"type":"minecraft:item","name":"minecraft:flint","weight":3}]}]},
                  {"entries":[{"type":"minecraft:sequence","children":[
                    {"type":"minecraft:item","name":"minecraft:diamond","conditions":[
                      {"condition":"minecraft:random_chance","chance":0.5}]},
                    {"type":"minecraft:item","name":"minecraft:sugar"}]}]}
                ]}
                """, skipped).all();
        helper.assertTrue(skipped.isEmpty(), "Every pool can be read: " + skipped);
        helper.assertValueEqual(named(chances), Map.of("stick", 0.25, "flint", 0.75, "diamond", 0.25, "sugar", 0.25),
                "A group adds all its entries, a sequence those before the first that fails");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void tablesInABossFolderCountAsTheBosses(GameTestHelper helper) {
        var bosses = new OverwriteLootScarcity.BossTables(Map.of(fixture("bosses/named"), 1.0, fixture("entities/king"), 9.0),
                Map.of(fixture("king"), 7.0, fixture("named"), 5.0), 3.0);
        helper.assertValueEqual(bosses.factor(fixture("bosses/king")), 7.0, "The being of the same name gives its strength");
        helper.assertValueEqual(bosses.factor(fixture("gameplay/boss/king")), 7.0, "The other folder name, further in");
        helper.assertValueEqual(bosses.factor(fixture("bosses/common")), 3.0, "Without such a being the weakest known boss counts");
        helper.assertValueEqual(bosses.factor(fixture("bosses/named")), 1.0, "A table that a being has as its own stays");
        helper.assertValueEqual(bosses.factor(fixture("entities/king")), 9.0, "So does that of a known boss");
        helper.assertValueEqual(bosses.factor(fixture("bossy/king")), 1.0, "The folder only contains the word");
        helper.assertValueEqual(bosses.factor(fixture("chests/bosses")), 1.0, "A table of that name is no folder");
        helper.succeed();
    }

    private static ResourceLocation fixture(String path) {
        return ResourceLocation.fromNamespaceAndPath("fixture", path);
    }

    static BaseLootChances.Drops read(String table, List<String> skipped) {
        return read(Map.of("start", table), skipped);
    }

    private static BaseLootChances.Drops read(Map<String, String> tables, List<String> skipped) {
        return new BaseLootChances(JsonOps.INSTANCE, id -> {
            var table = tables.get(id.getPath());
            JsonElement written = table == null ? new JsonObject() : JsonParser.parseString(table);
            return DataResult.success(written);
        }, reason -> skipped.add(reason.get())).of(ResourceLocation.withDefaultNamespace("start"));
    }

    private static Map<String, Double> named(Map<ResourceLocation, Double> chances) {
        var names = new TreeMap<String, Double>();
        chances.forEach((item, chance) -> names.put(item.getPath(), chance));
        return names;
    }
}
