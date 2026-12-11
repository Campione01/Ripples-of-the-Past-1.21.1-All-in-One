package rotp.addons.twoh.overwrite;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.loot.LootTable;
import rotp.core.api.entity.BossLikeEntities;

/** Reads weights from direct item pools without depending on private loot implementation fields. */
public final class OverwriteLootScarcity {
    private OverwriteLootScarcity() {}

    public record Snapshot(Map<ResourceLocation, Double> items,
                           Map<ResourceLocation, Map<ResourceLocation, Double>> outputsByTable) {}

    public static Snapshot build(MinecraftServer server, OverwriteCost cost,
            Map<ResourceLocation, OverwriteScarcity.Value> entityValues, Consumer<String> report) {
        var reloadable = server.reloadableRegistries();
        var ops = reloadable.get().createSerializationContext(JsonOps.INSTANCE);
        var chances = new TreeMap<ResourceLocation, Map<ResourceLocation, Double>>();
        var sources = new TreeMap<ResourceLocation, Candidate>();
        Map<ResourceLocation, Double> bossTables = bossTables(entityValues);
        for (ResourceLocation id : reloadable.getKeys(Registries.LOOT_TABLE).stream().sorted().toList()) {
            var table = reloadable.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id));
            var encodedResult = LootTable.DIRECT_CODEC.encodeStart(ops, table);
            encodedResult.error().ifPresent(error -> report.accept(id + ": " + error.message()));
            var encoded = encodedResult.result();
            if (encoded.isEmpty() || !encoded.get().isJsonObject()) {
                continue;
            }
            var tableChances = directChances(encoded.get().getAsJsonObject(),
                    reason -> report.accept(id + ": " + reason));
            if (tableChances.isEmpty()) {
                continue;
            }
            chances.put(id, tableChances);
            double boss = bossTables.getOrDefault(id, 1.0);
            tableChances.forEach((item, chance) -> sources.merge(item, new Candidate(chance, boss, boss > 1.0),
                    Candidate::combine));
        }
        var values = new LinkedHashMap<ResourceLocation, Double>();
        sources.forEach((id, best) -> values.put(id, cost.lootScarcity(best.chance(), best.bossOnly() ? best.boss() : 1.0)));
        return new Snapshot(Map.copyOf(values), Map.copyOf(chances));
    }

    static Map<ResourceLocation, Double> directChances(JsonObject table, Consumer<String> report) {
        Map<ResourceLocation, Double> result = new TreeMap<>();
        if (!table.has("pools") || !table.get("pools").isJsonArray()) {
            return Map.of();
        }
        int index = 0;
        for (JsonElement entry : table.getAsJsonArray("pools")) {
            if (!entry.isJsonObject() || !readPool(entry.getAsJsonObject(), result)) {
                report.accept("pool " + index + " has unsupported nested entries, conditions, or luck weights");
            }
            index++;
        }
        return Map.copyOf(result);
    }

    private static boolean readPool(JsonObject pool, Map<ResourceLocation, Double> result) {
        if (hasConditions(pool) || !pool.has("entries") || !pool.get("entries").isJsonArray()) {
            return false;
        }
        long total = 0;
        Map<ResourceLocation, Long> weights = new TreeMap<>();
        for (JsonElement element : pool.getAsJsonArray("entries")) {
            if (!element.isJsonObject()) {
                return false;
            }
            JsonObject entry = element.getAsJsonObject();
            if (hasConditions(entry) || !entry.has("type")
                    || entry.has("quality") && entry.get("quality").getAsInt() != 0) {
                return false;
            }
            long weight = entry.has("weight") ? entry.get("weight").getAsInt() : 1;
            if (weight <= 0) {
                return false;
            }
            total += weight;
            String type = entry.get("type").getAsString();
            if (type.equals("minecraft:empty")) {
                continue;
            }
            if (!type.equals("minecraft:item") || !entry.has("name")) {
                return false;
            }
            ResourceLocation item = ResourceLocation.tryParse(entry.get("name").getAsString());
            if (item == null || !BuiltInRegistries.ITEM.containsKey(item)) {
                return false;
            }
            weights.merge(item, weight, Long::sum);
        }
        if (total > 0) {
            double denominator = total;
            weights.forEach((id, weight) -> result.merge(id, weight / denominator, Math::max));
        }
        return true;
    }

    private static boolean hasConditions(JsonObject value) {
        return value.has("conditions") && !value.getAsJsonArray("conditions").isEmpty();
    }

    private static Map<ResourceLocation, Double> bossTables(Map<ResourceLocation, OverwriteScarcity.Value> entityValues) {
        Map<ResourceLocation, Double> tables = new TreeMap<>();
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            var value = entityValues.get(BuiltInRegistries.ENTITY_TYPE.getKey(type));
            double factor = BossLikeEntities.is(type) && value != null ? value.value() : 1.0;
            tables.merge(type.getDefaultLootTable().location(), factor, Math::min);
        }
        return tables;
    }

    private record Candidate(double chance, double boss, boolean bossOnly) {
        Candidate combine(Candidate other) {
            double factor = chance == other.chance ? Math.min(boss, other.boss)
                    : chance > other.chance ? boss : other.boss;
            return new Candidate(Math.max(chance, other.chance), factor, bossOnly && other.bossOnly);
        }
    }
}
