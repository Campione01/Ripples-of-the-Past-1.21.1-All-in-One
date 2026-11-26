package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;

/** Stand-specific item results for Create Lifeform. */
public final class LifeformSourceConversions {
    private static final Map<ResourceLocation, Supplier<Map<Item, EntityType<?>>>> CONVERSIONS = new ConcurrentHashMap<>();

    private LifeformSourceConversions() {}

    /** Registers a supplier of the current immutable item-to-entity map on both sides. */
    public static void register(ResourceLocation stand, Supplier<Map<Item, EntityType<?>>> conversions) {
        CONVERSIONS.put(Objects.requireNonNull(stand), Objects.requireNonNull(conversions));
    }

    public static Map<Item, EntityType<?>> forStand(@Nullable StandPower power) {
        if (power == null || !power.hasPower() || power.getPowerType() == null) {
            return Map.of();
        }
        Supplier<Map<Item, EntityType<?>>> conversions = CONVERSIONS.get(power.getPowerType().getId());
        return conversions != null ? conversions.get() : Map.of();
    }
}
