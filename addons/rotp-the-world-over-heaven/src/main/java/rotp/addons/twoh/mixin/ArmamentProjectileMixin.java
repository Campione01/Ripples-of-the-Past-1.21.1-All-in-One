package rotp.addons.twoh.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.TwohTrueDamage;

/** The incoming event's damage source is final. Keep the projectile's impact and replace just the native hit. */
@Mixin(LivingEntity.class)
abstract class ArmamentProjectileMixin {
    @WrapMethod(method = "hurt")
    private boolean twoh$projectileHit(DamageSource source, float amount, Operation<Boolean> original) {
        if (source.getDirectEntity() instanceof Projectile) {
            return TwohTrueDamage.projectileHit((LivingEntity) (Object) this, source, amount, original);
        }
        return original.call(source, amount);
    }
}
