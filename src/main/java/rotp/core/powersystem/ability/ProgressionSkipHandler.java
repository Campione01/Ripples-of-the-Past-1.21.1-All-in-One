package rotp.core.powersystem.ability;

import rotp.core.powersystem.standpower.StandPower;

public interface ProgressionSkipHandler {
	void onProgressionSkipped(StandPower power);

	default void onProgressionSkipped(StandPower power, boolean administrative) {
		onProgressionSkipped(power);
	}
}
