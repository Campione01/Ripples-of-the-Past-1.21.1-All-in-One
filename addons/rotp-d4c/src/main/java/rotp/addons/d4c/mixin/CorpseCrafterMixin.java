package rotp.addons.d4c.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.block.CrafterBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.d4c.D4CCorpseRegistry;
import rotp.addons.d4c.D4CCorpseAssembly;

@Mixin(CrafterBlock.class)
public abstract class CorpseCrafterMixin {
    @WrapOperation(method = "dispenseFrom", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/item/crafting/CraftingRecipe;assemble"
                    + "(Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/core/HolderLookup$Provider;)"
                    + "Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack d4c$assembleOnDispense(CraftingRecipe recipe, RecipeInput input, HolderLookup.Provider lookups,
            Operation<ItemStack> next, @Local(argsOnly = true) ServerLevel level, @Local(argsOnly = true) BlockPos pos) {
        ItemStack result = next.call(recipe, input, lookups);
        if (D4CCorpseAssembly.isAssembly(result)
                && !D4CCorpseRegistry.get(level.getServer()).craftedByMachine(input, result, level, pos)) {
            return ItemStack.EMPTY;
        }
        return result;
    }
}
