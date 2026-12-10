package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * A current's push on a field player waits for the fluid's travel in the same tick, which takes it with its own push
 * (LivingEntityFluidTimeMixin): added here, it would push once a tick however many vanilla ticks the tick holds. The
 * least push for a being at rest is judged on the velocity in vanilla units. Only players override the push, so that
 * no other entity pays for it.
 */
@Mixin(Player.class)
public abstract class PlayerTimeFlowCurrentMixin extends LivingEntity implements TimeFlowPlayerActions.FluidCurrent {
	@Unique private Vec3 jojo_ripples$fluidCurrent = Vec3.ZERO;
	@Unique private double jojo_ripples$fluidCarry = 1.0;

	private PlayerTimeFlowCurrentMixin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	@Override
	public void updateFluidHeightAndDoFluidPushing() {
		if (TimeFlowPlayerActions.motionRate(this) == 1.0F || !isControlledByLocalInstance()) {
			super.updateFluidHeightAndDoFluidPushing();
			return;
		}
		// One that no fluid travel took up pushes as ever, once.
		Vec3 before = getDeltaMovement().add(jojo_ripples$takeFluidCurrent());
		Vec3 judged = before.multiply(1.0 / jojo_ripples$fluidCarry, 1.0, 1.0 / jojo_ripples$fluidCarry);
		setDeltaMovement(judged);
		super.updateFluidHeightAndDoFluidPushing();
		jojo_ripples$fluidCurrent = getDeltaMovement().subtract(judged);
		setDeltaMovement(before);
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
