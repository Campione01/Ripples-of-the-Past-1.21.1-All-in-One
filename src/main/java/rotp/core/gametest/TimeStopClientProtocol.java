package rotp.core.gametest;

import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.network.s2c.TrTimeStopInstancePacket;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopState.ClientSegment;
import rotp.core.subsystems.timestop.TimeStopState.SegmentPresentation;

/**
 * What the time stop game tests of a stop that the server may extend ask of the client protocol: what a packet says and a client
 * keeps, and the purchase policy that says beforehand whether its owner would buy the next segment.
 */
final class TimeStopClientProtocol {
	private TimeStopClientProtocol() {}

	/** An answer about the next segment of a stop: its owner, the stop as it is, and the extensions bought before. */
	@FunctionalInterface
	interface Answer {
		boolean about(LivingEntity owner, TimeStopState.Instance segment, int priorExtensions);
	}

	/** A purchase policy that buys when {@code buys} says so and forecasts, with {@code forecast}, whether it would. */
	static TimeStopOvertimePolicy policy(Answer forecast, Answer buys) {
		return new TimeStopOvertimePolicy() {
			@Override
			public boolean canPayForExtension(LivingEntity owner, TimeStopState.Instance segment, int priorExtensions) {
				return forecast.about(owner, segment, priorExtensions);
			}

			@Override
			public boolean payForExtension(LivingEntity owner, TimeStopState.Instance expiring, int priorExtensions) {
				return buys.about(owner, expiring, priorExtensions);
			}
		};
	}

	/** A purchase policy whose forecast is what it buys: one without side effects. */
	static TimeStopOvertimePolicy policy(Answer buys) {
		return policy(buys, buys);
	}

	static boolean mayExtend(TrTimeStopInstancePacket packet) {
		return packet.mayExtend();
	}

	static boolean mayExtend(ClientSegment segment) {
		return segment.mayExtend();
	}

	static ClientSegment segmentOf(TrTimeStopInstancePacket packet) {
		return packet.toClientSegment();
	}

	static ClientSegment segment(boolean mayExtend, long token) {
		return new ClientSegment(SegmentPresentation.FULL_OPENING, token, mayExtend);
	}

	static int waitLimit() {
		return TimeStopState.EXTENSION_WAIT_LIMIT_TICKS;
	}
}
