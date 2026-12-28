package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal;

/**
 * The journal of a window on the blocks (EPITAPH-ARCH 3.5): a block that changes while a participant acts is kept as it
 * was, once; a block entity that changes under him where he neither changed nor clicked the block cannot be put back; what
 * a block entity does by itself in a block he changed is his doing. Nothing is held back here: the window is real play.
 */
@Mixin(Level.class)
public abstract class WindowLevelMixin {
    private static final String SET_BLOCK = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z";

    @Inject(method = SET_BLOCK, at = @At("HEAD"))
    private void kingCrimson$windowBlockChanging(BlockPos pos, BlockState state, int flags, int recursionLeft,
            CallbackInfoReturnable<Boolean> cir) {
        if (!WindowJournal.active) {
            return;
        }
        WindowJournal.blockChanging((Level) (Object) this, pos);
    }

    @Inject(method = "blockEntityChanged", at = @At("HEAD"))
    private void kingCrimson$windowBlockEntityChanged(BlockPos pos, CallbackInfo ci) {
        if (!WindowJournal.active) {
            return;
        }
        WindowJournal.blockEntityChanged((Level) (Object) this, pos);
    }

    @WrapOperation(method = "tickBlockEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/entity/TickingBlockEntity;tick()V"))
    private void kingCrimson$windowBlockEntityTicks(TickingBlockEntity ticker, Operation<Void> original) {
        Level level = (Level) (Object) this;
        // The client's own levels come through here as well, on their own thread.
        if (WindowJournal.active && !level.isClientSide()) {
            WindowJournal.tick(level, ticker.getPos(), () -> original.call(ticker));
        } else {
            original.call(ticker);
        }
    }
}
