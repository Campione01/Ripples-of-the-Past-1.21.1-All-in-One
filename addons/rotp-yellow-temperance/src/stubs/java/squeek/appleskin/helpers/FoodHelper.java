package squeek.appleskin.helpers;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

/** Compile-only subset of AppleSkin 3.0.9; the real type comes from AppleSkin at run time. */
public class FoodHelper {
    public static boolean canConsume(Player player, FoodProperties food) {
        throw new UnsupportedOperationException();
    }

    public static QueriedFoodResult query(ItemStack stack, Player player) {
        throw new UnsupportedOperationException();
    }

    public static boolean isRotten(FoodProperties food) {
        throw new UnsupportedOperationException();
    }

    public static class QueriedFoodResult {
        public FoodProperties modifiedFoodProperties;
    }
}
