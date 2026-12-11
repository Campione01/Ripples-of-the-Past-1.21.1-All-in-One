package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.ItemGrantComponents;

/** Keeps regular food and drink on their native paths and supplies the artificial food use. */
public final class ItemMealUse {
    private ItemMealUse() {}

    public static @Nullable FoodProperties artificialFood(ItemStack stack) {
        if (!ItemGrantComponents.MEAL.isBound()) {
            return null;
        }
        var meal = stack.get(ItemGrantComponents.MEAL.get());
        return meal != null && meal.originalFood().isEmpty() && meal.originalPotion().isEmpty()
                && !stack.is(Items.POTION) && !(stack.getItem() instanceof ThrowablePotionItem)
                ? stack.get(DataComponents.FOOD) : null;
    }

    /** Only saved grants written to FOOD still need supplemental application after a vanilla drink. */
    public static boolean hasDrinkableMeal(ItemStack stack) {
        if (!stack.is(Items.POTION) || !ItemGrantComponents.MEAL.isBound()) {
            return false;
        }
        var meal = stack.get(ItemGrantComponents.MEAL.get());
        return meal != null && meal.originalPotion().isEmpty();
    }

    /** Supplies legacy drink effects for the finish hook and the protected drink's cooldown. */
    public static List<MobEffectInstance> drinkGrantEffects(ItemStack original) {
        if (!hasDrinkableMeal(original)) {
            return List.of();
        }
        var meal = original.get(ItemGrantComponents.MEAL.get());
        var effects = new ArrayList<MobEffectInstance>(meal.effects().size());
        for (var choice : meal.effects()) {
            BuiltInRegistries.MOB_EFFECT.getHolder(choice.effect()).ifPresent(holder -> effects.add(
                    new MobEffectInstance(holder, holder.value().isInstantenous() ? 1 : meal.ticks(), choice.level() - 1)));
        }
        return effects;
    }

    public static ItemStack finishDrinkableMeal(ItemStack stack, Level level, LivingEntity consumer) {
        // Take the choices before vanilla consumes the stack and returns the glass bottle.
        var effects = level.isClientSide() ? List.<MobEffectInstance>of() : drinkGrantEffects(stack);
        ItemStack result = stack.getItem().finishUsingItem(stack, level, consumer);
        for (var effect : effects) {
            if (effect.getEffect().value().isInstantenous()) {
                Player player = consumer instanceof Player p ? p : null;
                effect.getEffect().value().applyInstantenousEffect(player, player, consumer, effect.getAmplifier(), 1.0);
            } else {
                consumer.addEffect(effect);
            }
        }
        return result;
    }
}
