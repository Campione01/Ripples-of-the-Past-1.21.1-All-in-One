package rotp.addons.milagroman.mixin;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import rotp.addons.milagroman.Money;

/** Cursed money is no ingredient, whatever asks: a machine can make nothing clean of it. A player's own hand asks otherwise. */
@Mixin(Ingredient.class)
abstract class IngredientMixin {
    @Inject(method = "test(Lnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void milagroman$noIngredient(@Nullable ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (stack != null && Money.isCursed(stack)) cir.setReturnValue(false);
    }
}
