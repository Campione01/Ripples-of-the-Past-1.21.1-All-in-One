package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

/** Droppers inherit the tick of dispensers. */
@Mixin({DispenserBlock.class, CrafterBlock.class})
abstract class BlockPropertyDispenserMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void twoh$holdSealedContents(BlockState state, ServerLevel level, BlockPos pos, RandomSource random,
            CallbackInfo callback) {
        // A crafter throws into the world what the store before it does not take.
        Direction front = state.getBlock() instanceof CrafterBlock ? state.getValue(BlockStateProperties.ORIENTATION).front() : null;
        if (BlockOverwrites.contentsSealed(level, pos, state)
                || front != null && BlockOverwrites.storeSealed(level, pos.relative(front))) {
            callback.cancel();
        }
    }
}
