package rotp.addons.mandom.mixin;

import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.mandom.state.MandomRewindService;

// These clear their lists without calling setChanged.
@Mixin({BaseContainerBlockEntity.class, CampfireBlockEntity.class, ChiseledBookShelfBlockEntity.class})
abstract class ContainerClearMixin {
    @Inject(method = "clearContent", at = @At("RETURN"))
    private void rotpMandom$cleared(CallbackInfo callback) {
        BlockEntity block = (BlockEntity) (Object) this;
        MandomRewindService.blockEntityChanged(block.getLevel(), block.getBlockPos());
    }
}
