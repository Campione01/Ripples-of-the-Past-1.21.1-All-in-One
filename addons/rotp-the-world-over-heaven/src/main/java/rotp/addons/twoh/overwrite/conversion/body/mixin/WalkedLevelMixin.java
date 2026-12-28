package rotp.addons.twoh.overwrite.conversion.body.mixin;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.overwrite.conversion.ConversionSettling;
import rotp.addons.twoh.overwrite.conversion.body.BodyCell;
import rotp.addons.twoh.overwrite.conversion.body.WalkedLevel;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;

/** Keeps the walking blocks of a level, and leads what such a block writes to its own cell to the being. */
@Mixin(Level.class)
abstract class WalkedLevelMixin implements WalkedLevel {
    @Unique private final Walkers twoh$walkers = new Walkers();

    @Override
    public Walkers twoh$walkers() {
        return twoh$walkers;
    }

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"),
            cancellable = true)
    private void twoh$walkingBlockChanges(BlockPos pos, BlockState state, int flags, int recursionLeft, CallbackInfoReturnable<Boolean> result) {
        BodyCell cell = BodyCell.writing((Level) (Object) this, pos);
        if (cell != null) result.setReturnValue(cell.set(state));
    }

    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z", at = @At("HEAD"), cancellable = true)
    private void twoh$walkingBlockBreaks(BlockPos pos, boolean drops, @Nullable Entity breaker, int recursionLeft,
            CallbackInfoReturnable<Boolean> result) {
        BodyCell cell = BodyCell.writing((Level) (Object) this, pos);
        if (cell != null) result.setReturnValue(cell.destroy(drops, breaker));
        // A block that nobody breaks has lost its hold.
        else if (breaker == null && ConversionSettling.losesHold((Level) (Object) this, pos)) result.setReturnValue(false);
    }

    @Inject(method = "getBlockEntity", at = @At("HEAD"), cancellable = true)
    private void twoh$whatLiesInABeing(BlockPos pos, CallbackInfoReturnable<BlockEntity> result) {
        BlockEntity store = Walkers.emptiedAt((Level) (Object) this, pos);
        if (store != null) result.setReturnValue(store);
    }

    @Inject(method = "removeBlockEntity", at = @At("HEAD"), cancellable = true)
    private void twoh$isInNoCell(BlockPos pos, CallbackInfo callback) {
        if (Walkers.emptiedAt((Level) (Object) this, pos) != null) callback.cancel();
    }
}
