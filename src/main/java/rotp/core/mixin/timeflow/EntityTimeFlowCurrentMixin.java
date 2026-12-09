package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * A current's push on a field player waits for the fluid's travel in the same tick, which takes it with its own push
 * (LivingEntityFluidTimeMixin): added here, it would push once a tick however many vanilla ticks the tick holds. The
 * least push for a being at rest is judged on the velocity in vanilla units.
 */
@Mixin(Entity.class)
public abstract class EntityTimeFlowCurrentMixin implements TimeFlowPlayerActions.FluidCurrent {
	@Unique private Vec3 jojo_ripples$fluidCurrent = Vec3.ZERO;
	@Unique private double jojo_ripples$fluidCarry = 1.0;

	@WrapMethod(method = "updateFluidHeightAndDoFluidPushing()V")
	private void jojo_ripples$holdCurrentForTravel(Operation<Void> original) {
		Entity self = (Entity) (Object) this;
		if (!(self instanceof Player player) || TimeFlowPlayerActions.motionRate(player) == 1.0F
				|| !player.isControlledByLocalInstance()) {
			original.call();
			return;
		}
		// One that no fluid travel took up pushes as ever, once.
		Vec3 before = self.getDeltaMovement().add(jojo_ripples$takeFluidCurrent());
		Vec3 judged = before.multiply(1.0 / jojo_ripples$fluidCarry, 1.0, 1.0 / jojo_ripples$fluidCarry);
		self.setDeltaMovement(judged);
		original.call();
		jojo_ripples$fluidCurrent = self.getDeltaMovement().subtract(judged);
		self.setDeltaMovement(before);
	}

	@Override
	public Vec3 jojo_ripples$takeFluidCurrent() {
		Vec3 current = jojo_ripples$fluidCurrent;
		jojo_ripples$fluidCurrent = Vec3.ZERO;
		return current;
	}

	@Override
	public void jojo_ripples$setFluidCarry(double carry) {
		jojo_ripples$fluidCarry = carry > 0.0 ? carry : 1.0;
	}
}
