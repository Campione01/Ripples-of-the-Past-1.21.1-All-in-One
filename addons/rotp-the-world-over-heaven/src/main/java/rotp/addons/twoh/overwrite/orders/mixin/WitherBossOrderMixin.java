package rotp.addons.twoh.overwrite.orders.mixin;

import net.minecraft.world.entity.boss.wither.WitherBoss;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.MobOrders;

@Mixin(WitherBoss.class)
abstract class WitherBossOrderMixin {
    // The side heads also shoot at random places without any target.
    @Inject(method = "performRangedAttack(IDDDZ)V", at = @At("HEAD"), cancellable = true)
    private void twoh$calmHeads(int head, double x, double y, double z, boolean dangerous, CallbackInfo ci) {
        if (MobOrders.calm((WitherBoss) (Object) this)) ci.cancel();
    }
}
