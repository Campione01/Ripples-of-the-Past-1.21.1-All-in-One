package rotp.addons.twoh.overwrite.conversion.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents;

@Mixin(ServerPlayerGameMode.class)
abstract class VesselBlockBreakMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;

    @Inject(method = "removeBlock", at = @At("RETURN"))
    private void twoh$observeVesselRemoval(BlockPos pos, BlockState old, boolean canHarvest,
            CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ()) ConversionEvents.blockRemoved(level, pos, old, player);
    }
}
