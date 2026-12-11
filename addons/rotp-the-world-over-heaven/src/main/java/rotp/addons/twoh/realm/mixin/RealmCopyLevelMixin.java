package rotp.addons.twoh.realm.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.realm.RealmCopyProtection;
import rotp.addons.twoh.realm.RealmRealityCopy;
import rotp.addons.twoh.TwohRealm;

@Mixin(Level.class)
abstract class RealmCopyLevelMixin implements RealmCopyProtection.Installed {
    @Inject(method = "getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;",
            at = @At("HEAD"), cancellable = true)
    private void twoh$hideCopiedBlockEntity(BlockPos pos, CallbackInfoReturnable<BlockEntity> callback) {
        // The default empty entity remains in the chunk for initial client rendering.
        if (RealmCopyProtection.protects((Level) (Object) this, pos)) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("RETURN"))
    private void twoh$recordCopyReplacement(BlockPos pos, BlockState state, int flags, int depth,
            CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValueZ() && (Level) (Object) this instanceof ServerLevel level
                && level.dimension() == TwohRealm.DIMENSION) {
            // The original block's native removal and drop callbacks can still use the mark this tick.
            RealmRealityCopy.blockReplaced(level, pos, state);
        }
    }
}
