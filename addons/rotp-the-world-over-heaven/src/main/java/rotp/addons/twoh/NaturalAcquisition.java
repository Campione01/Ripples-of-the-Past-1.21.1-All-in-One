package rotp.addons.twoh;

import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.BlockColumnConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.MultifaceGrowthConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomBooleanFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.RootSystemConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.SimpleRandomFeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.configurations.VegetationPatchConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.placement.CountPlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition;
import net.minecraft.world.level.storage.loot.predicates.MatchTool;
import net.neoforged.neoforge.common.ItemAbilities;
import rotp.addons.twoh.overwrite.LootTableJson;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteLootScarcity;
import rotp.addons.twoh.overwrite.OverwriteOreScarcity;

final class NaturalAcquisition {
    private final DynamicOps<JsonElement> ops;
    private final Consumer<Supplier<String>> report;
    private final OverwriteOreScarcity.Estimates ore;
    private final Set<Block> featurePlants = new HashSet<>();
    private final Map<BlockState, String> states = new LinkedHashMap<>();
    private final Set<ConfiguredFeature<?, ?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<PlacedFeature> seenPlacements = Collections.newSetFromMap(new IdentityHashMap<>());

    private NaturalAcquisition(DynamicOps<JsonElement> ops, OverwriteOreScarcity.Estimates ore, Consumer<Supplier<String>> report) {
        this.ops = ops;
        this.ore = ore;
        this.report = report;
    }

    /** The first half: which blocks the world generation places. */
    static NaturalAcquisition placedBlocks(RegistryAccess registries, MinecraftServer server,
            OverwriteOreScarcity.Estimates ore, Consumer<Supplier<String>> report) {
        return placedBlocks(registries, server, ore, report, Runnable::run);
    }

    static NaturalAcquisition placedBlocks(RegistryAccess registries, MinecraftServer server,
            OverwriteOreScarcity.Estimates ore, Consumer<Supplier<String>> report, Consumer<Runnable> work) {
        var scan = new NaturalAcquisition(server.reloadableRegistries().get().createSerializationContext(JsonOps.INSTANCE), ore, report);
        scan.worldgen(registries, work);
        work.accept(() -> ore.expectedBlocksPerChunk().forEach((id, rate) -> {
            if (rate > 0 && Double.isFinite(rate) && !ore.blocks().containsKey(id)) {
                BuiltInRegistries.BLOCK.getOptional(id).ifPresent(block ->
                        scan.states.putIfAbsent(block.defaultBlockState(), "measured deposit " + id));
            }
        }));
        return scan;
    }

    /** The tables that {@link #evidence} reads. */
    Set<ResourceLocation> tables() {
        return states.keySet().stream().map(state -> state.getBlock().getLootTable().location()).collect(Collectors.toSet());
    }

    /** The second half: what the placed blocks give, with where it was seen. Lowers {@code prices} to match. */
    Map<ResourceLocation, String> evidence(MinecraftServer server, LootTableJson tables, OverwriteLootScarcity.Snapshot loot,
            Map<ResourceLocation, Double> prices, OverwriteCost cost) {
        return evidence(server, tables, loot, prices, cost, Runnable::run);
    }

    Map<ResourceLocation, String> evidence(MinecraftServer server, LootTableJson tables, OverwriteLootScarcity.Snapshot loot,
            Map<ResourceLocation, Double> prices, OverwriteCost cost, Consumer<Runnable> work) {
        var items = harvest(server, tables, work);
        // Only real placements can establish a natural source. A leaf's level-zero
        // propagation drop proves availability of the corresponding renewable sapling.
        states.forEach((state, source) -> work.accept(() -> {
            var block = state.getBlock();
            var table = block.getLootTable().location();
            loot.outputsByTable().getOrDefault(table, Map.of()).forEach((id, chance) -> {
                var output = BuiltInRegistries.ITEM.get(id);
                if (output == block.asItem()) return;
                prices.merge(id, cost.lootScarcity(chance, 1), Math::min);
                if (state.is(BlockTags.LEAVES) && output instanceof BlockItem plant
                        && plant.getBlock().defaultBlockState().is(BlockTags.SAPLINGS)) {
                    items.putIfAbsent(id, source + " via " + table + "@" + chance);
                }
            });
        }));
        return Collections.unmodifiableMap(items);
    }

