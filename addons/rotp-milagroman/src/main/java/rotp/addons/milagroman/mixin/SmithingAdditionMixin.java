package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;
import rotp.addons.milagroman.Tearing;

/** The smithing table lets cursed money into its slot. Only the table asks this; what makes the thing asks {@code matches}. */
@Mixin({SmithingTrimRecipe.class, SmithingTransformRecipe.class})
abstract class SmithingAdditionMixin {
    @ModifyVariable(method = "isAdditionIngredient", at = @At("HEAD"), argsOnly = true)
    private ItemStack milagroman$asIfClean(ItemStack stack) {
        return Tearing.asIfClean(stack);
    }
}
