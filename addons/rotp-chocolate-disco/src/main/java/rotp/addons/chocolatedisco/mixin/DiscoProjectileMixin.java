package rotp.addons.chocolatedisco.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.chocolatedisco.DiscoGrid;

@Mixin(Projectile.class)
abstract class DiscoProjectileMixin {
    // Reject the image before it can replace a floor or a real target on the same ray.
    @Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
    private void chocolateDisco$skipImage(Entity target, CallbackInfoReturnable<Boolean> result) {
        if (DiscoGrid.passesThroughImage((Projectile) (Object) this, target)) {
            result.setReturnValue(false);
        }
    }
}
