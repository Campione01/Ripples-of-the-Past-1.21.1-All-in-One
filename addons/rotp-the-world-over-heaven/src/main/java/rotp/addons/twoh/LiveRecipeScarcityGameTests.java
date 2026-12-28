package rotp.addons.twoh;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.LootTableJson;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteLootScarcity;
import rotp.addons.twoh.overwrite.OverwriteNativeScarcity;
import rotp.addons.twoh.overwrite.OverwriteOreScarcity;
import rotp.addons.twoh.overwrite.OverwriteScarcity;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Layer;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Snapshot;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Value;
import rotp.addons.twoh.overwrite.ScarcityRecipe;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LiveRecipeScarcityGameTests {
    private LiveRecipeScarcityGameTests() {}

    @GameTest(template = "empty", batch = "twoh_vanilla_scarcity")
    public static void liveVanillaRecipeOutputsRespectScarcity(GameTestHelper helper) throws IOException {
        VanillaRecipeScarcityGameTests.audit(helper, true);
    }

    static String alternative(MinecraftServer server, Snapshot prices, ItemStack output, double price) {
        var layer = prices.item(output.getItem()).layer();
        if (layer == Layer.LOOT) {
            var registries = server.registryAccess();
            var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
            var overrides = OverwriteScarcity.nativeOverrides(OverwriteScarcity.Rules.read(server.getResourceManager(), ignored -> {}),
                    registries.registryOrThrow(Registries.ENCHANTMENT));
            var entities = OverwriteNativeScarcity.entityValues(registries, cost, overrides.entities(), ignored -> {});
            var recipes = ScarcityRecipe.of(server.getRecipeManager().getRecipes(), registries, ignored -> {});
            var loot = OverwriteLootScarcity.build(new LootTableJson(server, Set.of()), recipes, cost, entities, ignored -> {});
            var item = BuiltInRegistries.ITEM.getKey(output.getItem());
            if (!Double.valueOf(price).equals(loot.items().get(item))) return null;
            return loot.outputsByTable().entrySet().stream()
                    .filter(e -> !e.getKey().getNamespace().equals("minecraft") && e.getValue().containsKey(item))
                    .filter(e -> Math.abs(cost.lootScarcity(e.getValue().get(item), 1) - price) <= 1e-9)
                    .map(e -> e.getKey().toString()).sorted().findFirst().orElse(null);
        }
        if (layer != Layer.RECIPE) return null;
        for (var holder : server.getRecipeManager().getRecipes()) {
            if (holder.id().getNamespace().equals("minecraft")) continue;
            var result = holder.value().getResultItem(server.registryAccess());
            if (!result.is(output.getItem()) || result.isEmpty()) continue;
            double unit = unitPrice(prices, holder, result.getCount());
            if (Math.abs(unit - price) <= 1e-9) return holder.id().toString();
        }
        return null;
    }

    private static double unitPrice(Snapshot prices, RecipeHolder<?> holder, int count) {
        double total = 0;
        for (var slot : holder.value().getIngredients()) {
            if (slot.isEmpty()) continue;
            total += Arrays.stream(slot.getItems()).filter(stack -> !stack.isEmpty())
                    .mapToDouble(stack -> prices.item(stack.getItem()).value()).min().orElse(Double.POSITIVE_INFINITY);
        }
        if (!(total > 0) || !Double.isFinite(total) || count <= 0) return Double.POSITIVE_INFINITY;
        return new OverwriteCost(OverwriteDefinitions.current().tuning()).boundedScarcity(total / count);
    }

    @GameTest(template = "empty", batch = "twoh_vanilla_scarcity")
    public static void liveTerrainAndCommonAcquisitionStayAffordable(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var prices = TwohItemScarcity.snapshot(server);
        var ore = OverwriteOreScarcity.estimate(server.registryAccess(), OverwriteDefinitions.current().tuning(), s -> {});
        var errors = new ArrayList<String>();
        for (var item : List.of(Items.STONE, Items.DEEPSLATE, Items.COBBLED_DEEPSLATE,
                Items.SUGAR_CANE, Items.PAPER, Items.MOSS_BLOCK)) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            var value = prices.item(item);
            LogUtils.getLogger().info("TWOH live band {} {}", id, value);
            double max = item == Items.STONE ? 1 : item == Items.DEEPSLATE || item == Items.COBBLED_DEEPSLATE ? 3 : 4;
            if (ore.blocks().containsKey(id) || ore.items().containsKey(id) || value.layer() == Layer.WORLDGEN
                    || item == Items.STONE && value.layer() != Layer.OVERRIDE
                    || !(value.value() >= 1 && value.value() <= max)) errors.add(id + " " + value);
        }
        for (var item : List.of(Items.RED_SANDSTONE_SLAB, Items.CRIMSON_STEM, Items.STRIPPED_CHERRY_LOG,
                Items.WHITE_CONCRETE, Items.OXIDIZED_COPPER, Items.GOLDEN_APPLE, Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE)) {
            var value = prices.item(item);
            LogUtils.getLogger().info("TWOH live band {} {}", BuiltInRegistries.ITEM.getKey(item), value);
            if (item == Items.GOLDEN_APPLE || item == Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE) {
                double expected = item == Items.GOLDEN_APPLE ? 104.8
                        : 7 * prices.item(Items.DIAMOND).value() + prices.item(Items.NETHERRACK).value();
                if (value.layer() != Layer.RECIPE || Math.abs(value.value() - expected) > 1e-9) errors.add(item + " " + value);
            } else if (item == Items.OXIDIZED_COPPER) {
                // Weathering is one to one. A copper block contains nine anchored ingots.
                if (value.value() != prices.item(Items.COPPER_BLOCK).value()) errors.add(item + " " + value);
            } else if (!(value.value() >= 1 && value.value() <= 10)) errors.add(item + " " + value);
        }
        for (var item : List.of(Items.WHITE_WOOL, Items.LEATHER, Items.BIRCH_SAPLING, Items.BLAZE_ROD,
                Items.CLAY_BALL, Items.BRICKS, Items.KELP, Items.CARVED_PUMPKIN)) {
            var value = prices.item(item);
            LogUtils.getLogger().info("TWOH live band {} {}", BuiltInRegistries.ITEM.getKey(item), value);
            if (!(value.value() >= 1 && value.value() <= 10)) errors.add(item + " " + value);
        }
        for (var item : List.of(Items.DIAMOND_SWORD, Items.CAKE)) {
            if (prices.item(item).layer() != Layer.RECIPE) errors.add("loot displaced recipe " + item);
        }
        for (var item : List.of(Items.IRON_ORE, Items.DEEPSLATE_IRON_ORE, Items.GOLD_ORE, Items.ANCIENT_DEBRIS)) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (!ore.blocks().containsKey(id) || !ore.items().containsKey(id)) errors.add("missing ore " + id);
        }
        for (var rock : List.of(Items.GRANITE, Items.ANDESITE, Items.DIORITE, Items.TUFF)) {
            if (!prices.item(rock).equals(new Value(2, Layer.WORLDGEN))) errors.add("decorative deposit " + rock);
        }
        for (var item : List.of(Items.BEACON, Items.CONDUIT, Items.SHULKER_BOX)) {
            if (prices.item(item).layer() != Layer.RECIPE) errors.add("circular block return " + item);
        }
        helper.assertTrue(errors.isEmpty(), "Live scarcity: " + errors);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_vanilla_scarcity")
    public static void starterItemLimitIncludesFortyOnly(GameTestHelper helper) {
        var limits = TwohCorpseLimits.forParts(TheWorldOverHeavenAddon.id("form"), Set.of());
        helper.assertTrue(TwohCorpseLimits.formItemEligible(limits, true, true, true, 40)
                && !TwohCorpseLimits.formItemEligible(limits, true, true, true, 41), "Starter rarity boundary");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_vanilla_scarcity")
    public static void ordinaryRockDropsFollowNonSilkBranch(GameTestHelper helper) {
        var ops = helper.getLevel().getServer().reloadableRegistries().get().createSerializationContext(JsonOps.INSTANCE);
        var table = JsonParser.parseString("""
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:alternatives","children":[
                  {"type":"minecraft:item","name":"minecraft:deepslate","conditions":[
                    {"condition":"minecraft:match_tool","predicate":{"predicates":{"minecraft:enchantments":[
                      {"enchantments":"minecraft:silk_touch","levels":{"min":1}}]}}}]},
                  {"type":"minecraft:item","name":"minecraft:cobbled_deepslate",
                   "conditions":[{"condition":"minecraft:survives_explosion"}]}]}]}]}
                """).getAsJsonObject();
        helper.assertValueEqual(NaturalAcquisition.drops(table, ops),
                Set.of(ResourceLocation.withDefaultNamespace("cobbled_deepslate")), "Ordinary host-rock drop");
        helper.succeed();
    }

    static void capture(String table, Snapshot stock, Map<ResourceLocation, Value> entities, Snapshot live,
            OverwriteLootScarcity.Snapshot loot, List<RecipeHolder<?>> recipes, MinecraftServer server,
            Map<ResourceLocation, String> natural) throws IOException {
        var registries = server.registryAccess();
        var lines = new ArrayList<String>();
        lines.add("kind\tid\tlayer\tvalue\tbits\teligible\tproof");
        stock.items().forEach((id, value) -> {
            if (!id.getNamespace().equals("minecraft")) return;
            String proof = natural.containsKey(id) ? "natural " + natural.get(id) : "";
            if (value.layer() == Layer.LOOT || value.layer() == Layer.WORLDGEN) {
                proof = loot.outputsByTable().entrySet().stream()
                        .filter(e -> e.getKey().getNamespace().equals("minecraft") && e.getValue().containsKey(id))
                        .filter(e -> value.layer() != Layer.WORLDGEN || e.getKey().getPath().startsWith("blocks/"))
                        .sorted(Map.Entry.comparingByKey())
                        .max(java.util.Comparator.<Map.Entry<ResourceLocation, Map<ResourceLocation, Double>>>
                                comparingDouble(e -> e.getValue().get(id))
                                .thenComparing(e -> e.getKey().getPath().startsWith("entities/")))
                        .map(e -> e.getKey() + "@" + e.getValue().get(id)).orElse("");
            } else if (value.layer() == Layer.RECIPE) {
                for (var holder : recipes) {
                    var result = holder.value().getResultItem(registries);
                    if (result.is(BuiltInRegistries.ITEM.get(id))
                            && Math.abs(unitPrice(stock, holder, result.getCount()) - value.value()) < 1e-6) {
                        var inputs = new java.util.TreeSet<String>();
                        for (var slot : holder.value().getIngredients()) {
                            if (slot.isEmpty()) continue;
                            Arrays.stream(slot.getItems()).filter(stack -> !stack.isEmpty())
                                    .min(java.util.Comparator.comparingDouble(stack -> stock.item(stack.getItem()).value()))
                                    .ifPresent(stack -> inputs.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
                        }
                        proof = holder.id() + " <- " + String.join(",", inputs);
                        break;
                    }
                }
            }
            if (value.layer() == Layer.RECIPE && natural.containsKey(id)) {
                proof += " | natural " + natural.get(id);
            }
            lines.add(row("item", id, value, proof));
        });
        stock.blocks().forEach((id, value) -> {
            if (id.getNamespace().equals("minecraft")) lines.add(row("block", id, value, ""));
        });
        entities.forEach((id, value) -> {
            if (id.getNamespace().equals("minecraft")) lines.add(row("entity", id, value, ""));
        });
        var witnesses = new java.util.TreeMap<ResourceLocation, String>();
        server.getRecipeManager().getRecipes().stream().sorted(java.util.Comparator.comparing((RecipeHolder<?> holder) -> holder.id()))
                .forEach(holder -> {
                    var result = holder.value().getResultItem(registries);
                    if (result.isEmpty()) return;
                    var id = BuiltInRegistries.ITEM.getKey(result.getItem());
                    var value = live.items().get(id);
                    if (value.layer() != Layer.RECIPE
                            || Math.abs(unitPrice(live, holder, result.getCount()) - value.value()) >= 1e-6) return;
                    var inputs = new java.util.TreeSet<String>();
                    for (var slot : holder.value().getIngredients()) {
                        if (slot.isEmpty()) continue;
                        Arrays.stream(slot.getItems()).filter(stack -> !stack.isEmpty())
                                .min(java.util.Comparator.comparingDouble(stack -> live.item(stack.getItem()).value()))
                                .ifPresent(stack -> inputs.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
                    }
                    witnesses.putIfAbsent(id, holder.id() + " <- " + String.join(",", inputs));
                });
        loot.outputsByTable().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                entry.getValue().forEach((id, chance) -> {
                    var value = live.items().get(id);
                    if (value != null && value.layer() == Layer.LOOT
                            && Math.abs(new OverwriteCost(OverwriteDefinitions.current().tuning())
                                    .lootScarcity(chance, 1) - value.value()) < 1e-6) {
                        witnesses.putIfAbsent(id, entry.getKey() + "@" + chance);
                    }
                }));
        live.items().forEach((id, value) -> lines.add(row("live", id, value, witnesses.getOrDefault(id, ""))));
        Files.write(Path.of(table), lines);
    }

    private static String row(String kind, ResourceLocation id, Value value, String proof) {
        boolean eligible = false;
        if (kind.equals("item") || kind.equals("live")) {
            var item = BuiltInRegistries.ITEM.get(id);
            var stack = item.getDefaultInstance();
            eligible = item != Items.AIR && !(item instanceof SpawnEggItem) && !StandProof.protects(stack)
                    && !stack.is(ItemCreation.NOT_CREATABLE) && !stack.is(ItemCreation.FORM_FORBIDDEN)
                    && stack.getRarity() == Rarity.COMMON && value.value() <= 40;
        }
        return kind + "\t" + id + "\t" + value.layer() + "\t" + value.value() + "\t"
                + Long.toHexString(Double.doubleToRawLongBits(value.value())) + "\t" + eligible + "\t" + proof;
    }
}
