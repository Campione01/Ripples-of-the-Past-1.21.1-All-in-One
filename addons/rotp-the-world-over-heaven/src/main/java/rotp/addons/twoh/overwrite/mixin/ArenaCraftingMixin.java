package rotp.addons.twoh.overwrite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.ArenaHold;

/** The small grid of a player's own window goes through this method too. */
@Mixin(CraftingMenu.class)
abstract class ArenaCraftingMixin {
    @WrapOperation(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/CraftingRecipe;assemble(Lnet/minecraft/world/item/crafting/RecipeInput;"
                    + "Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack rotpTwoh$craft(CraftingRecipe recipe, RecipeInput grid, HolderLookup.Provider registries,
            Operation<ItemStack> original) {
        var product = original.call(recipe, grid, registries);
        ArenaHold.madeOf(product, ((CraftingInput) grid).items());
        return product;
    }
}
