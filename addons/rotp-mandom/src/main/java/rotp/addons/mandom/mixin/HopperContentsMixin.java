package rotp.addons.mandom.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(HopperBlockEntity.class)
abstract class HopperContentsMixin {
    @Inject(method = "setItem", at = @At("RETURN"))
    private void rotpMandom$set(int slot, ItemStack stack, CallbackInfo callback) {
        BlockEntity block = (BlockEntity) (Object) this;
        MandomRewindService.blockEntityChanged(block.getLevel(), block.getBlockPos());
    }

    @Inject(method = "removeItem", at = @At("RETURN"))
    private void rotpMandom$taken(int slot, int count, CallbackInfoReturnable<ItemStack> callback) {
        if (!callback.getReturnValue().isEmpty()) {
            BlockEntity block = (BlockEntity) (Object) this;
            MandomRewindService.blockEntityChanged(block.getLevel(), block.getBlockPos());
        }
    }
}
