package rotp.addons.ger.creature;

import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerLifeformConversionDataGameTests {
    private GerLifeformConversionDataGameTests() {}

    @GameTest(template = "empty", batch = "ger_creatures")
    public static void theFirstInstalledBossCandidateWinsBeforeVanilla(GameTestHelper helper) {
        Map<ResourceLocation, JsonElement> recipes = Map.of(
                id("fixtures:star"), JsonParser.parseString("""
                        {"source":"minecraft:nether_star","candidates":["minecraft:wither","fixtures:missing","fixtures:first","fixtures:second"]}
                        """),
                id("fixtures:head"), JsonParser.parseString("""
                        {"source":"minecraft:dragon_head","candidates":["fixtures:missing","minecraft:ender_dragon"]}
                        """),
                id("fixtures:outside_scope"), JsonParser.parseString("""
                        {"source":"minecraft:stick","candidates":["fixtures:first"]}
                        """));
        Map<ResourceLocation, EntityType<?>> installed = Map.of(
                id("minecraft:wither"), EntityType.WITHER, id("minecraft:ender_dragon"), EntityType.ENDER_DRAGON,
                id("fixtures:first"), EntityType.ZOMBIE, id("fixtures:second"), EntityType.HUSK);
        var resolved = GerLifeformConversions.resolve(recipes, installed::get);
        helper.assertTrue(resolved.get(Items.NETHER_STAR) == EntityType.ZOMBIE
                        && resolved.get(Items.DRAGON_HEAD) == EntityType.ENDER_DRAGON && !resolved.containsKey(Items.STICK),
                "The conversion did not skip missing candidates, use vanilla last, and limit the source items");
        helper.succeed();
    }

    private static ResourceLocation id(String value) {
        return ResourceLocation.parse(value);
    }
}
