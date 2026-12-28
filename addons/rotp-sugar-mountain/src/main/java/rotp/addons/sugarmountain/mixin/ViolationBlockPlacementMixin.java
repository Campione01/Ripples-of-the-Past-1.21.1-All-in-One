package rotp.addons.sugarmountain.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.sugarmountain.SpringViolations;
import rotp.addons.sugarmountain.SunsetLedger;

@Mixin(ItemStack.class)
abstract class ViolationBlockPlacementMixin {
    // NeoForge restores cancelled placements inside this call. Keep the stamp before the last block is consumed.
    @WrapOperation(method = "useOn", at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/common/CommonHooks;onPlaceItemIntoWorld(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult sugarMountain$placed(UseOnContext context, Operation<InteractionResult> original) {
        ItemStack hand = context.getItemInHand();
        if (!(hand.getItem() instanceof BlockItem) || !SunsetLedger.stamped(hand)) return original.call(context);
        ItemStack before = hand.copy();
        InteractionResult result = original.call(context);
        if (result.indicateItemUse() && (hand.getCount() < before.getCount()
                || context.getPlayer() != null && context.getPlayer().hasInfiniteMaterials())) {
            SpringViolations.placed(context.getLevel(), before);
        }
        return result;
    }
}
