package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

import rotp.core.api.time.TimeFlowMotion;

@Mixin(Projectile.class)
public abstract class ProjectileInheritedMotionMixin {
	@WrapOperation(method = "shootFromRotation", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;getKnownMovement()Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 jojo_ripples$inheritVanillaVelocity(Entity shooter, Operation<Vec3> original) {
		return shooter instanceof LivingEntity living ? TimeFlowMotion.knownMovementInVanillaUnits(living)
				: original.call(shooter);
	}
}
