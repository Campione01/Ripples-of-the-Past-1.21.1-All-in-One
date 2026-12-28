package rotp.addons.twoh.overwrite.orders.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.MobOrders;

@Mixin(LivingEntity.class)
abstract class HeldTravelMixin {
    @WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;travel(Lnet/minecraft/world/phys/Vec3;)V"))
    private void twoh$holdBody(LivingEntity body, Vec3 input, Operation<Void> travel) {
        MobOrders.travel(body, input, held -> travel.call(body, held));
    }

    // Most who teleport by themselves do it when they are hit, outside their own tick.
    @Inject(method = "randomTeleport", at = @At("HEAD"), cancellable = true)
    private void twoh$holdFromTeleport(double x, double y, double z, boolean effects,
            CallbackInfoReturnable<Boolean> cir) {
        if (MobOrders.stays((LivingEntity) (Object) this)) cir.setReturnValue(false);
    }
}
