package rotp.addons.twoh.overwrite;

import java.util.AbstractMap;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.StemBlock;
import rotp.core.api.entity.BossLikeEntities;

/** What loot is worth by its best chance ({@link BaseLootChances}). A block's own table counts by its plain pools only. */
public final class OverwriteLootScarcity {
    private OverwriteLootScarcity() {}

    public record Snapshot(Map<ResourceLocation, Double> items,
                           Map<ResourceLocation, Map<ResourceLocation, Double>> outputsByTable) {
        public Snapshot {
            items = new Prices(items, outputsByTable);
        }
    }

    // Preserve independent entity odds alongside the immutable minimum over all loot.
    // A chest may price an unresolved input, but cannot compete with its recipe.
    static final class Prices extends AbstractMap<ResourceLocation, Double> {
        private final Map<ResourceLocation, Double> all;
        private final Map<ResourceLocation, Double> entities = new TreeMap<>();

        private Prices(Map<ResourceLocation, Double> items,
                Map<ResourceLocation, Map<ResourceLocation, Double>> tables) {
            all = Map.copyOf(items);
            tables.forEach((id, drops) -> {
                if (id.getPath().startsWith("entities/")) {
                    drops.forEach((item, chance) -> entities.merge(item, chance, Math::max));
                }
            });
        }

        @Override public Set<Entry<ResourceLocation, Double>> entrySet() { return all.entrySet(); }
        @Override public Double get(Object key) { return all.get(key); }

        Double entityPrice(ResourceLocation item, OverwriteCost cost) {
            var chance = entities.get(item);
            return chance == null ? null : Math.max(all.get(item), cost.lootScarcity(chance, 1));
        }
    }

    public static Snapshot build(LootTableJson tables, List<ScarcityRecipe> recipes, OverwriteCost cost,
            Map<ResourceLocation, OverwriteScarcity.Value> entityValues, Consumer<Supplier<String>> report) {
        return build(tables, recipes, cost, entityValues, report, Runnable::run).get();
    }

    public static Supplier<Snapshot> build(LootTableJson tables, List<ScarcityRecipe> recipes, OverwriteCost cost,
            Map<ResourceLocation, OverwriteScarcity.Value> entityValues, Consumer<Supplier<String>> report, Consumer<Runnable> steps) {
        var reader = new BaseLootChances(tables.ops(), tables::read, report);
        var chances = new TreeMap<ResourceLocation, Map<ResourceLocation, Double>>();
        var sources = new TreeMap<ResourceLocation, Candidate>();
        var bossTables = BossTables.of(entityValues);
        var crafted = ScarcityRecipe.craftedBlocks(recipes);
        var returns = new TreeMap<ResourceLocation, Block>();
        var ownTables = new HashSet<ResourceLocation>();
        for (var block : BuiltInRegistries.BLOCK) {
            ownTables.add(block.getLootTable().location());
            if (block instanceof CandleCakeBlock || block instanceof AttachedStemBlock) {
                returns.put(block.getLootTable().location(), block);
            }
        }
        var ids = tables.ids();
        ids.forEach(id -> steps.accept(() -> tables.cache(id)));
        ids.forEach(id -> steps.accept(() -> {
            var drops = reader.of(id);
            if (drops.equipment()) return;
            boolean blockTable = id.getPath().startsWith("blocks/") || ownTables.contains(id);
            // A conditional drop of a block is worth what the block is worth, so it is no source by itself.
            var tableChances = new TreeMap<>(blockTable ? drops.plain() : drops.all());
            // Recovering a placed block (including a candle on a cake or a planted seed) cannot
            // bootstrap its own crafting cost. Keep unrelated drops and independent loot tables.
            tableChances.keySet().removeIf(item -> {
                var output = BuiltInRegistries.ITEM.get(item);
                return crafted.contains(output) && output instanceof BlockItem placed
                        && (placed.getBlock().getLootTable().location().equals(id)
                            || returns.get(id) instanceof CandleCakeBlock && placed.getBlock() instanceof CandleBlock
                            || returns.get(id) instanceof AttachedStemBlock && placed.getBlock() instanceof StemBlock);
            });
            // Inspect conditional drops only as evidence for their originating block.
            // The caller knows which blocks actually generate or are protected deposits.
            if (blockTable) {
                var branches = new TreeMap<>(tableChances);
                drops.all().forEach((item, chance) -> {
                    if (!crafted.contains(BuiltInRegistries.ITEM.get(item))
                            || !id.equals(BuiltInRegistries.BLOCK.get(item).getLootTable().location())) {
                        branches.merge(item, chance, Math::max);
                    }
                });
                if (!branches.isEmpty()) chances.put(id, Map.copyOf(branches));
            } else if (!tableChances.isEmpty()) {
                chances.put(id, Map.copyOf(tableChances));
            }
            double boss = blockTable ? bossTables.named().getOrDefault(id, 1.0) : bossTables.factor(id);
            tableChances.forEach((item, chance) -> sources.merge(item, new Candidate(chance, boss, boss > 1.0),
                    Candidate::combine));
        }));
        return () -> prices(cost, sources, chances);
    }

    private static Snapshot prices(OverwriteCost cost, Map<ResourceLocation, Candidate> sources,
            Map<ResourceLocation, Map<ResourceLocation, Double>> chances) {
        var values = new LinkedHashMap<ResourceLocation, Double>();
        sources.forEach((id, best) -> values.put(id, cost.lootScarcity(best.chance(), best.bossOnly() ? best.boss() : 1.0)));
        return new Snapshot(Map.copyOf(values), Map.copyOf(chances));
    }

    /**
     * How much dearer the drops of a boss are, by its table: as strong as the boss is.
     *
     * @param named     the tables that a being has as its own, with their factors
     * @param creatures the strength of each living being
     * @param least     the strength of the weakest known boss
     */
    record BossTables(Map<ResourceLocation, Double> named, Map<ResourceLocation, Double> creatures, double least) {
        // Some mods let a boss drop from a table in such a folder by code; its own table is empty then.
        private static final Set<String> FOLDERS = Set.of("boss", "bosses");

        private static BossTables of(Map<ResourceLocation, OverwriteScarcity.Value> entityValues) {
            var named = new TreeMap<ResourceLocation, Double>();
            var creatures = new TreeMap<ResourceLocation, Double>();
            double least = Double.POSITIVE_INFINITY;
            for (var type : BuiltInRegistries.ENTITY_TYPE) {
                var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
                var value = entityValues.get(id);
                boolean boss = BossLikeEntities.is(type) && value != null;
                if (boss) least = Math.min(least, value.value());
                if (value != null && DefaultAttributes.hasSupplier(type)) creatures.put(id, value.value());
                named.merge(type.getDefaultLootTable().location(), boss ? value.value() : 1.0, Math::min);
            }
            return new BossTables(named, creatures, least == Double.POSITIVE_INFINITY ? 1 : least);
        }

        double factor(ResourceLocation table) {
            var own = named.get(table);
            if (own != null) return own;
            var path = List.of(table.getPath().split("/"));
            if (Collections.disjoint(path.subList(0, path.size() - 1), FOLDERS)) return 1;
            return creatures.getOrDefault(table.withPath(path.getLast()), least);
        }
    }

    private record Candidate(double chance, double boss, boolean bossOnly) {
        Candidate combine(Candidate other) {
            double factor = chance == other.chance ? Math.min(boss, other.boss)
                    : chance > other.chance ? boss : other.boss;
            return new Candidate(Math.max(chance, other.chance), factor, bossOnly && other.bossOnly);
        }
    }
}
