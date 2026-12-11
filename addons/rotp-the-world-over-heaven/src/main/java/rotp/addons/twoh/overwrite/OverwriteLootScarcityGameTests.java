package rotp.addons.twoh.overwrite;

import java.util.ArrayList;

import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteLootScarcityGameTests {
    private OverwriteLootScarcityGameTests() {}

    @GameTest(template = "empty")
    public static void o21LootDirectWeightsDeduplicateAndChooseTheBestRoll(GameTestHelper helper) {
        var table = JsonParser.parseString("""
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
                """).getAsJsonObject();
        var errors = new ArrayList<String>();
        var chances = OverwriteLootScarcity.directChances(table, errors::add);
        helper.assertTrue(errors.isEmpty(), "A direct fixed-weight pool must be readable");
        helper.assertValueEqual(chances.get(ResourceLocation.withDefaultNamespace("iron_ingot")), 0.5,
                "Duplicate direct entries add their weights and the empty roll stays in the denominator");
        helper.assertValueEqual(chances.get(ResourceLocation.withDefaultNamespace("gold_ingot")), 0.9,
                "Keep the best single-pool weight share");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o21LootLeavesConditionalAndNestedPoolsUnpriced(GameTestHelper helper) {
        var table = JsonParser.parseString("""
                {"pools":[
                  {"conditions":[{"condition":"minecraft:killed_by_player"}],
                   "entries":[{"type":"minecraft:item","name":"minecraft:diamond"}]},
                  {"entries":[{"type":"minecraft:alternatives","children":[]}]},
                  {"entries":[{"type":"minecraft:item","name":"minecraft:sugar"}]}
                ]}
                """).getAsJsonObject();
        var skipped = new ArrayList<String>();
        var chances = OverwriteLootScarcity.directChances(table, skipped::add);
        helper.assertValueEqual(skipped.size(), 2, "Both unsupported pools are identified without skipping the valid one");
        helper.assertTrue(chances.size() == 1 && chances.get(ResourceLocation.withDefaultNamespace("sugar")) == 1.0,
                "An unreadable odds model must not produce a speculative loot value");
        helper.succeed();
    }
}
