package rotp.addons.mandom.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(DecoratedPotBlockEntity.class)
abstract class DecoratedPotContentsMixin {
    @Inject(method = "setTheItem", at = @At("RETURN"))
    private void rotpMandom$pot(ItemStack stack, CallbackInfo callback) {
        BlockEntity block = (BlockEntity) (Object) this;
        MandomRewindService.blockEntityChanged(block.getLevel(), block.getBlockPos());
    }
}
