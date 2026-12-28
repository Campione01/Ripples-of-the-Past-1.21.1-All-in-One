package rotp.addons.twoh.overwrite.mixin;

import java.util.List;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.ArenaHold;

/** The fuel is no part of the product: with one real coal everything that ends with an arena would last. */
@Mixin(AbstractFurnaceBlockEntity.class)
abstract class ArenaSmeltingMixin {
    @WrapOperation(method = {"canBurn", "burn"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/AbstractCookingRecipe;assemble("
                    + "Lnet/minecraft/world/item/crafting/SingleRecipeInput;Lnet/minecraft/core/HolderLookup$Provider;)"
                    + "Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack rotpTwoh$smelt(AbstractCookingRecipe recipe, SingleRecipeInput input, HolderLookup.Provider registries,
            Operation<ItemStack> original) {
        var product = original.call(recipe, input, registries);
        ArenaHold.madeOf(product, List.of(input.item()));
        return product;
    }
}
