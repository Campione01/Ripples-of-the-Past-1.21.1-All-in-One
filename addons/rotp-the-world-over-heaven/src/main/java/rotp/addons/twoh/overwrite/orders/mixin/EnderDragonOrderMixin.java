package rotp.addons.twoh.overwrite.orders.mixin;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.overwrite.MobOrders;

@Mixin(EnderDragon.class)
abstract class EnderDragonOrderMixin {
    // The wings throw their victims before any damage is dealt.
    @Inject(method = "knockBack(Lnet/minecraft/server/level/ServerLevel;Ljava/util/List;)V", at = @At("HEAD"),
            cancellable = true)
    private void twoh$calmWings(ServerLevel level, List<Entity> targets, CallbackInfo ci) {
        if (MobOrders.calm((EnderDragon) (Object) this)) ci.cancel();
    }

    @Inject(method = "hurt(Ljava/util/List;)V", at = @At("HEAD"), cancellable = true)
    private void twoh$calmBite(List<Entity> targets, CallbackInfo ci) {
        if (MobOrders.calm((EnderDragon) (Object) this)) ci.cancel();
    }
}