    private void worldgen(RegistryAccess registries, Consumer<Runnable> work) {
        registries.registry(Registries.NOISE_SETTINGS).ifPresent(settings -> settings.holders().forEach(holder -> work.accept(() -> {
            String source = "noise " + holder.key().location();
            states.putIfAbsent(holder.value().defaultBlock(), source + " default");
            try {
                var rules = SurfaceRules.RuleSource.CODEC.encodeStart(ops, holder.value().surfaceRule())
                        .getOrThrow(IllegalArgumentException::new);
                surface(rules.getAsJsonObject(), source + " surface");
            } catch (RuntimeException problem) {
                report.accept(() -> "Cannot read surface rules for " + holder.key().location() + ": " + problem.getMessage());
            }
        })));
        registries.registry(Registries.CONFIGURED_FEATURE).ifPresent(features -> features.holders().forEach(holder ->
                work.accept(() -> configured(holder.value(), "feature " + holder.key().location()))));
        registries.registry(Registries.BIOME).ifPresent(biomes -> biomes.holders().forEach(biome -> work.accept(() -> {
            for (var step : biome.value().getGenerationSettings().features()) {
                for (var placed : step) {
                    placement(placed, "biome " + biome.key().location());
                }
            }
        })));
    }

    // Follow rule outputs only. Stop a sequence at its first unconditional result.
    private boolean surface(JsonObject rule, String source) {
        switch (rule.get("type").getAsString()) {
            case "minecraft:sequence" -> {
                for (var child : rule.getAsJsonArray("sequence")) {
                    if (surface(child.getAsJsonObject(), source)) {
                        return true;
                    }
                }
            }
            case "minecraft:condition" -> surface(rule.getAsJsonObject("then_run"), source);
            case "minecraft:block" -> {
                outputs(rule.get("result_state"), source);
                return true;
            }
            case "minecraft:bandlands" -> {
                palette(BlockTags.BADLANDS_TERRACOTTA, source);
                return true;
            }
        }
        return false;
    }

    private void palette(TagKey<Block> tag, String source) {
        for (var holder : BuiltInRegistries.BLOCK.getTagOrEmpty(tag)) {
            states.putIfAbsent(holder.value().defaultBlockState(), source + " #" + tag.location());
        }
    }

    private void placement(Holder<PlacedFeature> holder, String source) {
        try {
            var placed = holder.value();
            // Biomes share most of their placements.
            if (!seenPlacements.add(placed)) return;
            // Named configurations are accounted for by the supplied registry, including in filtered snapshots.
            if (placed.feature().unwrapKey().isEmpty() && active(placed)) {
                String label = holder.unwrapKey().map(k -> "placement " + k.location()).orElse(source);
                var configured = placed.feature().value();
                configured(configured, label + " inline " + BuiltInRegistries.FEATURE.getKey(configured.feature()));
            }
        } catch (RuntimeException problem) {
            report.accept(() -> "Cannot read placement in " + source + ": " + problem.getMessage());
        }
    }

    private void placed(Block block, String source) {
        featurePlants.add(block);
        states.putIfAbsent(block.defaultBlockState(), source + " placed " + BuiltInRegistries.BLOCK.getKey(block));
    }

