package rotp.addons.twoh.overwrite.conversion.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin(BucketItem.class)
abstract class VesselPourMixin {
    @WrapOperation(method = "emptyContents(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;destroyBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean twoh$washAway(Level level, BlockPos pos, boolean drops, Operation<Boolean> original) {
        return ((BucketItem) (Object) this).content.is(FluidTags.WATER)
                ? VesselBlockTrail.whilePerishing(level, pos, () -> original.call(level, pos, drops)) : original.call(level, pos, drops);
    }

    @WrapOperation(method = "emptyContents(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean twoh$pourOut(Level level, BlockPos pos, BlockState fluid, int flags, Operation<Boolean> original,
            @Local(argsOnly = true) @Nullable Player player, @Local(argsOnly = true) @Nullable ItemStack bucket) {
        return VesselBlockTrail.whilePlaced(level, pos, fluid, player, bucket, () -> original.call(level, pos, fluid, flags));
    }
}
