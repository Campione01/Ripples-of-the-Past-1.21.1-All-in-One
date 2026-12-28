package rotp.addons.twoh.mixin.blocks;

import java.util.List;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(value = CommonHooks.class, remap = false)
abstract class BlockPropertyPlacingMixin {
    // Shared within one call only: a block may place others in its onPlace, and those come through here by themselves.
    @SuppressWarnings("unchecked")
    @ModifyExpressionValue(method = "onPlaceItemIntoWorld", at = @At(value = "INVOKE",
            target = "Ljava/util/ArrayList;clone()Ljava/lang/Object;"))
    private static Object twoh$keepPlaced(Object snapshots, @Share("placed") LocalRef<List<BlockSnapshot>> placed) {
        placed.set((List<BlockSnapshot>) snapshots);
        return snapshots;
    }

    @ModifyReturnValue(method = "onPlaceItemIntoWorld", at = @At("TAIL"))
    private static InteractionResult twoh$takeBackJoined(InteractionResult result, UseOnContext context,
            @Local(ordinal = 1) ItemStack before, @Share("placed") LocalRef<List<BlockSnapshot>> placed) {
        // A placement that was refused has been taken back by the game itself.
        return result.consumesAction() && placed.get() != null && context.getLevel() instanceof ServerLevel level
                && BlockOverwrites.takeBackJoined(level, context.getPlayer(), placed.get(), context.getItemInHand(), before)
                ? InteractionResult.FAIL : result;
    }
}
