package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import rotp.addons.milagroman.Tearing;

/** The smithing table shows what cursed money would make. */
@Mixin(SmithingMenu.class)
abstract class SmithingMenuMixin {
    @ModifyReturnValue(method = "createRecipeInput", at = @At("RETURN"))
    private SmithingRecipeInput milagroman$asIfClean(SmithingRecipeInput input) {
        return new SmithingRecipeInput(input.template(), input.base(), Tearing.asIfClean(input.addition()));
    }
}
