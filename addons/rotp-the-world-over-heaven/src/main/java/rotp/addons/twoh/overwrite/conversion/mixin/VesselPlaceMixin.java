package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;
import rotp.addons.twoh.overwrite.undo.ArenaBlocks;

@Mixin(BlockItem.class)
abstract class VesselPlaceMixin {
    @WrapOperation(method = "place", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/BlockItem;placeBlock(Lnet/minecraft/world/item/context/BlockPlaceContext;Lnet/minecraft/world/level/block/state/BlockState;)Z"))
    private boolean twoh$putDown(BlockItem item, BlockPlaceContext context, BlockState state, Operation<Boolean> original) {
        BlockState before = context.getLevel().getBlockState(context.getClickedPos());
        boolean placed = VesselBlockTrail.whilePlaced(context.getLevel(), context.getClickedPos(), state, context.getPlayer(),
                context.getItemInHand(), () -> original.call(item, context, state));
        if (placed && context.getLevel() instanceof ServerLevel level) {
            ArenaBlocks.setDown(level, context.getClickedPos(), before, context.getPlayer(), context.getItemInHand());
        }
        return placed;
    }
}
