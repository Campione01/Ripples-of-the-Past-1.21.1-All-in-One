package rotp.addons.twoh.overwrite.conversion.species.mixin;

import rotp.addons.twoh.overwrite.conversion.traits.MorphTraits;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class MorphBlockMovementMixin {
    @Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
    private void twoh$ignoreSpeciesBlock(BlockState block, Vec3 multiplier, CallbackInfo callback) {
        if (MorphTraits.ignoresBlock((Entity) (Object) this, block)) callback.cancel();
    }
}
