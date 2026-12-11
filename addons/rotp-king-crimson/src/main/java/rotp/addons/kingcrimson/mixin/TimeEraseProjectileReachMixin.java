package rotp.addons.kingcrimson.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import rotp.addons.kingcrimson.state.KingCrimsonEraseReach;

@Mixin(Projectile.class)
public abstract class TimeEraseProjectileReachMixin {
    @WrapOperation(method = "canHitEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;canBeHitByProjectile()Z"))
    private boolean kingCrimson$testForShooter(Entity target, Operation<Boolean> original) {
        return KingCrimsonEraseReach.withTargetingSource((Projectile) (Object) this, () -> original.call(target));
    }
}
