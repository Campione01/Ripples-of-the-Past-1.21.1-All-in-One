package rotp.core.gametest;

import rotp.core.network.s2c.TrTimeStopInstancePacket;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopState.ClientSegment;
import rotp.core.subsystems.timestop.TimeStopState.SegmentPresentation;

/** What the time stop game tests of a stop that the server may extend ask of the client protocol: what a packet says and a client keeps. */
final class TimeStopClientProtocol {
	private TimeStopClientProtocol() {}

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
