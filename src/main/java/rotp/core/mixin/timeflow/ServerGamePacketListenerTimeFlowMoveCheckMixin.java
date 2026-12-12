package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import rotp.core.api.control.PlayerFlightTransit;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * A field player's client moves r vanilla ticks of its way in a tick, so handleMovePlayer's "moved too quickly" limit
 * on the squared way of a packet takes r squared. The rate is the highest of the last two seconds: a client still
 * moves at the old rate until the field's change reaches it. A slow field keeps vanilla's limit; a rate is at most
 * EntityTimeRates.MAX_RATE.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerTimeFlowMoveCheckMixin implements PlayerFlightTransit.MotionLimit {
	@Unique private static final int RATE_HOLD_TICKS = 40;

	@Shadow public ServerPlayer player;
	@Unique private float jojo_ripples$recentRate = 1.0F;
	@Unique private int jojo_ripples$recentRateHold;

	@Inject(method = "tick", at = @At("HEAD"))
	private void jojo_ripples$noteRecentRate(CallbackInfo ci) {
		float rate = jojo_ripples$rate();
		if (rate >= jojo_ripples$recentRate) {
			jojo_ripples$recentRate = rate;
			jojo_ripples$recentRateHold = RATE_HOLD_TICKS;
		}
		else if (--jojo_ripples$recentRateHold <= 0) {
			jojo_ripples$recentRate = rate;
			jojo_ripples$recentRateHold = RATE_HOLD_TICKS;
		}
	}

	@ModifyConstant(method = "handleMovePlayer", constant = { @Constant(floatValue = 100.0F),
			@Constant(floatValue = 300.0F) }, require = 2)
	private float jojo_ripples$allowTheFieldsWay(float limit) {
		return rotp$scaledFlightLimit(limit);
	}

	@Override
	public float rotp$scaledFlightLimit(float limit) {
		float rate = Math.max(jojo_ripples$recentRate, jojo_ripples$rate());
		return limit * rate * rate;
	}

	@Unique
	private float jojo_ripples$rate() {
		return Math.max(1.0F, TimeFlowPlayerActions.motionRate(player));
	}
}
