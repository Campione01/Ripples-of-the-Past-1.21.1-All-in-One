package rotp.addons.mandom.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(BaseContainerBlockEntity.class)
abstract class ContainerTakeMixin {
    @Inject(method = "removeItemNoUpdate", at = @At("RETURN"))
    private void rotpMandom$taken(int slot, CallbackInfoReturnable<ItemStack> callback) {
        if (!callback.getReturnValue().isEmpty()) {
            BlockEntity block = (BlockEntity) (Object) this;
            MandomRewindService.blockEntityChanged(block.getLevel(), block.getBlockPos());
        }
    }
}
