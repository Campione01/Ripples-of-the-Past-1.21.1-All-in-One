package rotp.core.api.timestop;

import javax.annotation.Nullable;

/**
 * Stand-scoped time-stop behavior supplied by an addon. Policy queries must
 * be side-effect free. Startup-cost queries may run both during action admission
 * and immediately before the server commits a time stop.
 */
public interface TimeStopBehaviorPolicy {
	default TimeStopStartupCostDecision startupCost(
			TimeStopStartupCostContext context) {
		return TimeStopStartupCostDecision.pass();
	}

	default TimeStopAudioDecision audio(TimeStopAudioContext context) {
		return TimeStopAudioDecision.pass();
	}

	@Nullable
	default TimeStopProgressionPolicy progression() {
		return null;
	}

	/** Opts new casts into a server-side overtime purchase at natural expiry. */
	@Nullable
	default TimeStopOvertimePolicy overtime() {
		return null;
	}

	/** Makes new instances use the absolute movement and interruption rules. */
	default boolean absolute() {
		return false;
	}

	/** Keeps this Stand's time stops and their owner's movement effect through ordinary Stand nullification. */
	default boolean resistsStandNullification() {
		return false;
	}
}
