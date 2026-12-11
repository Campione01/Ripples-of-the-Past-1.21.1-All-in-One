package rotp.addons.twoh.realm.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.realm.RealmCopyProtection;

@Mixin(value = BlockCapability.class, remap = false)
abstract class RealmCopyBlockCapabilityMixin {
    @Inject(method = "getCapability", at = @At("HEAD"), cancellable = true)
    private void twoh$hideCopiedItemHandler(Level level, BlockPos pos, BlockState state, BlockEntity blockEntity,
            Object context, CallbackInfoReturnable<Object> callback) {
        // A caller may already have an entity reference and bypass Level#getBlockEntity.
        if ((Object) this == Capabilities.ItemHandler.BLOCK && RealmCopyProtection.protects(level, pos)) {
            callback.setReturnValue(null);
        }
    }
}
