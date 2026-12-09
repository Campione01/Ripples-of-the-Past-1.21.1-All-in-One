package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * A blast's push on a field player, in its velocity's units. The explosion packet keeps vanilla's push, which its
 * client takes the same way from its own velocity (ClientPacketListenerTimeFlowImpulseMixin).
 */
@Mixin(Explosion.class)
public abstract class ExplosionTimeFlowMixin {
	@WrapOperation(method = "explode", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Entity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"), require = 1)
	private void jojo_ripples$blastAtRate(Entity entity, Vec3 motion, Operation<Void> original) {
		original.call(entity, entity instanceof Player player
				? TimeFlowPlayerActions.motionWithImpulse(player, player.getDeltaMovement(), motion) : motion);
	}
}
