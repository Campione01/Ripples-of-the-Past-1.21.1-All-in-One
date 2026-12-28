package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.ItemProperties.Effect;

public final class ItemGrantComponents {
    private static final Codec<Effect> EFFECT = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("effect").forGetter(Effect::effect),
            Codec.intRange(1, 10).fieldOf("level").forGetter(Effect::level)
    ).apply(instance, Effect::new));
    private static final Codec<Integer> TICKS = Codec.intRange(-1, 86400 * 20);
    private static final Codec<Long> PAID = Codec.LONG.validate(value -> value >= 0
            ? DataResult.success(value) : DataResult.error(() -> "Negative meal quote"));
    private static final Codec<Aura> AURA_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Aura::id),
            EFFECT.listOf().fieldOf("effects").forGetter(Aura::effects),
            TICKS.fieldOf("ticks").forGetter(Aura::ticks),
            TICKS.fieldOf("remaining_ticks").forGetter(Aura::remainingTicks),
            UUIDUtil.CODEC.fieldOf("author").forGetter(Aura::author),
            Codec.LONG.optionalFieldOf("created", 0L).forGetter(Aura::created)
    ).apply(instance, Aura::new));
    private static final Codec<PotionOriginal> POTION_ORIGINAL_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            PotionContents.CODEC.optionalFieldOf("contents").forGetter(PotionOriginal::contents),
            Codec.BOOL.optionalFieldOf("inherited", false).forGetter(PotionOriginal::inherited)
    ).apply(instance, PotionOriginal::new));
    private static final Codec<Meal> MEAL_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            EFFECT.listOf().fieldOf("effects").forGetter(Meal::effects),
            TICKS.fieldOf("ticks").forGetter(Meal::ticks),
            PAID.fieldOf("paid_per_item").forGetter(Meal::paidPerItem),
            FoodProperties.DIRECT_CODEC.optionalFieldOf("original_food").forGetter(Meal::originalFood),
            Codec.BOOL.optionalFieldOf("original_food_inherited", false).forGetter(Meal::originalFoodInherited),
            POTION_ORIGINAL_CODEC.optionalFieldOf("original_potion").forGetter(Meal::originalPotion),
            ItemWrites.Origin.CODEC.optionalFieldOf("origin").forGetter(Meal::origin)
    ).apply(instance, Meal::new));

    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TheWorldOverHeavenAddon.MOD_ID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Aura>> AURA =
            COMPONENTS.registerComponentType("item_aura",
                    builder -> builder.persistent(AURA_CODEC).networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(AURA_CODEC)));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Meal>> MEAL =
            COMPONENTS.registerComponentType("item_meal",
                    builder -> builder.persistent(MEAL_CODEC).networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(MEAL_CODEC)));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemWrites>> WRITES =
            COMPONENTS.registerComponentType("item_writes", builder -> builder.persistent(ItemWrites.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(ItemWrites.CODEC)));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemLook>> LOOK =
            COMPONENTS.registerComponentType("item_look", builder -> builder.persistent(ItemLook.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(ItemLook.CODEC)));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ArenaHold>> ARENA =
            COMPONENTS.registerComponentType("arena_hold", builder -> builder.persistent(ArenaHold.CODEC)
                    .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(ArenaHold.CODEC)));

    private ItemGrantComponents() {}

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }

    public record Aura(UUID id, List<Effect> effects, int ticks, int remainingTicks, UUID author, long created) {
        public Aura {
            effects = List.copyOf(effects);
        }

        public Aura withRemainingTicks(int remaining) {
            return new Aura(id, effects, ticks, remaining, author, created);
        }
    }

    /** The one-item quote keeps the amount attributable to a unit when a meal stack is split. */
    public record Meal(List<Effect> effects, int ticks, long paidPerItem, Optional<FoodProperties> originalFood,
                       boolean originalFoodInherited, Optional<PotionOriginal> originalPotion,
                       Optional<ItemWrites.Origin> origin) {
        public Meal {
            effects = List.copyOf(effects);
        }

        public Meal(List<Effect> effects, int ticks, long paidPerItem, Optional<FoodProperties> originalFood,
                    boolean originalFoodInherited) {
            this(effects, ticks, paidPerItem, originalFood, originalFoodInherited, Optional.empty(), Optional.empty());
        }
    }

    /** Preserves the original component value and whether it came from the item prototype. */
    public record PotionOriginal(Optional<PotionContents> contents, boolean inherited) {}
}
