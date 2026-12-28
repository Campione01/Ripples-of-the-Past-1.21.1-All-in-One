package rotp.addons.twoh.mixin.blocks;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

/** Farmers work at a composter without a click or an item handler. A player's own hand is judged at the click. */
@Mixin(ComposterBlock.class)
abstract class BlockPropertyComposterMixin {
    // A composter that is full and not yet ripe is an empty container to everybody, so a sealed one passes for that.
    @WrapMethod(method = "getContainer")
    private WorldlyContainer twoh$emptySealedComposter(BlockState state, LevelAccessor level, BlockPos pos,
            Operation<WorldlyContainer> original) {
        boolean sealed = level instanceof Level world && BlockOverwrites.contentsSealed(world, pos, state);
        return original.call(sealed ? state.setValue(ComposterBlock.LEVEL, ComposterBlock.READY - 1) : state, level, pos);
    }

    @Inject(method = "insertItem", at = @At("HEAD"), cancellable = true)
    private static void twoh$closeSealedInput(Entity worker, BlockState state, ServerLevel level, ItemStack stack,
            BlockPos pos, CallbackInfoReturnable<BlockState> callback) {
        if (!(worker instanceof Player) && BlockOverwrites.contentsSealed(level, pos, state)) {
            callback.setReturnValue(state);
        }
    }

    @Inject(method = "extractProduce", at = @At("HEAD"), cancellable = true)
    private static void twoh$closeSealedOutput(Entity worker, BlockState state, Level level, BlockPos pos,
            CallbackInfoReturnable<BlockState> callback) {
        if (!(worker instanceof Player) && BlockOverwrites.contentsSealed(level, pos, state)) {
            callback.setReturnValue(state);
        }
    }
}
