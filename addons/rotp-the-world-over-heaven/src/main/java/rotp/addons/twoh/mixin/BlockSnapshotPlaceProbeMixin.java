package rotp.addons.twoh.mixin;

import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.TwohBlockPlaceProbe;

@Mixin(value = BlockSnapshot.class, remap = false)
public abstract class BlockSnapshotPlaceProbeMixin {
    @Inject(method = "getCurrentState", at = @At("HEAD"), cancellable = true, remap = false)
    private void twoh$plannedBlockState(CallbackInfoReturnable<BlockState> callback) {
        var state = TwohBlockPlaceProbe.prospectiveState((BlockSnapshot) (Object) this);
        if (state != null) {
            callback.setReturnValue(state);
        }
    }
}
