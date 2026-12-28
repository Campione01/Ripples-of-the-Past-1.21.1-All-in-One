package rotp.addons.mandom.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.MandomTransfers;

@Mixin(ServerPlayerGameMode.class)
abstract class BlockBreakTransferMixin {
    @Shadow @Final protected ServerPlayer player;

    // destroyBlock can return true even when the block refused removal.
    @Inject(method = "removeBlock", at = @At("RETURN"))
    private void rotpMandom$broken(BlockPos pos, BlockState state, boolean canHarvest,
            CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ()) {
            MandomTransfers.move(pos, player);
        }
    }
}
