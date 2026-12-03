package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import rotp.core.subsystems.time.TimeFlowPlayerActions;
import rotp.core.powersystem.standpower.entity.StandEntity;

@Mixin(Entity.class)
public abstract class PlayerTimeFlowMovementThresholdMixin {
	// The second constant tests the squared displacement after collision, including web drag.
	@ModifyConstant(method = "move", constant = @Constant(doubleValue = 1.0E-7, ordinal = 1))
	private double jojo_ripples$scaleMinimumDisplacement(double threshold) {
		float rate = 1.0F;
		if ((Object) this instanceof ServerPlayer player) {
			rate = TimeFlowPlayerActions.motionRate(player);
		}
		else if ((Object) this instanceof StandEntity stand) {
			rate = stand.ownerTimeMotionRate();
		}
		return rate < 1.0F ? threshold * rate * rate : threshold;
	}
}
