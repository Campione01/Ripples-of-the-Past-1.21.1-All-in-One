package rotp.addons.d4c.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.d4c.D4CCorpseStorage;

@Mixin(Level.class)
abstract class CorpseStorageLevelMixin {
    @Inject(method = "blockEntityChanged", at = @At("RETURN"))
    private void d4c$queueStorageScan(BlockPos pos, CallbackInfo ci) {
        D4CCorpseStorage.blockChanged((Level) (Object) this, pos);
    }
}
