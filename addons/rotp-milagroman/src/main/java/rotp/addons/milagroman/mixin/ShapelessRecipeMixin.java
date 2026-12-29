package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import rotp.addons.milagroman.Money;

/** A simple shapeless recipe only counts items and never asks {@link IngredientMixin}. */
@Mixin(ShapelessRecipe.class)
abstract class ShapelessRecipeMixin {
    @ModifyReturnValue(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z", at = @At("RETURN"))
    private boolean milagroman$noIngredient(boolean original, @Local(argsOnly = true) CraftingInput input) {
        return original && input.items().stream().noneMatch(Money::isCursed);
    }
}
