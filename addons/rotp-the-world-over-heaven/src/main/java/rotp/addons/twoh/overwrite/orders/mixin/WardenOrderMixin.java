package rotp.addons.twoh.overwrite.orders.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.MobOrders;

@Mixin(Warden.class)
abstract class WardenOrderMixin {
    @Inject(method = "canTargetEntity", at = @At("HEAD"), cancellable = true)
    private void twoh$calmAnger(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (MobOrders.calm((Warden) (Object) this)) cir.setReturnValue(false);
    }
}
