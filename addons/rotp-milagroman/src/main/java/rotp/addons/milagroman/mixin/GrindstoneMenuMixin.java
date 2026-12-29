package rotp.addons.milagroman.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import rotp.addons.milagroman.Spending;

/** The grindstone copies the first piece and forgets the second. */
@Mixin(GrindstoneMenu.class)
abstract class GrindstoneMenuMixin {
    @ModifyReturnValue(method = "computeResult", at = @At("RETURN"))
    private ItemStack milagroman$stillBought(ItemStack result, @Local(argsOnly = true, ordinal = 0) ItemStack first,
            @Local(argsOnly = true, ordinal = 1) ItemStack second) {
        return Spending.madeOf(result, List.of(first, second));
    }
}
