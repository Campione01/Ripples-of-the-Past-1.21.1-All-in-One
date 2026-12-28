package rotp.addons.twoh.overwrite;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Layer;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Snapshot;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Value;
import rotp.core.api.entity.BossLikeEntities;

/** The §7.3 layers that derive scarcity from the reloaded entity and enchantment definitions. */
public final class OverwriteNativeScarcity {
    private static final Comparator<ResourceLocation> IDS = ResourceLocation::compareNamespaced;
    private static final Map<EntityType<?>, Item> OBJECT_ITEMS = Map.ofEntries(
            // Both 1.21.1 boat types default to oak, including when summoned without NBT.
            Map.entry(EntityType.BOAT, Items.OAK_BOAT),
            Map.entry(EntityType.CHEST_BOAT, Items.OAK_CHEST_BOAT),
            Map.entry(EntityType.MINECART, Items.MINECART),
            Map.entry(EntityType.CHEST_MINECART, Items.CHEST_MINECART),
            Map.entry(EntityType.FURNACE_MINECART, Items.FURNACE_MINECART),
            Map.entry(EntityType.HOPPER_MINECART, Items.HOPPER_MINECART),
            Map.entry(EntityType.TNT_MINECART, Items.TNT_MINECART),
            Map.entry(EntityType.COMMAND_BLOCK_MINECART, Items.COMMAND_BLOCK_MINECART),
            // The spawner minecart has no dedicated item. Its native drop is a plain minecart.
            Map.entry(EntityType.SPAWNER_MINECART, Items.MINECART),
            Map.entry(EntityType.ARMOR_STAND, Items.ARMOR_STAND),
            Map.entry(EntityType.END_CRYSTAL, Items.END_CRYSTAL),
            Map.entry(EntityType.ITEM_FRAME, Items.ITEM_FRAME),
            Map.entry(EntityType.GLOW_ITEM_FRAME, Items.GLOW_ITEM_FRAME),
            Map.entry(EntityType.TNT, Items.TNT));

    private OverwriteNativeScarcity() {}

    /** Build before pricing loot, so boss-only drops can use the resolved entity value. */
    public static Map<ResourceLocation, Value> entityValues(RegistryAccess registries, OverwriteCost cost,
            Map<ResourceLocation, Double> overrides, Consumer<Supplier<String>> report) {
        return entityValues(registries, cost, overrides, report, Runnable::run);
    }

    public static Map<ResourceLocation, Value> entityValues(RegistryAccess registries, OverwriteCost cost,
            Map<ResourceLocation, Double> overrides, Consumer<Supplier<String>> report, Consumer<Runnable> steps) {
        Set<EntityType<?>> naturalTypes = naturallySpawned(registries, report);
        var values = new TreeMap<ResourceLocation, Value>(IDS);
        BuiltInRegistries.ENTITY_TYPE.keySet().stream().sorted(IDS).forEach(id -> steps.accept(() -> {
            Double override = overrides.get(id);
            if (override != null) {
                values.put(id, new Value(cost.boundedScarcity(override), Layer.OVERRIDE));
                return;
            }
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
            double value = OBJECT_ITEMS.containsKey(type) ? cost.boundedScarcity(cost.objectScarcity())
                    : entityValue(id, type, naturalTypes, cost, report);
            values.put(id, new Value(value, Layer.INTRINSIC));
        }));
        return Collections.unmodifiableMap(values);
    }

    /** Resolve mapped objects after item pricing. Their derived layer remains intrinsic to the entity. */
    public static Map<ResourceLocation, Value> withItemMappings(Map<ResourceLocation, Value> base,
            Snapshot items) {
        var values = new TreeMap<ResourceLocation, Value>(IDS);
        values.putAll(base);
        OBJECT_ITEMS.forEach((type, item) -> {
            var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            Value mapped = items.item(item);
            if (mapped != null) {
                values.computeIfPresent(id, (key, value) ->
                        value.layer() == Layer.OVERRIDE ? value : new Value(mapped.value(), Layer.INTRINSIC));
            }
        });
        return Collections.unmodifiableMap(values);
    }

