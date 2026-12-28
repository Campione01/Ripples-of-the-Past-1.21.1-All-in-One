package rotp.addons.sugarmountain.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import rotp.addons.sugarmountain.SunsetLedger;

@Mixin(CraftingMenu.class)
abstract class SpringCraftMixin {
    // Both the workbench and the personal inventory compute their output here.
    @ModifyArg(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/ResultContainer;setItem(ILnet/minecraft/world/item/ItemStack;)V"),
            index = 1)
    private static ItemStack sugarMountain$preview(ItemStack output, @Local(argsOnly = true) Player player,
            @Local(argsOnly = true) CraftingContainer grid) {
        if (player instanceof ServerPlayer visitor) SunsetLedger.markCraft(visitor, grid, output);
        return output;
    }
}
