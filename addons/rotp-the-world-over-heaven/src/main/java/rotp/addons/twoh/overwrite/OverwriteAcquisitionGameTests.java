package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Layer;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Snapshot;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Sources;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Value;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteAcquisitionGameTests {
    private OverwriteAcquisitionGameTests() {}

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21RareLootCannotRaiseNaturalStone(GameTestHelper helper) {
        var natural = Set.of(id(Items.STONE));
        var before = build(helper, List.of(), natural, Map.of(), Map.of());
        var after = build(helper, List.of(), natural, Map.of(), Map.of(id(Items.STONE), 400.0));
        helper.assertValueEqual(before.item(Items.STONE), new Value(1.3, Layer.INTRINSIC),
                "Readily obtainable stone uses its normal hardness");
        helper.assertValueEqual(after.item(Items.STONE), before.item(Items.STONE),
                "An additional rare loot source cannot make stone harder to acquire");
        helper.assertValueEqual(after.block(Blocks.STONE), after.item(Items.STONE), "Stone block and item agree");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21CheaperLootCannotDisplaceResolvedRecipes(GameTestHelper helper) {
        var table = ironChain(helper, 4);
        helper.assertValueEqual(table.item(Items.IRON_INGOT), new Value(8, Layer.RECIPE),
                "Provisional loot must give way to the recipe");
        helper.assertValueEqual(table.item(Items.IRON_BLOCK), new Value(72, Layer.RECIPE),
                "Nine ingots must reprice when the provisional value rises");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21CheaperRecipeWinsAndFeedsRecipes(GameTestHelper helper) {
        var table = ironChain(helper, 40);
        helper.assertValueEqual(table.item(Items.IRON_INGOT), new Value(8, Layer.RECIPE),
                "Making an ingot costs less than finding it as loot");
        helper.assertValueEqual(table.block(Blocks.IRON_BLOCK), new Value(72, Layer.RECIPE),
                "Nine ingots use the improved recipe price");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21OreResistsCheaperRecipe(GameTestHelper helper) {
        var table = build(helper, List.of(recipe(Items.DIAMOND, 1, Items.STICK, 1)),
                Set.of(id(Items.STICK)), Map.of(id(Items.DIAMOND), 40.0), Map.of(id(Items.DIAMOND), 4.0));
        helper.assertValueEqual(table.item(Items.STICK), new Value(1, Layer.INTRINSIC),
                "The ingredient really is cheaper than the ore");
        helper.assertValueEqual(table.item(Items.DIAMOND), new Value(40, Layer.WORLDGEN),
                "A genuine ore estimate is protected from both a cheap recipe and direct loot");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21ConditionalLootSeedsAcquisition(GameTestHelper helper) {
        var skipped = new ArrayList<String>();
        var chances = OverwriteLootScarcityGameTests.read("""
                {"pools":[{"conditions":[{"condition":"minecraft:killed_by_player"}],
                           "entries":[{"type":"minecraft:item","name":"minecraft:feather"}]},
                          {"conditions":[{"condition":"fixture:once"}],
                           "entries":[{"type":"minecraft:item","name":"minecraft:string"}]}]}
                """, skipped).all();
        helper.assertTrue(skipped.size() == 1 && chances.equals(Map.of(id(Items.FEATHER), 1.0)),
                "Only the pool under a mod's own condition is left out: " + chances);
        var cost = new OverwriteCost(OverwriteTuning.DEFAULT);
        var prices = new LinkedHashMap<ResourceLocation, Double>();
        chances.forEach((item, chance) -> prices.put(item, cost.lootScarcity(chance, 1)));
        var table = build(helper, List.of(), Set.of(), Map.of(), prices);
        helper.assertValueEqual(table.item(Items.FEATHER), new Value(4, Layer.LOOT), "A kill by a player is a certain source");
        helper.assertValueEqual(table.item(Items.STRING), new Value(100, Layer.INTRINSIC),
                "An item without a readable source keeps the unavailable fallback");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21UnseededCycleCannotSupplyRecipes(GameTestHelper helper) {
        var table = build(helper, List.of(recipe(Items.COAL_BLOCK, 1, Items.COAL, 9),
                recipe(Items.COAL, 9, Items.COAL_BLOCK, 1), recipe(Items.TORCH, 1, Items.COAL, 1)),
                Set.of(), Map.of(), Map.of());
        for (var item : List.of(Items.COAL, Items.COAL_BLOCK, Items.TORCH)) {
            helper.assertValueEqual(table.item(item).layer(), Layer.INTRINSIC,
                    "An unseeded storage cycle cannot establish a price for " + id(item));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21AcquisitionIgnoresInputOrder(GameTestHelper helper) {
        var loot = new LinkedHashMap<ResourceLocation, Double>();
        loot.put(id(Items.IRON_INGOT), 40.0);
        loot.put(id(Items.IRON_BLOCK), 90.0);
        var ore = Map.of(id(Items.RAW_IRON), 8.0);
        var recipes = ironRecipes();
        var forward = build(helper, recipes, Set.of(), ore, loot);
        var backward = build(helper, recipes.reversed(), Set.of(), ore, loot.reversed());
        helper.assertValueEqual(forward.item(Items.IRON_BLOCK), new Value(72, Layer.RECIPE),
                "The cheaper multi-step path reaches the final block");
        helper.assertTrue(forward.equals(backward), "Reversing recipe and loot inputs changed the snapshot");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void conversionSourcesMatchVanillaTables(GameTestHelper helper) throws java.io.IOException {
        var sources = WorldConversions.sources();
        helper.assertValueEqual(sources.get(id(Items.STRIPPED_CHERRY_LOG)), id(Items.CHERRY_LOG), "Stripping");
        helper.assertValueEqual(sources.get(id(Items.OXIDIZED_COPPER)), id(Items.WEATHERED_COPPER), "Oxidation");
        helper.assertValueEqual(sources.get(id(Items.WAXED_COPPER_BLOCK)), id(Items.COPPER_BLOCK), "Waxing");
        helper.assertValueEqual(sources.get(id(Items.WHITE_CONCRETE)), id(Items.WHITE_CONCRETE_POWDER), "Hardening");
        helper.assertValueEqual(sources.get(id(Items.FARMLAND)), id(Items.DIRT), "Tilling");
        helper.assertValueEqual(sources.get(id(Items.DIRT_PATH)), id(Items.DIRT), "Flattening");
        helper.assertValueEqual(sources.get(id(Items.CARVED_PUMPKIN)), id(Items.PUMPKIN), "Carving");
        var table = System.getProperty("rotp.twoh.scarcityTable");
        if (table != null) {
            java.nio.file.Files.write(java.nio.file.Path.of(table + ".conversions"),
                    sources.entrySet().stream().map(e -> e.getKey() + "\t" + e.getValue()).toList());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void seededPackingAndDuplicationReachConsistentPrices(GameTestHelper helper) {
        var duplicate = new RecipeHolder<>(id(Items.PAPER), new ShapelessRecipe("", CraftingBookCategory.MISC,
                new ItemStack(Items.PAPER, 2), NonNullList.of(Ingredient.EMPTY,
                        Ingredient.of(Items.PAPER), Ingredient.of(Items.DIAMOND))));
        var table = build(helper, List.of(duplicate, recipe(Items.HAY_BLOCK, 1, Items.WHEAT, 9),
                recipe(Items.WHEAT, 9, Items.HAY_BLOCK, 1), recipe(Items.BREAD, 1, Items.WHEAT, 3)),
                Set.of(id(Items.HAY_BLOCK)), Map.of(id(Items.DIAMOND), 40.0),
                Map.of(id(Items.WHEAT), 12.0, id(Items.PAPER), 4.0));
        helper.assertValueEqual(table.item(Items.PAPER), new Value(40, Layer.RECIPE), "Net cost of a duplicate");
        helper.assertValueEqual(table.item(Items.WHEAT), new Value(1, Layer.RECIPE), "Loose unit floor");
        helper.assertValueEqual(table.item(Items.HAY_BLOCK), new Value(9, Layer.RECIPE), "Consistent repacking");
        helper.assertValueEqual(table.item(Items.BREAD), new Value(3, Layer.RECIPE), "No stale wheat price");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void entityCandidateKeepsItsOwnOddsWhenGiftIsCheaper(GameTestHelper helper) {
        var ingot = id(Items.IRON_INGOT);
        var loot = new OverwriteLootScarcity.Snapshot(Map.of(ingot, 4.0), Map.of(
                ResourceLocation.fromNamespaceAndPath("fixture", "entities/miner"), Map.of(ingot, 0.5),
                ResourceLocation.fromNamespaceAndPath("fixture", "gameplay/gift"), Map.of(ingot, 1.0)));
        var table = build(helper, ironRecipes(), Set.of(), Map.of(id(Items.RAW_IRON), 12.0), loot.items());
        helper.assertValueEqual(table.item(Items.IRON_INGOT), new Value(8, Layer.LOOT),
                "Only the entity route competes with a resolved recipe");
        helper.assertValueEqual(table.item(Items.IRON_BLOCK), new Value(72, Layer.RECIPE),
                "Downstream recipe must use the winning entity price");
        var cheaper = build(helper, ironRecipes(), Set.of(), Map.of(id(Items.RAW_IRON), 6.0), loot.items());
        helper.assertValueEqual(cheaper.item(Items.IRON_INGOT), new Value(6, Layer.RECIPE),
                "Crafting can beat the entity route even when the gift is cheaper");
        helper.succeed();
    }

    private static Snapshot ironChain(GameTestHelper helper, double ingotLoot) {
        return build(helper, ironRecipes(), Set.of(), Map.of(id(Items.RAW_IRON), 8.0),
                Map.of(id(Items.IRON_INGOT), ingotLoot));
    }

    private static List<RecipeHolder<?>> ironRecipes() {
        return List.of(recipe(Items.IRON_INGOT, 1, Items.RAW_IRON, 1),
                recipe(Items.IRON_BLOCK, 1, Items.IRON_INGOT, 9));
    }

    private static RecipeHolder<?> recipe(Item output, int count, Item input, int slots) {
        return new RecipeHolder<>(id(output), new ShapelessRecipe("", CraftingBookCategory.MISC,
                new ItemStack(output, count), NonNullList.withSize(slots, Ingredient.of(input))));
    }

    private static ResourceLocation id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }

    private static Snapshot build(GameTestHelper helper, List<RecipeHolder<?>> recipes,
            Set<ResourceLocation> outside, Map<ResourceLocation, Double> ore, Map<ResourceLocation, Double> loot) {
        var errors = new ArrayList<String>();
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of())) {
            var table = OverwriteScarcity.build(resources, recipes, helper.getLevel().registryAccess(),
                    OverwriteTuning.DEFAULT, outside, new Sources(Map.of(), ore, loot), reason -> errors.add(reason.get()));
            helper.assertTrue(errors.isEmpty(), "Acquisition fixture could not load: " + errors);
            return table;
        }
    }
}
