package rotp.addons.twoh.overwrite.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.NonNullList;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.ArenaHold;

@Mixin(ResultSlot.class)
abstract class ArenaCraftingLeftoverMixin {
    @WrapOperation(method = "onTake", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/RecipeManager;getRemainingItemsFor(Lnet/minecraft/world/item/crafting/RecipeType;"
                    + "Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Lnet/minecraft/core/NonNullList;"))
    private NonNullList<ItemStack> rotpTwoh$leave(RecipeManager recipes, RecipeType<?> type, RecipeInput grid, Level level,
            Operation<NonNullList<ItemStack>> original) {
        var left = original.call(recipes, type, grid, level);
        for (int cell = 0; cell < grid.size(); cell++) ArenaHold.madeOf(left.get(cell), List.of(grid.getItem(cell)));
        return left;
    }
}
