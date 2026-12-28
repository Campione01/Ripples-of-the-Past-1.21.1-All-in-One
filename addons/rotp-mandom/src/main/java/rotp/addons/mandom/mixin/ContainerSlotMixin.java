package rotp.addons.mandom.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.mandom.state.MandomRewindService;

// A furnace only notifies on an input change. Replacing a book in an occupied slot can keep the same block state.
@Mixin({AbstractFurnaceBlockEntity.class, ChiseledBookShelfBlockEntity.class})
abstract class ContainerSlotMixin {
    @Inject(method = "setItem", at = @At("RETURN"))
    private void rotpMandom$slot(int slot, ItemStack stack, CallbackInfo callback) {
        BlockEntity block = (BlockEntity) (Object) this;
        MandomRewindService.blockEntityChanged(block.getLevel(), block.getBlockPos());
    }
}
