package rotp.addons.twoh.realm.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.realm.RealmCopyProtection;

@Mixin(DragonEggBlock.class)
abstract class RealmCopyDragonEggMixin {
    @Inject(method = "teleport", at = @At("HEAD"), cancellable = true)
    private void twoh$denyCopiedEggTeleport(BlockState state, Level level, BlockPos pos, CallbackInfo callback) {
        if (RealmCopyProtection.protects(level, pos)) {
            callback.cancel();
        }
    }
}
