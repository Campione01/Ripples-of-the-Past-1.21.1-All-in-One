package rotp.addons.twoh.overwrite;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Layer;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Snapshot;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Value;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteScarcityGameTests {
    private OverwriteScarcityGameTests() {}

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21ExactOverridesBeatTagsAndLaterPacksWinAcrossFiles(GameTestHelper helper) {
        var errors = new ArrayList<String>();
        var older = new ScarcityPack("old", Map.of(file("z"), """
                {"values":{"minecraft:diamond":40,"minecraft:iron_ingot":8,"#c:gems":21}}
                """));
        var newer = new ScarcityPack("new", Map.of(
                file("a"), """
                {"values":{"minecraft:iron_ingot":14,"#c:gems":37,"minecraft:stone":7}}
                """,
                file("b"), """
                {"values":{"minecraft:iron_ingot":16}}
                """,
                file("broken"), """
                {"values":{"minecraft:gold_ingot":88,"minecraft:dirt":-1}}
                """));
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(older, newer))) {
            var table = OverwriteScarcity.build(resources, List.of(), helper.getLevel().registryAccess(),
                    OverwriteTuning.DEFAULT, Set.of(), reason -> errors.add(reason.get()));
            assertValue(helper, table.item(Items.DIAMOND), 40, Layer.OVERRIDE, "exact override before later tag");
            assertValue(helper, table.item(Items.EMERALD), 37, Layer.OVERRIDE, "later common gems tag");
            assertValue(helper, table.item(Items.IRON_INGOT), 16, Layer.OVERRIDE, "pack and same-pack file precedence");
            assertValue(helper, table.block(Blocks.STONE), 7, Layer.OVERRIDE, "block exact override");
            helper.assertTrue(table.item(Items.STONE).equals(table.block(Blocks.STONE)),
                    "O21 the item and the block did not share the same override");
            helper.assertTrue(errors.size() == 1 && errors.getFirst().contains("broken.json")
                            && table.item(Items.GOLD_INGOT).layer() == Layer.INTRINSIC,
                    "O21 one malformed file must reject all its entries and report its source");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21RecipesUseCheapestSlotsAndKeepSharedBlockValue(GameTestHelper helper) {
        var overrides = new ScarcityPack("prices", Map.of(file("prices"), """
                {"values":{"minecraft:iron_ingot":8,"minecraft:gold_ingot":12,"minecraft:diamond":40}}
                """));
        var metal = Ingredient.of(Items.IRON_INGOT, Items.GOLD_INGOT);
        var cheap = new RecipeHolder<>(id("iron_from_metals"), new ShapedRecipe("", CraftingBookCategory.MISC,
                ShapedRecipePattern.of(Map.of('M', metal), "MMM", "MMM", "MMM"), new ItemStack(Items.IRON_BLOCK)));
        var expensive = recipe("iron_from_diamond", Items.IRON_BLOCK, 1,
                Ingredient.of(Items.DIAMOND), Ingredient.of(Items.DIAMOND), Ingredient.of(Items.DIAMOND));
        var unpack = recipe("unpack_iron", Items.IRON_INGOT, 9, Ingredient.of(Items.IRON_BLOCK));
        var coal = recipe("coal_block", Items.COAL_BLOCK, 1, Ingredient.of(Items.COAL));
        var unpackCoal = recipe("coal", Items.COAL, 9, Ingredient.of(Items.COAL_BLOCK));
        var twoGlass = recipe("glass", Items.GLASS, 2, Ingredient.of(Items.IRON_INGOT), Ingredient.of(Items.GOLD_INGOT));
        List<RecipeHolder<?>> recipes = List.of(cheap, expensive, unpack, coal, unpackCoal, twoGlass);
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(overrides))) {
            var table = build(helper, resources, recipes, Set.of());
            assertValue(helper, table.block(Blocks.IRON_BLOCK), 72, Layer.RECIPE, "nine cheapest ingredients");
            helper.assertTrue(table.item(Items.IRON_BLOCK).equals(table.block(Blocks.IRON_BLOCK)),
                    "O21 recipe output did not carry across the block item");
            assertValue(helper, table.item(Items.IRON_INGOT), 8, Layer.OVERRIDE, "anchored storage cycle");
            assertValue(helper, table.item(Items.GLASS), 10, Layer.RECIPE, "dividing by the output stack count");
            helper.assertTrue(table.item(Items.COAL_BLOCK).layer() == Layer.INTRINSIC
                            && table.item(Items.COAL).layer() == Layer.INTRINSIC,
                    "O21 a cycle with no known ingredient source generated its own recipe price");
            helper.assertTrue(table.equals(build(helper, resources, recipes.reversed(), Set.of())),
                    "O21 recipe input order changed the computed table");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21RecipePropagationStopsAfterThirtyTwoPasses(GameTestHelper helper) {
        var items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).limit(34).toList();
        var recipes = new ArrayList<RecipeHolder<?>>();
        for (int i = 1; i < items.size(); i++) {
            recipes.add(recipe("chain_" + i, items.get(i), 1, Ingredient.of(items.get(i - 1))));
        }
        var seed = BuiltInRegistries.ITEM.getKey(items.getFirst());
        var pack = new ScarcityPack("seed", Map.of(file("seed"), "{\"values\":{\"" + seed + "\":9}}"));
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(pack))) {
            var table = build(helper, resources, recipes.reversed(), Set.of());
            assertValue(helper, table.item(items.get(32)), 9, Layer.RECIPE, "last allowed recipe pass");
            helper.assertTrue(table.item(items.getLast()).layer() == Layer.INTRINSIC,
                    "O21 recipe propagation exceeded the 32-pass bound");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohScarcity")
    public static void o21IntrinsicAndShippedAnchorsCoverBlocksItemsAndFluids(GameTestHelper helper) {
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of())) {
            var table = build(helper, resources, List.of(), Set.of());
            assertValue(helper, table.item(Items.ENCHANTED_GOLDEN_APPLE), 800, Layer.INTRINSIC,
                    "epic rarity and no known acquisition source");
            assertValue(helper, table.block(Blocks.STONE), 130, Layer.INTRINSIC, "block hardness and no known source");
            assertValue(helper, table.block(Blocks.COMMAND_BLOCK), 1000, Layer.INTRINSIC, "unbreakable capped block");
            assertValue(helper, table.block(Blocks.FIRE), 3, Layer.INTRINSIC, "unrepresented block without override");
            var withSource = build(helper, resources, List.of(), Set.of(id("stone")));
            assertValue(helper, withSource.item(Items.STONE), 1.3, Layer.INTRINSIC, "additional known source");
            helper.assertTrue(withSource.item(Items.STONE).equals(withSource.block(Blocks.STONE))
                            && table.item(Items.STONE).value() == 130,
                    "O21 recompute changed a published snapshot or separated block/item value");
        }
        var server = helper.getLevel().getServer();
        var table = build(helper, server.getResourceManager(), server.getRecipeManager().getRecipes(), Set.of());
        assertValue(helper, table.item(Items.DIAMOND), 40, Layer.OVERRIDE, "shipped diamond anchor");
        assertValue(helper, table.block(Blocks.IRON_BLOCK), 72, Layer.RECIPE, "shipped iron block recipe");
        assertValue(helper, table.block(Blocks.DIAMOND_BLOCK), 360, Layer.RECIPE, "shipped diamond block recipe");
        assertValue(helper, table.block(Blocks.WATER), 1, Layer.OVERRIDE, "shipped water anchor");
        assertValue(helper, table.block(Blocks.LAVA), 6, Layer.OVERRIDE, "shipped lava anchor");
        assertValue(helper, table.block(Blocks.FIRE), 2, Layer.OVERRIDE, "shipped fire anchor");
        helper.succeed();
    }

    private static Snapshot build(GameTestHelper helper, ResourceManager resources,
            Collection<RecipeHolder<?>> recipes, Set<ResourceLocation> outside) {
        var errors = new ArrayList<String>();
        var result = OverwriteScarcity.build(resources, recipes, helper.getLevel().registryAccess(),
                OverwriteTuning.DEFAULT, outside, reason -> errors.add(reason.get()));
        helper.assertTrue(errors.isEmpty(), "O21 scarcity fixture could not load: " + errors);
        return result;
    }

    private static RecipeHolder<?> recipe(String name, Item output, int count, Ingredient... inputs) {
        return new RecipeHolder<>(id(name), new ShapelessRecipe("", CraftingBookCategory.MISC,
                new ItemStack(output, count), NonNullList.of(Ingredient.EMPTY, inputs)));
    }

    private static void assertValue(GameTestHelper helper, Value value, double expected, Layer layer, String subject) {
        helper.assertTrue(value != null && value.layer() == layer && Math.abs(value.value() - expected) < 1e-9,
                "O21 " + subject + " expected " + expected + " from " + layer + ", got " + value);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.withDefaultNamespace(path);
    }

    private static ResourceLocation file(String name) {
        return TheWorldOverHeavenAddon.id("rotp_twoh/scarcity/" + name + ".json");
    }

    private static final class ScarcityPack extends AbstractPackResources {
        private final Map<ResourceLocation, String> files;

        private ScarcityPack(String name, Map<ResourceLocation, String> files) {
            super(new PackLocationInfo(name, Component.literal(name), PackSource.DEFAULT, Optional.empty()));
            this.files = files;
        }

        @Override
        public IoSupplier<InputStream> getRootResource(String... elements) {
            return null;
        }

        @Override
        public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
            var content = type == PackType.SERVER_DATA ? files.get(id) : null;
            return content == null ? null : () -> new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
            if (type != PackType.SERVER_DATA) {
                return;
            }
            for (var id : files.keySet()) {
                if (id.getNamespace().equals(namespace) && id.getPath().startsWith(path + "/")) {
                    output.accept(id, getResource(type, id));
                }
            }
        }

        @Override
        public Set<String> getNamespaces(PackType type) {
            return type == PackType.SERVER_DATA ? files.keySet().stream().map(ResourceLocation::getNamespace)
                    .collect(Collectors.toSet()) : Set.of();
        }

        @Override public void close() {}
    }
}
