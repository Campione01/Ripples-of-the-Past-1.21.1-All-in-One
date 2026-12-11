package rotp.addons.twoh.realm.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.realm.RealmCopyProtection;

@Mixin(HopperBlockEntity.class)
abstract class RealmCopyHopperMixin {
    @Inject(method = "getBlockContainer", at = @At("HEAD"), cancellable = true)
    private static void twoh$hideCopiedBlockContainer(Level level, BlockPos pos, BlockState state,
            CallbackInfoReturnable<Container> callback) {
        // After capability lookup fails, the composter can still expose a vanilla container without a block entity.
        if (state.getBlock() instanceof WorldlyContainerHolder && RealmCopyProtection.protects(level, pos)) {
            callback.setReturnValue(null);
        }
    }
}
