package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.crafting.CraftingInput;
import rotp.addons.milagroman.Tearing;

/** A player's own grid shows what cursed money would make. */
@Mixin(CraftingMenu.class)
abstract class CraftingMenuMixin {
    @ModifyExpressionValue(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/CraftingContainer;asCraftInput()Lnet/minecraft/world/item/crafting/CraftingInput;"))
    private static CraftingInput milagroman$asIfClean(CraftingInput input, @Local(argsOnly = true) Player player) {
        return Tearing.asIfClean(player, input);
    }
}
