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
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Layer;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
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
        var resolved = TwohItemScarcity.snapshot(server);
        var items = new TreeMap<String, RatedItem>();
        resolved.items().forEach((id, value) -> {
            if (id.getNamespace().equals("minecraft")) {
                var item = BuiltInRegistries.ITEM.get(id);
                String rule = value.layer() == Layer.OVERRIDE
                        ? overrideRule(id, overrides) : value.layer().name().toLowerCase(Locale.ROOT);
                items.put(id.toString(), new RatedItem(id.toString(), value.value(), rule,
                        item.getDefaultInstance().getRarity().name(), item.getDefaultInstance().is(ItemCreation.NOT_CREATABLE)));
            }
        });

        var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var rows = new ArrayList<RecipeRow>();
        var failures = new ArrayList<String>();
        var usedLower = new LinkedHashSet<String>();
        var usedDynamic = new LinkedHashSet<String>();
        for (var entry : source.entrySet()) {
            String id = RECIPES.fileToId(entry.getKey()).toString();
            JsonObject json;
            try (var reader = new InputStreamReader(entry.getValue().get(), StandardCharsets.UTF_8)) {
                json = JsonParser.parseReader(reader).getAsJsonObject();
            }
            String type = json.get("type").getAsString();
            var shape = recipeShape(json, server.registryAccess(), ops);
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
            if (recolor.output().value() + EPSILON < plainBox.value()) {
                failures.add("minecraft:shulker_box_coloring -> " + recolor.output().id() + " " + recolor.output().value()
                        + " (" + recolor.output().rule() + ") < " + plainBox.id() + " " + plainBox.value());
            }
        }

        String report = System.getProperty("rotp.twoh.scarcityAudit");
        if (report != null) {
            var gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
            Files.writeString(Path.of(report), gson.toJson(new Audit(rows, recolors, items, failures)));
        }
        String summary = "%d vanilla recipes, %d fixed outputs, %d documented inversions, %d dynamic recipes, %d recolors, %d violations"
                .formatted(rows.size(), rows.stream().filter(row -> row.output() != null).count(), usedLower.size(),
                        rows.stream().filter(row -> row.output() == null).count(), recolors.size(), failures.size());
        LogUtils.getLogger().info("TWOH vanilla scarcity contract: {}", summary);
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
        helper.assertTrue(ItemCreation.price(player, item, 1, scarcity) == 14
                        && ItemCreation.price(player, item, 16, scarcity) == 284,
                "Expected first-take netherite prices 14 / 284 for 1 / 16");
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
            var commit = single.plan().commit(player, target);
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
        LogUtils.getLogger().info("TWOH H1-D3: netherite scarcity=288, wire=288, price(1/16)=14/284, left-arm cap=64");
        helper.succeed();
    }

    private static RecipeShape recipeShape(JsonObject json, HolderLookup.Provider registries,
            DynamicOps<JsonElement> ops) {
        var recipe = Recipe.CODEC.parse(ops, json).getOrThrow();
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

    private record RecipeShape(ItemStack output, List<Ingredient> ingredients) {}
    private record RatedItem(String id, double value, String rule, String vanillaRarity, boolean notCreatable) {}
    private record RecipeRow(String id, String type, RatedItem output, RatedItem required,
                             int count, double ingredientTotal, String exception) {}
    private record RecolorRow(RatedItem output, RatedItem required) {}
    private record Audit(List<RecipeRow> recipes, List<RecolorRow> recolors,
                         Map<String, RatedItem> items, List<String> failures) {}
}
