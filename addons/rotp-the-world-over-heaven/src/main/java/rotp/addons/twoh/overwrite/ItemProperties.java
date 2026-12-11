package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.Optional;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Common stack views used by the editor and granted-item tooltips. */
public final class ItemProperties {
    public record Effect(ResourceLocation effect, int level) {}

    /** Aura ticks are the remaining budget. Meal ticks are the duration of the eaten effects. */
    public record Grant(List<Effect> effects, int ticks) {
        public Grant {
            effects = List.copyOf(effects);
        }
    }

    private ItemProperties() {}

    public static Optional<Grant> aura(ItemStack stack) {
        return Optional.ofNullable(stack.get(ItemGrantComponents.AURA.get()))
                .map(value -> new Grant(value.effects(), value.remainingTicks()));
    }

    public static Optional<Grant> meal(ItemStack stack) {
        return Optional.ofNullable(stack.get(ItemGrantComponents.MEAL.get()))
                .map(value -> new Grant(value.effects(), value.ticks()));
    }

    public static boolean neverConsumed(ItemStack stack) {
        return NeverConsumed.isPresent(stack);
    }
}
