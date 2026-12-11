package rotp.addons.twoh.overwrite.conversion.abilities.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.abilities.MorphAbilityService;

@Mixin(Projectile.class)
abstract class MorphProjectileImpactMixin {
    @WrapMethod(method = "hitTargetOrDeflectSelf")
    private ProjectileDeflection twoh$attributeMorphHit(HitResult hit, Operation<ProjectileDeflection> original) {
        try (var scope = MorphAbilityService.effectSourceScope((Projectile) (Object) this)) {
            return original.call(hit);
        }
    }
}
