package rotp.addons.twoh.mixin.blocks;

import java.util.function.BooleanSupplier;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(HopperBlockEntity.class)
abstract class BlockPropertyHopperMixin {
    // Lithium remembers the container a hopper found, and also that it found none, so a sealed neighbour is not even asked for.
    @Inject(method = "ejectItems", at = @At("HEAD"), cancellable = true)
    private static void twoh$keepOutOfSealedTarget(Level level, BlockPos pos, HopperBlockEntity hopper,
            CallbackInfoReturnable<Boolean> callback) {
        BlockPos target = pos.relative(hopper.getBlockState().getValue(HopperBlock.FACING));
        if (BlockOverwrites.storeSealed(level, target)) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "suckInItems", at = @At("HEAD"), cancellable = true)
    private static void twoh$keepOutOfSealedSource(Level level, Hopper hopper, CallbackInfoReturnable<Boolean> callback) {
        BlockPos source = BlockPos.containing(hopper.getLevelX(), hopper.getLevelY() + 1, hopper.getLevelZ());
        if (BlockOverwrites.storeSealed(level, source)) {
            callback.setReturnValue(false);
        }
    }

    // Whoever is given no container here goes on to look for a cart in the same cell, so a sealed store answers and is empty.
    @ModifyReturnValue(method = "getBlockContainer", at = @At("RETURN"))
    private static Container twoh$emptySealedContainer(Container found, Level level, BlockPos pos, BlockState state) {
        return found != null && BlockOverwrites.contentsSealed(level, pos, state) ? new SimpleContainer(0) : found;
    }

    @Inject(method = "tryMoveItems", at = @At("HEAD"), cancellable = true)
    private static void twoh$holdSealedHopper(Level level, BlockPos pos, BlockState state, HopperBlockEntity hopper,
            BooleanSupplier intake, CallbackInfoReturnable<Boolean> callback) {
        if (BlockOverwrites.contentsSealed(level, pos, state)) {
            callback.setReturnValue(false);
        }
    }
}