    public static Map<ResourceLocation, Value> enchantmentValues(RegistryAccess registries, OverwriteCost cost,
            Map<ResourceLocation, Double> overrides, Consumer<Supplier<String>> report) {
        var enchantments = registries.registry(Registries.ENCHANTMENT);
        if (enchantments.isEmpty()) {
            report.accept(() -> "Enchantment scarcity skipped: minecraft:enchantment registry unavailable");
            return Map.of();
        }
        var values = new TreeMap<ResourceLocation, Value>(IDS);
        for (var holder : enchantments.get().holders().sorted(Comparator.comparing(
                reference -> reference.key().location(), IDS)).toList()) {
            ResourceLocation id = holder.key().location();
            Double override = overrides.get(id);
            Value value = override != null ? new Value(override, Layer.OVERRIDE)
                    : new Value(enchantmentValue(holder, cost, report), Layer.INTRINSIC);
            values.put(id, value);
        }
        return Collections.unmodifiableMap(values);
    }

    private static Set<EntityType<?>> naturallySpawned(RegistryAccess registries, Consumer<Supplier<String>> report) {
        var biomeRegistry = registries.registry(Registries.BIOME);
        if (biomeRegistry.isEmpty()) {
            report.accept(() -> "Entity scarcity biome spawn layer skipped: minecraft:biome registry unavailable");
            return Set.of();
        }
        Set<EntityType<?>> types = new HashSet<>();
        for (var holder : biomeRegistry.get().holders().sorted(Comparator.comparing(
                reference -> reference.key().location(), IDS)).toList()) {
            try {
                var settings = holder.value().getMobSettings();
                Set<EntityType<?>> biomeTypes = new HashSet<>();
                for (MobCategory category : settings.getSpawnerTypes()) {
                    for (var spawn : settings.getMobs(category).unwrap()) {
                        biomeTypes.add(spawn.type);
                    }
                }
                types.addAll(biomeTypes);
            } catch (RuntimeException problem) {
                report.accept(() -> "Entity scarcity skipped spawn settings for " + holder.key().location() + ": " + problem);
            }
        }
        return types;
    }

    private static double entityValue(ResourceLocation id, EntityType<?> type, Set<EntityType<?>> naturalTypes,
            OverwriteCost cost, Consumer<Supplier<String>> report) {
        double maxHealth = 1;
        try {
            // EntityType has no reliable living-class accessor in 1.21.1. A supplier also detects living MISC types.
            @SuppressWarnings("unchecked")
            var living = (EntityType<? extends LivingEntity>) type;
            var attributes = DefaultAttributes.getSupplier(living);
            if (attributes == null && type.getCategory() == MobCategory.MISC) {
                return cost.boundedScarcity(cost.objectScarcity());
            }
            if (attributes == null || !attributes.hasAttribute(Attributes.MAX_HEALTH)) {
                report.accept(() -> "Entity scarcity for " + id + ": no default MAX_HEALTH, using 1");
            } else {
                double value = attributes.getValue(Attributes.MAX_HEALTH);
                if (Double.isFinite(value) && value > 0) {
                    maxHealth = value;
                } else {
                    report.accept(() -> "Entity scarcity for " + id + ": invalid default MAX_HEALTH " + value + ", using 1");
                }
            }
        } catch (RuntimeException problem) {
            report.accept(() -> "Entity scarcity skipped default attributes for " + id + ": " + problem);
            if (type.getCategory() == MobCategory.MISC) {
                return cost.boundedScarcity(cost.objectScarcity());
            }
        }
        return cost.entityScarcity(maxHealth, naturalTypes.contains(type), BossLikeEntities.is(type));
    }

    private static double enchantmentValue(Holder.Reference<Enchantment> holder,
            OverwriteCost cost, Consumer<Supplier<String>> report) {
        int weight = holder.value().getWeight();
        if (weight <= 0) {
            report.accept(() -> "Enchantment scarcity for " + holder.key().location() + ": invalid weight " + weight
                    + ", using 1");
            return 1;
        }
        return cost.enchantmentScarcity(weight, holder.is(EnchantmentTags.TREASURE), holder.is(EnchantmentTags.CURSE));
    }
}
