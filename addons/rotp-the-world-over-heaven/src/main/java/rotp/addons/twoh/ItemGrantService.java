package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.ItemGrantComponents;
import rotp.addons.twoh.overwrite.ItemGrantComponents.PotionOriginal;
import rotp.addons.twoh.overwrite.ItemGrantPricing;
import rotp.addons.twoh.overwrite.ItemWrites;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.ItemProperties;
import rotp.addons.twoh.overwrite.ItemProperties.Effect;
import rotp.core.core.JojoRegistries;

/** Validates and quotes both item grant modes using the server's loaded registry data. */
public final class ItemGrantService {
    private static final int PERMANENT = MobEffectInstance.INFINITE_DURATION;
    private static final TagKey<MobEffect> FORBIDDEN = TagKey.create(Registries.MOB_EFFECT,
            TheWorldOverHeavenAddon.id("overwrite/effect_forbidden"));
    private static final TagKey<MobEffect> POWER_INFLICTED = TagKey.create(Registries.MOB_EFFECT,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "power_inflicted"));
    private static final DataMapType<MobEffect, Integer> CAPS = DataMapType.builder(
            TheWorldOverHeavenAddon.id("item_effect_caps"), Registries.MOB_EFFECT, Codec.intRange(1, 10)).build();
    private static final DataMapType<MobEffect, Double> WEIGHTS = DataMapType.builder(
            TheWorldOverHeavenAddon.id("item_effect_weights"), Registries.MOB_EFFECT,
            Codec.DOUBLE.validate(value -> Double.isFinite(value) && value > 0
                    ? DataResult.success(value) : DataResult.error(() -> "Item-effect weight must be positive and finite")))
            .build();
    private static final FoodProperties NON_FOOD = new FoodProperties(0, 0.0F, true, 1.6F, Optional.empty(), List.of());

    private ItemGrantService() {}

    public enum Mode { AURA, MEAL }

    public enum Result { OK, WRONG_TARGET, SPECIAL, REFUSED, NOT_EDIBLE }

    /** Pass the effective level and count caps after the corpse-limit engine ran. */
    public record Settings(int maxSeconds, double permanentFactor, int maxLevel, int maxPerItem) {
        public Settings {
            if (maxSeconds < 1 || maxSeconds > 86400 || !Double.isFinite(permanentFactor) || permanentFactor <= 0
                    || maxLevel < 1 || maxLevel > 10 || maxPerItem < 1) {
                throw new IllegalArgumentException("Invalid item grant settings");
            }
        }
    }

    public record Rule(ResourceLocation effect, int maxLevel, double weight) {}

    public record Preparation(Result result, long cost, @Nullable Plan plan) {}

    static Settings serverSettings() {
        return new Settings(TwohConfig.value(TwohConfig.ITEM_EFFECT_MAX_SECONDS),
                TwohConfig.value(TwohConfig.LASTING_ITEM_EFFECT_FACTOR),
                TwohConfig.value(TwohConfig.ITEM_EFFECT_MAX_LEVEL),
                TwohConfig.value(TwohConfig.ITEM_EFFECT_MAX_PER_ITEM));
    }

    public static void registerDefinitions(IEventBus modBus) {
        modBus.addListener((RegisterDataMapTypesEvent event) -> {
            event.register(CAPS);
            event.register(WEIGHTS);
        });
    }

    public static List<Rule> rules(Mode mode, Settings settings) {
        return BuiltInRegistries.MOB_EFFECT.holders()
                .flatMap(holder -> {
                    Rule rule = rule(mode, holder, settings);
                    return rule == null ? java.util.stream.Stream.empty() : java.util.stream.Stream.of(rule);
                })
                .sorted(java.util.Comparator.comparing(Rule::effect))
                .toList();
    }

    /** A duration of -1 is permanent. An empty effect list removes this mode's grant. */
    public static Preparation prepare(ItemStack stack, Mode mode, List<Effect> effects, int ticks, Settings settings) {
        if (stack.isEmpty()) {
            return refused(Result.WRONG_TARGET);
        }
        if (special(stack)) {
            return refused(Result.SPECIAL);
        }
        if (effects.isEmpty()) {
            boolean hasGrant = mode == Mode.AURA ? stack.has(ItemGrantComponents.AURA.get())
                    : stack.has(ItemGrantComponents.MEAL.get());
            return hasGrant ? new Preparation(Result.OK, 0, new Plan(stack, mode, List.of(), PERMANENT, 0))
                    : refused(Result.WRONG_TARGET);
        }
        if (mode == Mode.MEAL && NeverConsumedUse.thrown(stack) && !(stack.getItem() instanceof ThrowablePotionItem)) {
            return refused(Result.NOT_EDIBLE);
        }
        if (mode == Mode.MEAL && stack.getItem() instanceof ThrowablePotionItem && ticks == PERMANENT) {
            return refused(Result.REFUSED);
        }
        if (mode == Mode.AURA && stack.getCount() != 1 || effects.size() > settings.maxPerItem()
                || ticks != PERMANENT && (ticks < 20 || ticks > settings.maxSeconds() * 20)) {
            return refused(Result.REFUSED);
        }
        var distinct = new HashSet<ResourceLocation>();
        var choices = new ArrayList<ResolvedEffect>(effects.size());
        var weights = new double[effects.size()];
        var levels = new int[effects.size()];
        for (int i = 0; i < effects.size(); i++) {
            Effect effect = effects.get(i);
            var holder = BuiltInRegistries.MOB_EFFECT.getHolder(effect.effect()).orElse(null);
            Rule rule = holder == null ? null : rule(mode, holder, settings);
            if (rule == null || effect.level() < 1 || effect.level() > rule.maxLevel() || !distinct.add(effect.effect())) {
                return refused(Result.REFUSED);
            }
            choices.add(new ResolvedEffect(effect, holder));
            weights[i] = rule.weight();
            levels[i] = effect.level();
        }
        int count = mode == Mode.AURA ? 1 : stack.getCount();
        if (mode == Mode.MEAL && ItemProperties.neverConsumed(stack)) {
            long cost = preservedMealPrice(stack, choices, ticks, settings);
            return new Preparation(Result.OK, cost, new Plan(stack, mode, choices, ticks, cost));
        }
        long cost = ItemGrantPricing.itemEffectsPrice(weights, levels, ticks, count,
                settings.maxSeconds(), settings.permanentFactor());
        long perItem = count == 1 ? cost : ItemGrantPricing.itemEffectsPrice(weights, levels, ticks, 1,
                settings.maxSeconds(), settings.permanentFactor());
        return new Preparation(Result.OK, cost, new Plan(stack, mode, choices, ticks, perItem));
    }

    static long permanentUsePrice(ItemStack stack, Settings settings) {
        return permanentUsePrice(stack.get(DataComponents.FOOD),
                stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY), settings);
    }

    private static long preservedMealPrice(ItemStack stack, List<ResolvedEffect> effects, int ticks, Settings settings) {
        var previous = stack.get(ItemGrantComponents.MEAL.get());
        var originalPotion = previous == null ? Optional.<PotionOriginal>empty() : previous.originalPotion();
        var potion = originalPotion.map(original -> original.contents().orElse(PotionContents.EMPTY))
                .orElseGet(() -> stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY));
        var food = previous != null && originalPotion.isEmpty() ? previous.originalFood().orElse(null)
                : stack.get(DataComponents.FOOD);
        long withoutGrant = permanentUsePrice(food, potion, settings);
        long withGrant = stack.getItem() instanceof PotionItem
                ? permanentUsePrice(food, addPotionEffects(potion, effects, ticks), settings)
                : permanentUsePrice(addMealEffects(food == null ? NON_FOOD : food, effects, ticks), potion, settings);
        return OverwriteCost.itemMealOnNeverConsumedPrice(withGrant, withoutGrant);
    }

    private static long permanentUsePrice(@Nullable FoodProperties food, PotionContents potion, Settings settings) {
        var effects = new ArrayList<MobEffectInstance>();
        if (food != null) {
            for (var possible : food.effects()) {
                if (possible.probability() > 0) {
                    effects.add(possible.effect());
                }
            }
        }
        potion.getAllEffects().forEach(effects::add);
        var weights = new double[effects.size()];
        var levels = new int[effects.size()];
        for (int i = 0; i < effects.size(); i++) {
            var effect = effects.get(i);
            weights[i] = weight(effect.getEffect());
            levels[i] = effect.getAmplifier() + 1;
        }
        return ItemGrantPricing.itemEffectsPrice(weights, levels, PERMANENT, 1,
                settings.maxSeconds(), settings.permanentFactor());
    }

    private static Preparation refused(Result result) {
        return new Preparation(result, 0, null);
    }

    private static boolean special(ItemStack stack) {
        return StandProof.protects(stack) || stack.is(ItemCreation.NOT_CREATABLE);
    }

    private static @Nullable Rule rule(Mode mode, Holder.Reference<MobEffect> effect, Settings settings) {
        var id = effect.key().location();
        String namespace = id.getNamespace();
        if (effect.is(FORBIDDEN) || effect.is(POWER_INFLICTED)
                || JojoRegistries.DEFAULT_STANDS_REG.keySet().stream().anyMatch(stand -> stand.getNamespace().equals(namespace))
                || JojoRegistries.PLAYER_POWER_TYPES_REG.keySet().stream().anyMatch(power -> power.getNamespace().equals(namespace))
                || mode == Mode.AURA && effect.value().isInstantenous()) {
            return null;
        }
        Integer cap = effect.getData(CAPS);
        return new Rule(id, cap == null ? settings.maxLevel() : Math.min(settings.maxLevel(), cap),
                weight(effect));
    }

    private static double weight(Holder<MobEffect> effect) {
        Double weight = effect.getData(WEIGHTS);
        return weight == null ? (effect.value().isBeneficial() ? 12 : 8) : weight;
    }

    private record ResolvedEffect(Effect choice, Holder.Reference<MobEffect> holder) {}

    public static final class Plan {
        private final ItemStack expected;
        private final Mode mode;
        private final List<ResolvedEffect> effects;
        private final int ticks;
        private final long paidPerItem;

        private Plan(ItemStack stack, Mode mode, List<ResolvedEffect> effects, int ticks, long paidPerItem) {
            expected = stack.copy();
            this.mode = mode;
            this.effects = List.copyOf(effects);
            this.ticks = ticks;
            this.paidPerItem = paidPerItem;
        }

        /** Call on the server for the still-locked stack after obtaining a fresh release quote. */
        public boolean apply(ItemStack stack, UUID author) {
            return apply(stack, author, 0);
        }

        public boolean apply(ItemStack stack, UUID author, long now) {
            if (!ItemStack.matches(expected, stack) || special(stack)) {
                return false;
            }
            if (effects.isEmpty()) {
                if (mode == Mode.AURA) {
                    stack.remove(ItemGrantComponents.AURA.get());
                } else {
                    removeMeal(stack);
                }
                return true;
            }
            var choices = effects.stream().map(ResolvedEffect::choice).toList();
            removeMeal(stack);
            if (mode == Mode.AURA) {
                stack.set(ItemGrantComponents.AURA.get(),
                        new ItemGrantComponents.Aura(UUID.randomUUID(), choices, ticks, ticks, author, now));
            } else {
                var origin = Optional.of(new ItemWrites.Origin(UUID.randomUUID(), author, now));
                stack.remove(ItemGrantComponents.AURA.get());
                if (stack.getItem() instanceof PotionItem) {
                    var original = Optional.ofNullable(stack.get(DataComponents.POTION_CONTENTS));
                    boolean inherited = stack.getComponentsPatch().get(DataComponents.POTION_CONTENTS) == null;
                    stack.set(DataComponents.POTION_CONTENTS, addPotionEffects(original.orElse(PotionContents.EMPTY), effects, ticks));
                    stack.set(ItemGrantComponents.MEAL.get(), new ItemGrantComponents.Meal(choices, ticks, paidPerItem,
                            Optional.empty(), false, Optional.of(new PotionOriginal(original, inherited)), origin));
                } else {
                    var original = Optional.ofNullable(stack.get(DataComponents.FOOD));
                    boolean inherited = stack.getComponentsPatch().get(DataComponents.FOOD) == null;
                    stack.set(DataComponents.FOOD, addMealEffects(original.orElse(NON_FOOD), effects, ticks));
                    stack.set(ItemGrantComponents.MEAL.get(), new ItemGrantComponents.Meal(choices, ticks, paidPerItem,
                            original, inherited, Optional.empty(), origin));
                }
            }
            return true;
        }
    }

    /** Gives the stack back the food or drink it was before the grant. */
    static void removeMeal(ItemStack stack) {
        var meal = stack.remove(ItemGrantComponents.MEAL.get());
        if (meal == null) {
            return;
        }
        var potion = meal.originalPotion();
        if (potion.isPresent()) {
            var original = potion.get();
            stack.set(DataComponents.POTION_CONTENTS, original.inherited() ? stack.getPrototype().get(DataComponents.POTION_CONTENTS)
                    : original.contents().orElse(null));
        } else if (meal.originalFoodInherited()) {
            // Decode rebuilds the food-effect suppliers, so the decoded value cannot clear the prototype patch.
            stack.set(DataComponents.FOOD, stack.getPrototype().get(DataComponents.FOOD));
        } else if (meal.originalFood().isPresent()) {
            stack.set(DataComponents.FOOD, meal.originalFood().get());
        } else {
            stack.remove(DataComponents.FOOD);
        }
    }

    private static PotionContents addPotionEffects(PotionContents original, List<ResolvedEffect> effects, int ticks) {
        var merged = new ArrayList<>(original.customEffects());
        for (var effect : effects) {
            merged.add(effectInstance(effect, ticks));
        }
        return new PotionContents(original.potion(), original.customColor(), List.copyOf(merged));
    }

    private static FoodProperties addMealEffects(FoodProperties original, List<ResolvedEffect> effects, int ticks) {
        var merged = new ArrayList<>(original.effects());
        for (var effect : effects) {
            // Vanilla food adds an instance; one tick fires an instantaneous effect once.
            merged.add(new FoodProperties.PossibleEffect(
                    () -> effectInstance(effect, ticks), 1.0F));
        }
        return new FoodProperties(original.nutrition(), original.saturation(), original.canAlwaysEat(), original.eatSeconds(),
                original.usingConvertsTo(), List.copyOf(merged));
    }

    private static MobEffectInstance effectInstance(ResolvedEffect effect, int ticks) {
        int duration = effect.holder().value().isInstantenous() ? 1 : ticks;
        return new MobEffectInstance(effect.holder(), duration, effect.choice().level() - 1);
    }
}