    private void configured(ConfiguredFeature<?, ?> configured, String source) {
        if (!seen.add(configured)) {
            return;
        }
        try {
            var feature = configured.feature();
            if (feature == Feature.KELP) {
                placed(Blocks.KELP, source);
                placed(Blocks.KELP_PLANT, source);
            } else if (feature == Feature.VINES) {
                placed(Blocks.VINE, source);
            } else if (feature == Feature.TWISTING_VINES) {
                placed(Blocks.TWISTING_VINES, source);
                placed(Blocks.TWISTING_VINES_PLANT, source);
            } else if (feature == Feature.WEEPING_VINES) {
                placed(Blocks.WEEPING_VINES, source);
                placed(Blocks.WEEPING_VINES_PLANT, source);
            } else if (feature == Feature.CHORUS_PLANT) {
                placed(Blocks.CHORUS_PLANT, source);
                placed(Blocks.CHORUS_FLOWER, source);
            } else if (feature == Feature.SEA_PICKLE) {
                placed(Blocks.SEA_PICKLE, source);
            }
            if (feature == Feature.CORAL_TREE || feature == Feature.CORAL_CLAW || feature == Feature.CORAL_MUSHROOM) {
                palette(BlockTags.CORAL_BLOCKS, source);
                palette(BlockTags.CORALS, source);
                palette(BlockTags.WALL_CORALS, source);
            }
            // DripstoneUtils places these directly. DRIPSTONE_REPLACEABLE describes the substrate.
            if (feature == Feature.DRIPSTONE_CLUSTER || feature == Feature.POINTED_DRIPSTONE) {
                states.putIfAbsent(Blocks.POINTED_DRIPSTONE.defaultBlockState(), source);
                states.putIfAbsent(Blocks.DRIPSTONE_BLOCK.defaultBlockState(), source);
            } else if (feature == Feature.LARGE_DRIPSTONE) {
                states.putIfAbsent(Blocks.DRIPSTONE_BLOCK.defaultBlockState(), source);
            }
            if (configured.config() instanceof OreConfiguration ore && ore.size <= 0) {
                return;
            }
            if (configured.config() instanceof VegetationPatchConfiguration patch
                    && !BuiltInRegistries.BLOCK.getTagOrEmpty(patch.replaceable).iterator().hasNext()) {
                return;
            }
            if (configured.config() instanceof MultifaceGrowthConfiguration growth && growth.canBePlacedOn.size() > 0) {
                var face = growth.canPlaceOnFloor ? Direction.DOWN : growth.canPlaceOnCeiling ? Direction.UP : Direction.NORTH;
                if (growth.canPlaceOnFloor || growth.canPlaceOnCeiling || growth.canPlaceOnWall) {
                    states.putIfAbsent(growth.placeBlock.defaultBlockState()
                            .setValue(MultifaceBlock.getFaceProperty(face), true), source);
                }
            }
            if (configured.config() instanceof BlockColumnConfiguration column) {
                for (var layer : column.layers()) {
                    if (layer.height().getMaxValue() > 0) {
                        outputs(BlockStateProvider.CODEC.encodeStart(ops, layer.state())
                                .getOrThrow(IllegalArgumentException::new), source);
                    }
                }
                return;
            }
            nested(configured, source);
            var data = ConfiguredFeature.DIRECT_CODEC.encodeStart(ops, configured)
                    .getOrThrow(IllegalArgumentException::new).getAsJsonObject();
            outputs(data.get("config"), source);
        } catch (RuntimeException problem) {
            report.accept(() -> "Cannot read " + source + ": " + problem.getMessage());
        }
    }

    private void nested(ConfiguredFeature<?, ?> configured, String source) {
        switch (configured.config()) {
            case RandomPatchConfiguration patch when patch.tries() > 0 -> placement(patch.feature(), source);
            case VegetationPatchConfiguration patch when patch.vegetationChance > 0 ->
                    placement(patch.vegetationFeature, source);
            case RootSystemConfiguration roots -> placement(roots.treeFeature, source);
            case SimpleRandomFeatureConfiguration selector -> selector.features.forEach(p -> placement(p, source));
            case RandomBooleanFeatureConfiguration selector -> {
                placement(selector.featureTrue, source);
                placement(selector.featureFalse, source);
            }
            case RandomFeatureConfiguration selector -> {
                for (var option : selector.features) {
                    if (option.chance > 0) {
                        placement(option.feature, source);
                    }
                    if (option.chance >= 1) {
                        return;
                    }
                }
                placement(selector.defaultFeature, source);
            }
            default -> {}
        }
    }

    // Only descend through output fields. In particular target, valid_base_block, if_true and placement
    // predicates can also contain complete block states, but they never place those states.
    private void outputs(JsonElement value, String source) {
        if (value == null || value.isJsonPrimitive()) {
            return;
        }
        if (value.isJsonArray()) {
            value.getAsJsonArray().forEach(child -> outputs(child, source));
            return;
        }
        var obj = value.getAsJsonObject();
        if (obj.has("Name")) {
            BlockState.CODEC.parse(ops, obj).result().ifPresent(state -> states.putIfAbsent(state, source));
            return;
        }
        if (obj.has("predicate_type") || obj.has("type") && BuiltInRegistries.BLOCK_PREDICATE_TYPE
                .containsKey(ResourceLocation.parse(obj.get("type").getAsString()))) {
            return;
        }
        for (var field : obj.entrySet()) {
            switch (field.getKey()) {
                case "state", "states", "default_state", "high_states", "low_states", "result_state",
                        "stem_state", "hat_state", "decor_state", "contents", "rim", "ground_state",
                        "targets", "blocks", "inner_placements", "decorators", "root_placer", "above_root_placement",
                        "mangrove_root_placement", "to_place", "fluid", "barrier", "provider", "source", "entries",
                        "data", "fallback", "rules", "then" -> outputs(field.getValue(), source);
                default -> {
                    if (field.getKey().endsWith("_provider")) {
                        outputs(field.getValue(), source);
                    }
                }
            }
        }
    }

