package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.directional_gravity.DirectionalGravityRuntime;
import rotp.core.subsystems.time.MotionTimeScale;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * Creative flight of a field player: its horizontal travel runs on the film like walking, and its vertical motion, kept
 * in world units as in any other travel, holds the tick's vanilla ticks of input and of Player.travel's 0.6 drag.
 */
@Mixin(Player.class)
public abstract class PlayerTimeFlowFlightMixin implements TimeFlowPlayerActions.FlightLift {
	@Unique private double jojo_ripples$flightLift;

	@Override
	public void jojo_ripples$liftFlight(double lift) {
		jojo_ripples$flightLift += lift;
	}

	@WrapMethod(method = "travel")
	private void jojo_ripples$filmFlight(Vec3 input, Operation<Void> original) {
		Player self = (Player) (Object) this;
		double lift = jojo_ripples$flightLift;
		jojo_ripples$flightLift = 0.0;
		float rate = TimeFlowPlayerActions.motionRate(self);
		if (rate == 1.0F || !self.getAbilities().flying || self.isPassenger() || !self.isControlledByLocalInstance()) {
			if (lift != 0.0) {
				// Along the player's own up, as the input was taken.
				try (var frame = DirectionalGravityRuntime.enterLocalFrame(self)) {
					self.setDeltaMovement(self.getDeltaMovement().add(0.0, lift, 0.0));
				}
			}
			original.call(input);
			return;
		}
		try (var frame = DirectionalGravityRuntime.enterLocalFrame(self)) {
			Vec3 velocity = self.getDeltaMovement();
			double[] film = MotionTimeScale.flightFilm(velocity.y / rate, lift, rate);
			// Player.travel moves by this and keeps 0.6 of it; the tick's whole height is the move.
			self.setDeltaMovement(velocity.x, film[0], velocity.z);
			original.call(input);
			Vec3 after = self.getDeltaMovement();
			self.setDeltaMovement(after.x, film[1] * rate, after.z);
		}
	}
}
