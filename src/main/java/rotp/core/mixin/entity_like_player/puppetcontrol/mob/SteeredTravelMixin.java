package rotp.core.mixin.entity_like_player.puppetcontrol.mob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;

import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** The server moves a steered body only by the steps its judge took: a fish or a dolphin would make each of them twice. */
@Mixin(LivingEntity.class)
public abstract class SteeredTravelMixin {

	@WrapWithCondition(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;travel(Lnet/minecraft/world/phys/Vec3;)V"), require = 1)
	private boolean jojo_ripples$leaveStepsToItsGuide(LivingEntity body, Vec3 input) {
		return !SteeredMob.isMovedByItsGuide(body);
	}
}
