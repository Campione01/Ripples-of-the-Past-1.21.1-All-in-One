package rotp.core.powersystem.standpower.entity;

import net.minecraft.world.entity.LivingEntity;

/**
 * The finisher meter of the arms of the arms' mode while none are out (agy, R778 #921): the arms are gone ten ticks after a
 * blow, and the meter goes on as if the Stand had stood beside its user meanwhile, with the same hold and the same fall. It
 * ends with the mode, with a Stand that comes whole, with the Stand's change and with its user's death. Kept by the user's
 * StandPower on either side, each counting for itself, and not saved.
 */
public final class KeptFinisherMeter {
	private float value;
	private int noDecayTicks;

	/** 0 to 1, whether or not its user has unlocked the meter; 0 with nothing kept. */
	public float value() {
		return value;
	}

	public void clear() {
		value = 0;
		noDecayTicks = 0;
	}

	/** These arms go. */
	public void takeFrom(StandEntity arms) {
		value = arms.lockedFinisherMeter();
		noDecayTicks = arms.noFinisherDecayTicks;
	}

	/** These arms have come, and count on. The value is the server's to set, a client's copy is told it. */
	public void giveTo(StandEntity arms) {
		if (!arms.level().isClientSide()) {
			arms.setFinisherMeter(Math.max(value, arms.lockedFinisherMeter()));
		}
		arms.noFinisherDecayTicks = Math.max(noDecayTicks, arms.noFinisherDecayTicks);
		clear();
	}

	/** A tick without a Stand. */
	public void tick(LivingEntity user) {
		if (noDecayTicks > 0) {
			noDecayTicks--;
		}
		else if (value > 0) {
			value = StandEntity.finisherMeterAfterDecay(value, user);
		}
	}
}
