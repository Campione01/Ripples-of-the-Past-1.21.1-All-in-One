package rotp.core.api.creature;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;

/** Stand-specific item results for Create Lifeform. */
public final class LifeformSourceConversions {
    private static final Map<ResourceLocation, Recipes> CONVERSIONS = new ConcurrentHashMap<>();

    private record Recipes(Supplier<Map<Item, EntityType<?>>> entities, ToIntFunction<StandPower> maxFormationTicks) {}

    private LifeformSourceConversions() {}

    /** Registers a supplier of the current immutable item-to-entity map on both sides. */
    public static void register(ResourceLocation stand, Supplier<Map<Item, EntityType<?>>> conversions) {
        register(stand, conversions, power -> Integer.MAX_VALUE);
    }

    /** Registers item conversions and a configurable formation ceiling for those recipes. */
    public static void register(ResourceLocation stand, Supplier<Map<Item, EntityType<?>>> conversions,
            ToIntFunction<StandPower> maxFormationTicks) {
        CONVERSIONS.put(Objects.requireNonNull(stand),
                new Recipes(Objects.requireNonNull(conversions), Objects.requireNonNull(maxFormationTicks)));
    }

    public static Map<Item, EntityType<?>> forStand(@Nullable StandPower power) {
        Recipes recipes = recipesFor(power);
        return recipes != null ? recipes.entities().get() : Map.of();
    }

    /** Applies the ceiling to a result selected by an item conversion. */
    public static int capFormationTicks(StandPower power, int calculatedTicks) {
        Recipes recipes = recipesFor(power);
        return recipes != null ? Math.min(calculatedTicks, Math.max(1, recipes.maxFormationTicks().applyAsInt(power))) : calculatedTicks;
    }

    @Nullable
    private static Recipes recipesFor(@Nullable StandPower power) {
        if (power == null || !power.hasPower() || power.getPowerType() == null) {
            return null;
        }
        return CONVERSIONS.get(power.getPowerType().getId());
    }
}
