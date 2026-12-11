package rotp.addons.twoh.realm.mixin;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.realm.RealmCopyProtection;

@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
abstract class RealmCopyBlockEntityTickerMixin {
    @Shadow @Final private BlockEntity blockEntity;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void twoh$skipCopiedBlockEntityTick(CallbackInfo callback) {
        if (RealmCopyProtection.protects(blockEntity.getLevel(), blockEntity.getBlockPos())) {
            callback.cancel();
        }
    }
}
