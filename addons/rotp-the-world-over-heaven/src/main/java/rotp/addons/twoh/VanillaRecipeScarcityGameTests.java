package rotp.addons.twoh;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.LootTableJson;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteLootScarcity;
import rotp.addons.twoh.overwrite.OverwriteNativeScarcity;
import rotp.addons.twoh.overwrite.OverwriteOreScarcity;
import rotp.addons.twoh.overwrite.OverwriteScarcity;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Layer;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.ScarcityRecipe;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VanillaRecipeScarcityGameTests {
    private static final FileToIdConverter RECIPES = FileToIdConverter.json("recipe");
    private static final ResourceLocation RULES = TheWorldOverHeavenAddon.id("rotp_twoh/scarcity/vanilla.json");
    private static final ResourceLocation EXCEPTIONS =
            TheWorldOverHeavenAddon.id("rotp_twoh/gametest/vanilla_recipe_scarcity_exceptions.json");
    private static final Comparator<RatedItem> BY_SCARCITY = Comparator.comparingDouble(RatedItem::value)
            .thenComparing(RatedItem::id);
    private static final double EPSILON = 1e-9;

    private VanillaRecipeScarcityGameTests() {}

    @GameTest(template = "empty", batch = "twoh_vanilla_scarcity")
    public static void vanillaRecipeOutputsRespectScarcity(GameTestHelper helper) throws IOException {
        audit(helper, false);
    }

    static void audit(GameTestHelper helper, boolean liveAudit) throws IOException {
        var server = helper.getLevel().getServer();
        var resources = server.getResourceManager();
        // Read the stock pack, including recipes NeoForge or another test mod may replace in RecipeManager.
        var vanilla = resources.listPacks().filter(pack -> pack.packId().equals("vanilla")).findFirst().orElseThrow();
        var source = new TreeMap<ResourceLocation, IoSupplier<InputStream>>();
        vanilla.listResources(PackType.SERVER_DATA, "minecraft", "recipe", source::put);
        helper.assertTrue(!source.isEmpty(), "The original Minecraft recipe pack was empty");

        JsonObject exceptions;
        try (var reader = resources.getResourceOrThrow(EXCEPTIONS).openAsReader()) {
            exceptions = JsonParser.parseReader(reader).getAsJsonObject();
        }
        JsonObject lower = exceptions.getAsJsonObject("lower");
        JsonObject dynamic = exceptions.getAsJsonObject("dynamic");

        JsonObject overrides;
        try (var reader = resources.getResourceOrThrow(RULES).openAsReader()) {
            overrides = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("values");
        }
        var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var recipes = new ArrayList<RecipeHolder<?>>();
        var shapes = new ArrayList<PackRecipe>();
        for (var entry : source.entrySet()) {
            var id = RECIPES.fileToId(entry.getKey());
            JsonObject json;
            try (var reader = new InputStreamReader(entry.getValue().get(), StandardCharsets.UTF_8)) {
                json = JsonParser.parseReader(reader).getAsJsonObject();
            }
            var recipe = Recipe.CODEC.parse(ops, json).getOrThrow();
            shapes.add(new PackRecipe(id.toString(), json.get("type").getAsString(),
                    recipeShape(recipe, json, server.registryAccess(), ops)));
            // Scarcity reads only the result and slots. Bound tags can include items from other packs.
            var ingredients = NonNullList.<Ingredient>create();
            for (var slot : recipe.getIngredients()) {
                if (slot.isEmpty()) {
                    continue;
                }
                var choices = Ingredient.of(Arrays.stream(slot.getItems())
                        .filter(stack -> isVanilla(BuiltInRegistries.ITEM.getKey(stack.getItem()))));
                helper.assertTrue(!choices.isEmpty(), id + ": ingredient slot has no vanilla item");
                ingredients.add(choices);
            }
            recipes.add(new RecipeHolder<>(id, new ShapelessRecipe("", CraftingBookCategory.MISC,
                    recipe.getResultItem(server.registryAccess()), ingredients)));
        }
        var live = TwohItemScarcity.snapshot(server);
        OverwriteScarcity.Snapshot prices;
        if (liveAudit) {
            prices = live;
        } else {
            var resolved = vanillaSnapshot(server, recipes);
            for (var item : List.of(Items.GOLDEN_APPLE, Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE)) {
                helper.assertValueEqual(live.item(item), resolved.item(item), "Stock and live progression prices " + item);
            }
            prices = resolved;
        }
        var items = new TreeMap<String, RatedItem>();
        prices.items().forEach((id, value) -> {
            if (isVanilla(id)) {
                var actual = live.items().get(id);
                helper.assertTrue(actual != null && Double.isFinite(actual.value()) && actual.value() > 0
                                && (value.layer() != Layer.OVERRIDE || value.equals(actual)),
                        "Missing or invalid live scarcity or displaced override for " + id);
                var item = BuiltInRegistries.ITEM.get(id);
                String rule = value.layer() == Layer.OVERRIDE
                        ? overrideRule(id, overrides) : value.layer().name().toLowerCase(Locale.ROOT);
                items.put(id.toString(), new RatedItem(id.toString(), value.value(), rule,
                        item.getDefaultInstance().getRarity().name(), item.getDefaultInstance().is(ItemCreation.NOT_CREATABLE)));
            }
        });

        var rows = new ArrayList<RecipeRow>();
        var failures = new ArrayList<String>();
        var usedLower = new LinkedHashSet<String>();
        var usedDynamic = new LinkedHashSet<String>();
        for (var entry : shapes) {
            String id = entry.id();
            String type = entry.type();
            var shape = entry.shape();
            if (shape == null) {
                String exceptionId = type.equals("minecraft:smithing_trim") ? type : id;
                String reason = reason(dynamic, exceptionId);
                if (reason == null) {
                    failures.add(id + ": no fixed item recipe shape and no documented exception");
                } else {
                    usedDynamic.add(exceptionId);
                }
                rows.add(new RecipeRow(id, type, null, null, 0, 0, reason));
                continue;
            }

            var output = items.get(BuiltInRegistries.ITEM.getKey(shape.output().getItem()).toString());
            var required = shape.ingredients().stream().filter(slot -> !slot.isEmpty()).map(slot ->
                    Arrays.stream(slot.getItems())
                            .map(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())
                            .filter(items::containsKey).map(items::get).min(BY_SCARCITY).orElseThrow(
                                    () -> new IllegalStateException(id + ": ingredient slot has no vanilla item")))
                    .toList();
            var floor = required.stream().max(BY_SCARCITY).orElseThrow(
                    () -> new IllegalStateException(id + ": fixed-output recipe has no required ingredients"));
            double total = required.stream().mapToDouble(RatedItem::value).sum();
            String reason = null;
            if (output.value() + EPSILON < floor.value()) {
                reason = reason(lower, id);
                // Newly documented independent routes are price- and layer-specific. A cheaper
                // pack route still has to prove its own price against the live snapshot.
                var acquisitions = exceptions.getAsJsonObject("acquisitions");
                if (reason == null && acquisitions.has(id)) {
                    var witness = acquisitions.getAsJsonObject(id);
                    if (witness.get("layer").getAsString().equals(output.rule())
                            && Math.abs(witness.get("price").getAsDouble() - output.value()) <= EPSILON) {
                        reason = reason(witness, "reason");
                    }
                }
                if (reason == null && liveAudit) {
                    reason = LiveRecipeScarcityGameTests.alternative(server, live, shape.output(), output.value());
                    if (reason != null) {
                        LogUtils.getLogger().info("TWOH live inversion {} at {} via {}", id, output.value(), reason);
                    }
                }
                if (reason == null) {
                    failures.add(id + " -> " + output.id() + " " + output.value() + " (" + output.rule()
                            + ") < " + floor.id() + " " + floor.value());
                } else {
                    usedLower.add(id);
                }
            }
            rows.add(new RecipeRow(id, type, output, floor, shape.output().getCount(), total, reason));
        }
        helper.assertTrue(usedDynamic.equals(dynamic.keySet()), "Unused or empty dynamic scarcity exception");
        var plainBox = items.get("minecraft:shulker_box");
        var recolors = items.values().stream().filter(item -> isColoredShulkerBox(item, plainBox))
                .map(item -> new RecolorRow(item, plainBox)).toList();
        for (var recolor : recolors) {
            var liveColor = live.items().get(ResourceLocation.parse(recolor.output().id()));
            helper.assertTrue(liveColor.value() + EPSILON >= live.item(Items.SHULKER_BOX).value(),
                    "Live shulker box recoloring reduced scarcity for " + recolor.output().id());
            if (recolor.output().value() + EPSILON < plainBox.value()) {
                failures.add("minecraft:shulker_box_coloring -> " + recolor.output().id() + " " + recolor.output().value()
                        + " (" + recolor.output().rule() + ") < " + plainBox.id() + " " + plainBox.value());
            }
        }

        String report = System.getProperty("rotp.twoh.scarcityAudit");
        if (!liveAudit && report != null) {
            var gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
            Files.writeString(Path.of(report), gson.toJson(new Audit(rows, recolors, items, failures)));
        }
        String summary = "%d vanilla recipes, %d fixed outputs, %d documented inversions, %d dynamic recipes, %d recolors, %d violations"
                .formatted(rows.size(), rows.stream().filter(row -> row.output() != null).count(), usedLower.size(),
                        rows.stream().filter(row -> row.output() == null).count(), recolors.size(), failures.size());
        LogUtils.getLogger().info("TWOH {} scarcity contract: {}", liveAudit ? "live" : "vanilla", summary);
        if (System.getProperty("rotp.twoh.scarcityTable") != null) {
            Files.write(Path.of(System.getProperty("rotp.twoh.scarcityTable") + (liveAudit ? ".live" : ".stock")), failures);
        }
        helper.assertTrue(failures.isEmpty(), summary + ": " + String.join("; ", failures.stream().limit(12).toList()));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_vanilla_scarcity")
    public static void netheriteIngotUsesShippedPriceAndLeftArmGate(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var item = Items.NETHERITE_INGOT;
        double scarcity = TwohItemScarcity.value(player.server, item);
        double wireScarcity = TwohItemScarcity.payload(player.server).items().get(BuiltInRegistries.ITEM.getId(item));
        helper.assertTrue(scarcity == 288 && wireScarcity == scarcity,
                "Expected netherite ingot scarcity 288 both on server and in picker payload, got "
                        + scarcity + " and " + wireScarcity);
        // 0.05 x 288 = 14.4 for one, times the root of 288 / 8 as it is that rare
        helper.assertTrue(ItemCreation.price(player, item, 1, scarcity) == 86
                        && ItemCreation.price(player, item, 16, scarcity) == 1706,
                "Expected first-take netherite prices 86 / 1706 for 1 / 16");
        var form = TheWorldOverHeavenAddon.id("form");
        var arm = TwohCorpseLimits.part("left_arm");
        boolean common = item.getDefaultInstance().getRarity() == Rarity.COMMON;
        helper.assertTrue(!TwohCorpseLimits.formItemEligible(TwohCorpseLimits.forParts(form, Set.of()), true, true, common, scarcity)
                        && TwohCorpseLimits.formItemEligible(
                                TwohCorpseLimits.forParts(form, Set.of(arm)), true, true, common, scarcity),
                "Empty-space netherite creation must require the left arm");

        TwohOwnedItems.add(player, item);
        var level = helper.getLevel();
        var origin = helper.absolutePos(BlockPos.ZERO);
        var pos = new BlockPos((origin.getX() & ~15) + 8, origin.getY() + 8, (origin.getZ() & ~15) + 8);
        var previous = level.getBlockState(pos);
        ItemEntity created = null;
        try {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            var target = new Resolution(Code.OK, 1, pos, level.getBlockState(pos), null);
            if (ModList.get().isLoaded("rotp_d4c")) {
                var denied = TwohItemForms.prepareCreation(player, target, item, 64);
                helper.assertTrue(denied.itemRefusal() == ItemCreation.Refusal.TOO_RARE && denied.plan() == null,
                        "Expected a rarity refusal for empty-space netherite with no Corpse parts, got " + denied.code());
                player.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(arm)));
                // Publish the real D4C held-part attachment and refresh the TWOH snapshot on the same tick.
                player.tickCount = 20;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
                helper.assertTrue(CorpsePower.partIds(player).equals(Set.of(arm)), "Expected the left arm to be published");
            }
            var allowed = TwohItemForms.prepareCreation(player, target, item, 64);
            helper.assertTrue(allowed.code() == Code.OK && allowed.plan() != null && allowed.plan().count() == 64,
                    "Expected a 64-item cap with the left arm or D4C absent, got " + allowed.code());
            var single = TwohItemForms.prepareCreation(player, target, item, 1);
            helper.assertTrue(single.plan() != null, "Expected an allowed single netherite creation");
            var commit = single.plan().commit(player, target, new WriteRun(player, form, null));
            created = commit.output();
            helper.assertTrue(commit.code() == Code.OK && created != null
                            && created.getItem().is(item) && created.getItem().getCount() == 1
                            && created.blockPosition().equals(pos) && level.isEmptyBlock(pos),
                    "The allowed empty-space cast must drop one ingot and leave the source cell empty");
        } finally {
            if (created != null) {
                created.discard();
            }
            level.setBlockAndUpdate(pos, previous);
        }
        LogUtils.getLogger().info("TWOH H1-D3: netherite scarcity=288, wire=288, price(1/16)=86/1706, left-arm cap=64");
        helper.succeed();
    }

    // Keep the stock recipe audit independent of cheaper mod recipes, rock placements and direct drops.
    private static OverwriteScarcity.Snapshot vanillaSnapshot(MinecraftServer server, List<RecipeHolder<?>> recipes) throws IOException {
        long start = System.nanoTime();
        var registries = server.registryAccess();
        var tuning = OverwriteDefinitions.current().tuning();
        var cost = new OverwriteCost(tuning);
        var biomes = new MappedRegistry<Biome>(Registries.BIOME, Lifecycle.stable());
        registries.registryOrThrow(Registries.BIOME).holders().filter(biome -> isVanilla(biome.key().location()))
                .forEach(biome -> biomes.register(biome.key(), biome.value(), RegistrationInfo.BUILT_IN));
        var noise = new MappedRegistry<NoiseGeneratorSettings>(Registries.NOISE_SETTINGS, Lifecycle.stable());
        registries.registryOrThrow(Registries.NOISE_SETTINGS).holders().filter(h -> isVanilla(h.key().location()))
                .forEach(h -> noise.register(h.key(), h.value(), RegistrationInfo.BUILT_IN));
        var features = new MappedRegistry<ConfiguredFeature<?, ?>>(Registries.CONFIGURED_FEATURE, Lifecycle.stable());
        registries.registryOrThrow(Registries.CONFIGURED_FEATURE).holders().filter(h -> isVanilla(h.key().location()))
                .forEach(h -> features.register(h.key(), h.value(), RegistrationInfo.BUILT_IN));
        var stock = new RegistryAccess.ImmutableRegistryAccess(List.of(biomes.freeze(), noise.freeze(), features.freeze()));
        var ore = OverwriteOreScarcity.estimate(stock, tuning, ignored -> {});
        var entities = OverwriteNativeScarcity.entityValues(stock, cost, Map.of(), ignored -> {});
        var placed = NaturalAcquisition.placedBlocks(stock, server, ore, ignored -> {});
        var written = new LootTableJson(server, placed.tables());
        var live = ScarcityRecipe.of(server.getRecipeManager().getRecipes(), registries, ignored -> {});
        var loot = OverwriteLootScarcity.build(written, live, cost, entities, ignored -> {});
        var tables = new TreeMap<ResourceLocation, Map<ResourceLocation, Double>>();
        var lootItems = new HashMap<ResourceLocation, Double>();
        loot.outputsByTable().forEach((table, drops) -> {
            if (isVanilla(table)) {
                tables.put(table, drops);
                drops.forEach((item, chance) -> lootItems.merge(item, chance, Math::max));
            }
        });
        // Preserve the native boss-only premium while removing better non-vanilla chances.
        lootItems.keySet().retainAll(loot.items().keySet());
        lootItems.replaceAll((item, chance) -> Math.max(loot.items().get(item), cost.lootScarcity(chance, 1)));
        var oreItems = new HashMap<>(ore.items());
        ore.blocks().forEach((block, scarcity) -> {
            var table = BuiltInRegistries.BLOCK.get(block).getLootTable().location();
            loot.outputsByTable().getOrDefault(table, Map.of()).keySet()
                    .forEach(item -> oreItems.merge(item, scarcity, Math::min));
        });
        var stockLoot = new OverwriteLootScarcity.Snapshot(lootItems, tables);
        var natural = placed.evidence(server, written, stockLoot, lootItems, cost);
        var prices = new OverwriteLootScarcity.Snapshot(lootItems, tables);
        var sources = new OverwriteScarcity.Sources(ore.blocks(), oreItems, prices.items());
        var result = OverwriteScarcity.build(server.getResourceManager(), recipes, registries, tuning, natural.keySet(), sources,
                problem -> { throw new IllegalStateException(problem.get()); });
        var mapped = OverwriteNativeScarcity.withItemMappings(entities, result);
        LogUtils.getLogger().info("TWOH stock snapshot build {} us", (System.nanoTime() - start) / 1000);
        var table = System.getProperty("rotp.twoh.scarcityTable");
        if (table != null) {
            LiveRecipeScarcityGameTests.capture(table, result, mapped, TwohItemScarcity.snapshot(server), loot, recipes, server, natural);
        }
        return result;
    }

    private static boolean isVanilla(ResourceLocation id) {
        return id.getNamespace().equals("minecraft");
    }

    private static RecipeShape recipeShape(Recipe<?> recipe, JsonObject json, HolderLookup.Provider registries,
            DynamicOps<JsonElement> ops) {
        return switch (json.get("type").getAsString()) {
            case "minecraft:smithing_trim" -> null; // getResultItem is only an example; assemble keeps the base ID.
            case "minecraft:smithing_transform" -> new RecipeShape(recipe.getResultItem(registries),
                    List.of(ingredient(json, "template", ops), ingredient(json, "base", ops),
                            ingredient(json, "addition", ops)));
            // Custom recipes do not expose ingredients through Recipe#getIngredients.
            case "minecraft:crafting_decorated_pot" -> new RecipeShape(new ItemStack(Items.DECORATED_POT),
                    Collections.nCopies(4, Ingredient.of(ItemTags.DECORATED_POT_INGREDIENTS)));
            case "minecraft:crafting_special_firework_rocket" -> new RecipeShape(new ItemStack(Items.FIREWORK_ROCKET, 3),
                    List.of(Ingredient.of(Items.PAPER), Ingredient.of(Items.GUNPOWDER)));
            case "minecraft:crafting_special_firework_star" -> new RecipeShape(new ItemStack(Items.FIREWORK_STAR),
                    List.of(Ingredient.of(Items.GUNPOWDER), Ingredient.of(Tags.Items.DYES)));
            case "minecraft:crafting_special_suspiciousstew" -> new RecipeShape(new ItemStack(Items.SUSPICIOUS_STEW),
                    List.of(Ingredient.of(Items.BOWL), Ingredient.of(Items.BROWN_MUSHROOM),
                            Ingredient.of(Items.RED_MUSHROOM), Ingredient.of(ItemTags.SMALL_FLOWERS)));
            case "minecraft:crafting_special_tippedarrow" -> {
                var ingredients = new ArrayList<>(java.util.Collections.nCopies(8, Ingredient.of(Items.ARROW)));
                ingredients.add(Ingredient.of(Items.LINGERING_POTION));
                yield new RecipeShape(new ItemStack(Items.TIPPED_ARROW, 8), ingredients);
            }
            default -> recipe.isSpecial() ? null : new RecipeShape(recipe.getResultItem(registries), recipe.getIngredients());
        };
    }

    private static Ingredient ingredient(JsonObject json, String key, DynamicOps<JsonElement> ops) {
        return Ingredient.CODEC.parse(ops, json.get(key)).getOrThrow();
    }

    // Recoloring preserves the storage item, including its contents. Washing restores the uncolored box.
    private static boolean isColoredShulkerBox(RatedItem item, RatedItem plain) {
        return !item.id().equals(plain.id())
                && BuiltInRegistries.ITEM.get(ResourceLocation.parse(item.id())) instanceof BlockItem blockItem
                && blockItem.getBlock() instanceof ShulkerBoxBlock;
    }

    private static String overrideRule(ResourceLocation id, JsonObject overrides) {
        if (overrides.has(id.toString())) {
            return id.toString();
        }
        var holder = BuiltInRegistries.ITEM.wrapAsHolder(BuiltInRegistries.ITEM.get(id));
        return overrides.keySet().stream().filter(key -> key.startsWith("#"))
                .map(key -> ResourceLocation.parse(key.substring(1)))
                .filter(tag -> holder.is(TagKey.create(Registries.ITEM, tag)))
                .max(ResourceLocation::compareNamespaced).map(tag -> "#" + tag).orElse("override");
    }

    private static String reason(JsonObject exceptions, String key) {
        var entry = exceptions.get(key);
        return entry == null || entry.getAsString().isBlank() ? null : entry.getAsString();
    }

    private record PackRecipe(String id, String type, RecipeShape shape) {}
    private record RecipeShape(ItemStack output, List<Ingredient> ingredients) {}
    private record RatedItem(String id, double value, String rule, String vanillaRarity, boolean notCreatable) {}
    private record RecipeRow(String id, String type, RatedItem output, RatedItem required,
                             int count, double ingredientTotal, String exception) {}
    private record RecolorRow(RatedItem output, RatedItem required) {}
    private record Audit(List<RecipeRow> recipes, List<RecolorRow> recolors,
                         Map<String, RatedItem> items, List<String> failures) {}
}