    // Never seed an item from its own loot table without a placed state.
    private Map<ResourceLocation, String> harvest(MinecraftServer server, LootTableJson tables, Consumer<Runnable> work) {
        var items = new LinkedHashMap<ResourceLocation, String>();
        var pick = new ItemStack(Items.NETHERITE_PICKAXE);
        var shovel = new ItemStack(Items.NETHERITE_SHOVEL);
        var shears = new ItemStack(Items.SHEARS);
        var silk = server.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(Enchantments.SILK_TOUCH);
        var silkPick = pick.copy();
        var silkShovel = shovel.copy();
        silk.ifPresent(enchantment -> {
            silkPick.enchant(enchantment, 1);
            silkShovel.enchant(enchantment, 1);
        });
        states.forEach((state, source) -> work.accept(() -> {
            var block = state.getBlock();
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (ore.blocks().containsKey(id)) {
                return;
            }
            try {
                if (state.isAir() || state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) < 0) {
                    return;
                }
                var table = tables.read(block.getLootTable().location())
                        .getOrThrow(IllegalArgumentException::new).getAsJsonObject();
                String proof = source + " -> " + id;
                // Some vanilla features place a whole plant whose table only describes
                // harvesting a different part. The feature itself proves the plant state.
                if (featurePlants.contains(block) && block.asItem() != Items.AIR) {
                    items.putIfAbsent(BuiltInRegistries.ITEM.getKey(block.asItem()), source);
                }
                boolean dig = state.is(BlockTags.MINEABLE_WITH_SHOVEL);
                collect(table, state, dig ? shovel : pick, proof + " ordinary", items);
                if (silk.isPresent()) {
                    collect(table, state, dig ? silkShovel : silkPick, proof + " Silk Touch", items);
                }
                collect(table, state, shears, proof + " shears", items);
            } catch (RuntimeException problem) {
                report.accept(() -> "Cannot read natural drops for " + id + ": " + problem.getMessage());
            }
        }));
        return items;
    }

    private void collect(JsonObject table, BlockState state, ItemStack tool, String proof,
            Map<ResourceLocation, String> items) {
        if (!state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state)) {
            drops(table, new Harvest(ops, tool, state), reason -> report.accept(() -> "Natural drops for " + proof + ": " + reason.get()))
                    .forEach(item -> items.putIfAbsent(item, proof));
        }
    }

    private static boolean active(PlacedFeature placed) {
        for (var modifier : placed.placement()) {
            if (modifier instanceof CountPlacement count) {
                var encoded = CountPlacement.CODEC.codec().encodeStart(JsonOps.INSTANCE, count)
                        .getOrThrow(IllegalArgumentException::new).getAsJsonObject();
                if (IntProvider.NON_NEGATIVE_CODEC.parse(JsonOps.INSTANCE, encoded.get("count"))
                        .getOrThrow(IllegalArgumentException::new).getMaxValue() <= 0) {
                    return false;
                }
            }
        }
        return true;
    }

    static Set<ResourceLocation> drops(JsonObject table, DynamicOps<JsonElement> ops) {
        return drops(table, new Harvest(ops, new ItemStack(Items.NETHERITE_PICKAXE), null), ignored -> {});
    }

    private static Set<ResourceLocation> drops(JsonObject table, Harvest harvest, Consumer<Supplier<String>> report) {
        if (!table.has("pools") || hasFunctions(table)) {
            return Set.of();
        }
        var items = new HashSet<ResourceLocation>();
        for (var element : table.getAsJsonArray("pools")) {
            try {
                var pool = element.getAsJsonObject();
                var entries = pool.getAsJsonArray("entries");
                if (entries.size() == 1 && !hasFunctions(pool) && ordinaryRoll(pool) && harvest.matches(pool)) {
                    drop(entries.get(0).getAsJsonObject(), harvest, items);
                }
            } catch (RuntimeException problem) {
                report.accept(() -> "skipped pool: " + problem.getMessage());
            }
        }
        return Set.copyOf(items);
    }

    private static boolean ordinaryRoll(JsonObject pool) {
        return (!pool.has("rolls") || pool.get("rolls").isJsonPrimitive() && pool.get("rolls").getAsDouble() == 1)
                && (!pool.has("bonus_rolls") || pool.get("bonus_rolls").isJsonPrimitive()
                        && pool.get("bonus_rolls").getAsDouble() == 0);
    }

    private static boolean hasFunctions(JsonObject node) {
        return node.has("functions") && !node.getAsJsonArray("functions").isEmpty();
    }

    // Alternatives stop on a matching entry even if its item or functions are unsupported.
    private static boolean drop(JsonObject entry, Harvest harvest, Set<ResourceLocation> items) {
        if (!harvest.matches(entry)) {
            return false;
        }
        if (entry.has("weight") && entry.get("weight").getAsInt() != 1
                || entry.has("quality") && entry.get("quality").getAsInt() != 0 || !harvest.positiveCount(entry)) {
            return true;
        }
        var type = entry.get("type").getAsString();
        if (type.equals("minecraft:alternatives")) {
            for (var child : entry.getAsJsonArray("children")) {
                if (drop(child.getAsJsonObject(), harvest, items)) {
                    return true;
                }
            }
            return false;
        }
        if (type.equals("minecraft:item")) {
            var item = ResourceLocation.parse(entry.get("name").getAsString());
            if (BuiltInRegistries.ITEM.get(item) != Items.AIR) {
                items.add(item);
            }
        }
        return true;
    }

    private record Harvest(DynamicOps<JsonElement> ops, ItemStack tool, BlockState state) {
        private boolean matches(JsonObject node) {
            if (node.has("conditions")) {
                for (var element : node.getAsJsonArray("conditions")) {
                    if (!test(element.getAsJsonObject())) {
                        return false;
                    }
                }
            }
            return true;
        }

        private boolean test(JsonObject condition) {
            return switch (condition.get("condition").getAsString()) {
                case "minecraft:survives_explosion" -> true;
                case "neoforge:can_item_perform_ability" -> {
                    if (!"shears_dig".equals(condition.get("ability").getAsString())) {
                        throw new IllegalArgumentException("unsupported tool ability");
                    }
                    yield tool.canPerformAction(ItemAbilities.SHEARS_DIG);
                }
                case "minecraft:match_tool" -> {
                    var match = MatchTool.CODEC.codec().parse(ops, condition).getOrThrow(IllegalArgumentException::new);
                    yield match.predicate().isEmpty() || match.predicate().get().test(tool);
                }
                case "minecraft:inverted" -> !test(condition.getAsJsonObject("term"));
                case "minecraft:any_of", "minecraft:all_of" -> {
                    boolean all = condition.get("condition").getAsString().equals("minecraft:all_of");
                    for (var term : condition.getAsJsonArray("terms")) {
                        if (test(term.getAsJsonObject()) != all) {
                            yield !all;
                        }
                    }
                    yield all;
                }
                case "minecraft:block_state_property" -> {
                    var required = LootItemBlockStatePropertyCondition.CODEC.codec().parse(ops, condition)
                            .getOrThrow(IllegalArgumentException::new);
                    yield state != null && state.is(required.block())
                            && (required.properties().isEmpty() || required.properties().get().matches(state));
                }
                default -> throw new IllegalArgumentException("unsupported condition " + condition.get("condition"));
            };
        }

        // A deterministic minimum keeps count-preserving mining functions without pricing chance drops.
        private boolean positiveCount(JsonObject entry) {
            if (!hasFunctions(entry)) {
                return true;
            }
            int count = 1;
            for (var element : entry.getAsJsonArray("functions")) {
                var function = element.getAsJsonObject();
                if (!matches(function)) {
                    continue;
                }
                switch (function.get("function").getAsString()) {
                    case "minecraft:explosion_decay" -> {}
                    case "minecraft:set_count" -> {
                        var amount = function.get("count");
                        if (amount.isJsonObject() && "minecraft:uniform".equals(amount.getAsJsonObject().get("type").getAsString())) {
                            amount = amount.getAsJsonObject().get("min");
                        }
                        if (!amount.isJsonPrimitive()) {
                            return false;
                        }
                        count = (function.has("add") && function.get("add").getAsBoolean() ? count : 0) + amount.getAsInt();
                    }
                    case "minecraft:apply_bonus" -> {
                        if (!Set.of("minecraft:ore_drops", "minecraft:uniform_bonus_count", "minecraft:binomial_with_bonus_count")
                                .contains(function.get("formula").getAsString())) {
                            return false;
                        }
                    }
                    case "minecraft:limit_count" -> {
                        var limit = function.getAsJsonObject("limit");
                        if (limit.has("max")) {
                            count = Math.min(count, limit.get("max").getAsInt());
                        }
                    }
                    default -> {
                        return false;
                    }
                }
            }
            return count > 0;
        }
    }
}
