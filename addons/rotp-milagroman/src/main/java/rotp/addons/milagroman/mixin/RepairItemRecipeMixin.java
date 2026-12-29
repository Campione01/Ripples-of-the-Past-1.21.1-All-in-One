package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import rotp.addons.milagroman.Spending;

/** Two pieces put together in a crafting grid make a new stack, which knows nothing of either. */
@Mixin(RepairItemRecipe.class)
abstract class RepairItemRecipeMixin {
    @ModifyReturnValue(method = "assemble(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("RETURN"))
    private ItemStack milagroman$stillBought(ItemStack result, @Local(argsOnly = true) CraftingInput input) {
        return Spending.madeOf(result, input.items());
    }
}
