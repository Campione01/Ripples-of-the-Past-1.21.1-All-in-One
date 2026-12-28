package rotp.addons.mandom.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(Level.class)
abstract class LevelBlockEntityChangeMixin {
    // Both forms of BlockEntity.setChanged reach this method.
    @Inject(method = "blockEntityChanged", at = @At("HEAD"))
    private void rotpMandom$changed(BlockPos pos, CallbackInfo callback) {
        MandomRewindService.blockEntityChanged((Level) (Object) this, pos);
    }
}
