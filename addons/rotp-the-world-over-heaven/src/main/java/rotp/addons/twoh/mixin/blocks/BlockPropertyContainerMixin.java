package rotp.addons.twoh.mixin.blocks;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(BaseContainerBlockEntity.class)
abstract class BlockPropertyContainerMixin {
    @Inject(method = "canOpen", at = @At("HEAD"), cancellable = true)
    private void twoh$enforceSeal(Player viewer, CallbackInfoReturnable<Boolean> cir) {
        var container = (BaseContainerBlockEntity) (Object) this;
        if (container.getLevel() instanceof ServerLevel level
                && BlockOverwrites.containerSealedFor(level, container.getBlockPos(), viewer.getUUID())) {
            cir.setReturnValue(false);
        }
    }
}
