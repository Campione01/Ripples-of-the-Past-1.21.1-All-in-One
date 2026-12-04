package rotp.core.gametest;

import rotp.core.subsystems.time.TimeFlowEntityClock;
import rotp.core.subsystems.time.TimeFlowPlayback;
import rotp.core.subsystems.time.TimeFlowProgress;
import rotp.core.subsystems.time.TimeFlowStepIndex;

/**
 * A boat or minecart that a time-flow field moves one unit a step, as a client plays it back: the server's pose after
 * each tick that moved it, approached by vanilla's packet interpolation over the steps {@link TimeFlowPlayback} gives.
 * Beside it the pause a client keeps between two blocks it breaks. Plain arithmetic, shared by the GameTests and the
 * plain-JVM smoke test: it loads no game class.
 */
public final class TimeFlowPlaybackSimulation {
	private TimeFlowPlaybackSimulation() {}

	/** How evenly the client's vehicle moved after its start-up, against its mean move a tick. */
	public record Pace(double mean, double slowest, double fastest, int stalls, double finalGap) {}

	/** LevelTickRateState.stepsAt for one step a tick at rate 1. */
	public static int stepsAt(long time, float rate) {
		double perTick = Math.min(rate, 64.0F);
		return (int) (Math.floor((time + 1) * perTick) - Math.floor(time * perTick));
	}

	/**
	 * Runs the vehicle for this many ticks. Every {@code lateEvery}-th pose reaches the client a tick late, none when 0.
	 * {@code extraSteps} is added to the interpolation steps, for telling what fewer or more of them would do.
	 */
	public static Pace run(float rate, boolean driven, int ticks, int lateEvery, int extraSteps) {
		int steps = TimeFlowPlayback.lerpSteps(rate, driven) + extraSteps;
		double server = 0.0;
		double client = 0.0;
		double target = 0.0;
		int left = 0;
		int poses = 0;
		double heldPose = Double.NaN;
		double sum = 0.0;
		double slowest = Double.POSITIVE_INFINITY;
		double fastest = 0.0;
		int stalls = 0;
		int counted = 0;
		for (int tick = 0; tick < ticks; tick++) {
			double arrived = heldPose;
			heldPose = Double.NaN;
			int moved = stepsAt(tick, rate);
			if (moved > 0) {
				server += moved;
				poses++;
				if (lateEvery > 0 && poses % lateEvery == 0) {
					heldPose = server;
				}
				else {
					arrived = server;
				}
			}
			if (!Double.isNaN(arrived)) {
				target = arrived;
				left = Math.max(steps, 1);
			}
			double before = client;
			if (left > 0) {
				// Entity.lerpPositionAndRotationStep
				client += (target - client) / left;
				left--;
			}
			if (tick >= ticks / 4) {
				double move = client - before;
				sum += move;
				slowest = Math.min(slowest, move);
				fastest = Math.max(fastest, move);
				if (move <= 1.0E-12) {
					stalls++;
				}
				counted++;
			}
		}
		double mean = sum / counted;
		return new Pace(mean, slowest / mean, fastest / mean, stalls, server - client);
	}

	/**
	 * The ticks a client lets pass between two blocks at this rate, counted as MultiPlayerGameModeTimeFlowMixin counts
	 * them before vanilla's continueDestroyBlock: a pause above 0 takes the tick and one off, a pause of 0 lets the
	 * next block start.
	 */
	public static int breakPauseTicks(int pause, float rate) {
		int delay = pause;
		double fraction = 0.0;
		int ticks = 0;
		while (delay > 0 && ticks < 100_000) {
			if (rate != 1.0F) {
				double elapsed = fraction + rate;
				int steps = (int) elapsed;
				fraction = elapsed - steps;
				delay = TimeFlowProgress.pauseBeforeVanillaStep(delay, steps);
			}
			if (delay > 0) {
				delay--;
				ticks++;
			}
		}
		return ticks;
	}

	/** Null when the pause between two blocks passes at every rate as fast as the rate says, else what went wrong. */
	public static String breakPauseFault() {
		int vanilla = 5;
		for (float rate : rates()) {
			// The whole ticks in which the rate adds up to the pause; a tick always, as the pause is counted in ticks.
			int expected = Math.max(1, (int) Math.ceil(vanilla / (double) rate - 1.0E-6));
			int ticks = breakPauseTicks(vanilla, rate);
			if (ticks != expected) {
				return "The pause between two blocks took " + ticks + " ticks at rate " + rate + ", not " + expected;
			}
		}
		return null;
	}

	/**
	 * Null when an entity a client keeps to the server's rate takes the server's steps and is drawn on its way through
	 * each of them without a halt or a jump, else what went wrong. The entity moves one unit a step; four frames are
	 * drawn after each client tick.
	 */
	public static String entityClockFault() {
		for (float rate : new float[] { 1.0F / 40.0F, 1.0F / 16.0F, 0.125F, 0.2F, 0.25F, 0.3F, 0.5F, 0.7F, 0.9F, 1.5F, 2.0F,
				2.5F, 4.0F, 8.0F, 64.0F }) {
			long index = 1000;
			long tick = 0;
			TimeFlowEntityClock clock = new TimeFlowEntityClock(rate, index, tick, 0.0F);
			long position = 0;
			long old = 0;
			long expected = 0;
			double drawn = 0.0;
			double widest = 0.0;
			double narrowest = Double.POSITIVE_INFINITY;
			boolean moving = false;
			int ticks = Math.max(200, (int) (200.0F / rate));
			for (int i = 0; i < ticks; i++) {
				tick++;
				int steps = clock.steps(index, tick);
				expected += stepsAt(index, rate);
				if (steps > 0) {
					clock.stepped(index, tick);
					old = position;
					position += steps;
				}
				index++;
				for (int frame = 0; frame < 4; frame++) {
					double shown = old + (position - old) * (double) clock.partialTick(tick, frame / 4.0F);
					if (shown < drawn - 1.0E-6) {
						return "The entity was drawn going back at rate " + rate + ": " + drawn + " then " + shown;
					}
					if (moving) {
						widest = Math.max(widest, shown - drawn);
						narrowest = Math.min(narrowest, shown - drawn);
					}
					moving |= steps > 0 && frame > 0;
					drawn = shown;
				}
			}
			if (position != expected) {
				return "The entity took " + position + " steps of the server's " + expected + " at rate " + rate;
			}
			// A quarter of a tick shows a quarter of what the quickest tick covers at most, of the slowest at least.
			double most = rate >= 1.0F ? Math.ceil(rate) / 4.0 : 0.25 / Math.floor(1.0 / rate + 1.0E-4);
			double least = rate >= 1.0F ? Math.floor(rate) / 4.0 : 0.25 / TimeFlowPlayback.poseInterval(rate);
			if (widest > most + 1.0E-4 || narrowest < least - 1.0E-4) {
				return "The entity's frames at rate " + rate + " cover between " + narrowest + " and " + widest
						+ " of a step, not between " + least + " and " + most;
			}

			// The client's step index is set back a tick or two, then forward: every step is taken once.
			TimeFlowEntityClock jumpy = new TimeFlowEntityClock(rate, 5000, 0, 0.0F);
			long taken = 0;
			long asked = 0;
			for (long at : new long[] { 5000, 5001, 5002, 5002, 5001, 5003, 5006, 5007, 5007, 5008, 5010, 5011 }) {
				// A count below one is a tick the entity waits.
				taken += Math.max(0, jumpy.steps(at, ++asked));
			}
			long due = 0;
			for (long at = 5000; at <= 5011; at++) {
				due += stepsAt(at, rate);
			}
			if (taken != due) {
				return "Through a game time set back and forward the entity took " + taken + " steps of " + due
						+ " at rate " + rate;
			}
		}
		// An entity that was not ticked for a while (stopped time, a ride) does not make up for it, nor one whose
		// game time turns out to be another altogether.
		TimeFlowEntityClock idle = new TimeFlowEntityClock(4.0F, 700, 0, 0.0F);
		if (idle.steps(700, 1) != 4 || idle.steps(900, 201) != 4 || idle.steps(901, 202) != 4
				|| idle.steps(9000, 203) != 4 || idle.steps(9001, 204) != 4) {
			return "An entity made up for ticks it was not there for";
		}
		// A step index set further than a tick or two is another count: the entity carries on from it. It does not
		// make up for what the leap skipped, nor wait out what it had taken.
		TimeFlowEntityClock leapt = new TimeFlowEntityClock(4.0F, 700, 0, 0.0F);
		if (leapt.steps(700, 1) != 4 || leapt.steps(704, 2) != 4 || leapt.steps(705, 3) != 4
				|| leapt.steps(702, 4) != 4 || leapt.steps(703, 5) != 4) {
			return "An entity whose step index leapt made up for the leap, or waited it out";
		}
		String fault = freshFault();
		if (fault == null) {
			fault = stepIndexFault();
		}
		return fault != null ? fault : retimeFault();
	}

	// An entity the server has not ticked yet waits for the position the tracker sends before its first step.
	private static String freshFault() {
		TimeFlowEntityClock fresh = new TimeFlowEntityClock(4.0F, 300, 0, 0.0F);
		fresh.holdUntilPlaced();
		if (fresh.steps(300, 1) != 0) {
			return "A new entity stepped before the server had placed it";
		}
		fresh.placed();
		int first = fresh.steps(301, 2);
		if (first != 4) {
			return "Once placed, a new entity took " + first + " steps in its first tick at rate 4";
		}
		TimeFlowEntityClock unplaced = new TimeFlowEntityClock(4.0F, 300, 0, 0.0F);
		unplaced.holdUntilPlaced();
		if (unplaced.steps(300, 1) != 0 || unplaced.steps(301, 2) != 0) {
			return "A new entity did not wait two ticks for its place";
		}
		int late = unplaced.steps(302, 3);
		if (late != 4) {
			return "A new entity that was never placed took " + late + " steps after its wait";
		}
		return null;
	}

	/**
	 * Null when the client's step index goes on by one a tick through a frame that catches up with several and through
	 * the tick the two clocks set each other back and on by, and takes the level's time where the server is that far
	 * off, else what went wrong.
	 */
	public static String stepIndexFault() {
		// The Overworld's time is sent before the server moves it on, every other level's after.
		if (TimeFlowStepIndex.sentTime(100, true) != 100 || TimeFlowStepIndex.sentTime(100, false) != 99) {
			return "The time the server sent is not the Overworld's own count, or not one less in another level";
		}
		TimeFlowStepIndex index = new TimeFlowStepIndex();
		if (index.upcoming(59) != 60) {
			return "The step index of a plain tick is not the time after the level's";
		}
		// Two seconds in its level: after them the index is no longer new to it.
		for (long time = 60; time < 100; time++) {
			index.next(time, 1, 0);
		}
		if (index.upcoming(100) != 101 || index.next(100, 1, 0) != 101 || index.next(101, 1, 0) != 102
				|| index.upcoming(500) != 103) {
			return "The step index of a plain tick is not the time after the level's";
		}
		// The server's time, 107, comes to a frame that catches up with six ticks: the level counts them on top of it.
		for (int i = 0; i < 6; i++) {
			long got = index.next(107 + i, 6, 0);
			if (got != 103 + i) {
				return "In a frame of six ticks the step index went to " + got + ", not on to " + (103 + i);
			}
		}
		// The level's count stays ahead until the server sends the time again: the index does not follow it.
		if (index.next(113, 1, 0) != 109 || index.next(114, 1, 0) != 110) {
			return "After a frame that caught up, the step index followed the level's count";
		}
		// The server puts the level back where the index is; then a tick back and a tick on, as the two clocks do.
		if (index.next(110, 1, 0) != 111 || index.next(110, 1, 0) != 112 || index.next(111, 1, 0) != 113
				|| index.next(113, 1, 0) != 114) {
			return "The step index followed a time set by one tick";
		}
		// The level is set four ticks on in a frame of a single tick: the server is that far on.
		if (index.next(118, 1, 0) != 119) {
			return "The step index did not take a time the server set in a plain frame";
		}
		// A frame gave up two of its ticks; say they did go by on this client. Two ticks apart with no time set:
		// the level is right once that has lasted for two of the times the server sends.
		if (index.next(119, 1, 2) != 122) {
			return "The ticks a frame gave up were not counted";
		}
		for (int i = 1; i <= 39; i++) {
			long got = index.next(119 + i, 1, 0);
			long due = i < 39 ? 122 + i : 159;
			if (got != due) {
				return "Two ticks off the level's time for " + i + " ticks, the step index was " + got + ", not " + due;
			}
		}
		// Another time altogether is taken as it is.
		if (index.next(9000, 3, 0) != 9001) {
			return "The step index kept to a time far from the level's";
		}
		index.forget();
		if (index.next(9010, 4, 0) != 9011) {
			return "A forgotten step index did not start from the level's time";
		}
		// New to its level, the index takes the server's word for a single tick too: the time a client arrives with
		// is older than it looks. Not a time that a frame's catching up has counted on, with or without a new send.
		if (index.next(9011, 1, 0) != 9012 || index.next(9013, 3, 0) != 9013 || index.next(9014, 3, 0) != 9014
				|| index.next(9015, 1, 0) != 9015 || index.next(9015, 1, 0) != 9016) {
			return "New to its level, the step index took a time that a frame's catching up had counted on";
		}
		if (index.next(9017, 1, 0) != 9018) {
			return "New to its level, the step index did not take a time the server set by one tick";
		}
		for (int i = 0; i < 40; i++) {
			index.next(9018 + i, 1, 0);
		}
		if (index.next(9059, 1, 0) != 9059) {
			return "Two seconds into its level, the step index still followed a time set by one tick";
		}
		return null;
	}

	// A rate that changes between two ticks: the frames carry on from what was drawn and reach the next step in time.
	private static String retimeFault() {
		for (float next : new float[] { 0.5F, 1.0F / 16.0F, 0.3F, 1.5F, 4.0F }) {
			long index = 2003;
			long tick = 10;
			TimeFlowEntityClock clock = new TimeFlowEntityClock(0.25F, index, tick, 0.0F);
			double old = 0.0;
			double position = 0.0;
			// Up to a step and one tick beyond it.
			for (boolean stepped = false; !stepped;) {
				tick++;
				int steps = clock.steps(index, tick);
				if (steps > 0) {
					clock.stepped(index, tick);
					old = position;
					position += steps;
					stepped = true;
				}
				index++;
			}
			tick++;
			clock.steps(index, tick);
			index++;
			double before = old + (position - old) * (double) clock.partialTick(tick, 0.6F);
			if (!(before > old + 0.3 && before < position - 0.3)) {
				return "Fixture: the entity should be drawn between two steps, at " + before;
			}
			old = before;
			clock.retime(next, index, tick, 0.6F);
			double after = old + (position - old) * (double) clock.partialTick(tick, 0.6F);
			if (Math.abs(after - before) > 1.0E-6) {
				return "A change of rate to " + next + " moved the entity from " + before + " to " + after;
			}
			double drawn = after;
			for (int waited = 0; waited < 100; waited++) {
				// The last frame before the next tick.
				double last = old + (position - old) * (double) clock.partialTick(tick, 0.999F);
				if (last < drawn - 1.0E-6) {
					return "After a change of rate to " + next + " the entity was drawn going back";
				}
				drawn = last;
				tick++;
				if (clock.steps(index, tick) > 0) {
					if (drawn < position - 0.02) {
						return "The entity stepped at the new rate " + next + " before its frames had covered the step"
								+ " before: " + drawn + " of " + position;
					}
					if (stepsAt(index, next) <= 0) {
						return "After a change of rate to " + next + " the entity stepped out of the server's turn";
					}
					break;
				}
				if (drawn > position - 1.0E-3) {
					return "After a change of rate to " + next + " the frames stood still before the next step";
				}
				index++;
			}
		}
		return null;
	}

	/**
	 * Null when the boat of a driver whose client rowed on for a tick at full speed before it heard of a field below
	 * rate 1 glides on into the field, never back and never still, else what went wrong. One unit a tick before the
	 * field. The server took the boat over at 0, the client had got to 1 and its pose of that tick reaches the server in
	 * the next one, where TimeFlowPlayback.takesDriverPose decides whether it counts. The client hears of the field with
	 * the takeover's pose, which its glide covers, and approaches each later pose as ClientVehicleTimeFlow does.
	 */
	public static String entryLeadFault() {
		for (float rate : new float[] { 1.0F / 16.0F, 0.125F, 0.2F, 0.25F, 0.3F, 0.5F, 0.7F }) {
			int interval = TimeFlowPlayback.poseInterval(rate);
			for (int at = 100; at < 100 + interval; at++) {
				double server = 0.0;
				boolean stepped = false;
				double client = 1.0;
				double target = client + 1.0;
				int left = TimeFlowPlayback.entrySteps(rate);
				for (int tick = 1; tick <= 4 * interval; tick++) {
					if (tick == 2 && TimeFlowPlayback.takesDriverPose(tick, stepped)) {
						server = 1.0;
					}
					boolean posed = stepsAt(at + tick - 1, rate) > 0;
					if (posed) {
						server += 1.0;
						stepped = true;
					}
					// The takeover's own pose, of tick 1, is covered by the glide.
					if (posed && tick > 1) {
						target = server;
						left = TimeFlowPlayback.lerpSteps(rate, true);
					}
					double before = client;
					if (left > 0) {
						client += (target - client) / left;
						left--;
					}
					double move = client - before;
					if (move <= 1.0E-9) {
						return "A boat rowed a tick ahead into a field at " + rate + " stood still or went back, tick " + tick
								+ " after the takeover at phase " + (at - 100);
					}
					if (move > 1.0 + 1.0E-9) {
						return "A boat rowed a tick ahead into a field at " + rate + " sped up to " + move;
					}
				}
			}
		}
		return null;
	}

	/** The rates the playback is checked at: both ends, whole and broken rates on either side of 1. */
	public static float[] rates() {
		return new float[] { 1.0F / 40.0F, 1.0F / 16.0F, 0.125F, 0.2F, 0.25F, 0.3F, 0.4F, 0.5F, 0.7F, 0.9F, 1.0F, 1.5F, 2.0F,
				2.5F, 3.0F, 4.0F, 8.0F };
	}

	/** Null when the playback keeps an even pace at every rate, else what went wrong. */
	public static String check() {
		for (float rate : rates()) {
			int ticks = Math.max(400, (int) (400.0F / rate));
			for (boolean driven : new boolean[] { true, false }) {
				Pace even = run(rate, driven, ticks, 0, 0);
				if (even.stalls() > 0 || even.slowest() < 0.7 || even.fastest() > 1.25) {
					return "Uneven playback at rate " + rate + (driven ? " (driven): " : " (watched): ") + even;
				}
				if (Math.abs(even.mean() - rate) > rate * 0.01) {
					return "The playback fell behind at rate " + rate + ": " + even;
				}
				// A pose that comes a tick late must not stop the vehicle for a tick.
				for (int lateEvery : new int[] { 3, 7 }) {
					Pace late = run(rate, driven, ticks, lateEvery, 0);
					if (late.stalls() > 0 || late.slowest() < 0.55 || late.fastest() > 1.35) {
						return "A late pose upset the playback at rate " + rate + (driven ? " (driven): " : " (watched): ")
								+ late;
					}
				}
				// The driver's boat stays within one pose interval of the server's: that is all a hand-back has to cover.
				double reach = TimeFlowPlayback.poseInterval(rate) * Math.ceil(Math.max(1.0, rate));
				if (driven && even.finalGap() > reach + 1.0E-6) {
					return "The driven boat trails the server by " + even.finalGap() + " steps at rate " + rate;
				}
			}
		}
		String fault = handBackFault();
		if (fault == null) {
			fault = entryFault();
		}
		return fault != null ? fault : entryLeadFault();
	}

	/**
	 * Null when the boat its driver's client plays back is handed back without a leap: it covers what its playback
	 * had left in even parts, is at the pose the server stopped at within three ticks, and moves itself from there one
	 * unit a tick. Else what went wrong. As BoatTimeFlowPlaybackMixin does it, at every phase of the pose stream.
	 */
	public static String handBackFault() {
		for (float rate : new float[] { 1.0F / 40.0F, 0.125F, 0.25F, 0.5F, 2.0F, 4.0F, 8.0F }) {
			int interval = TimeFlowPlayback.poseInterval(rate);
			for (int at = 4 * interval + 8; at < 6 * interval + 10; at++) {
				double server = 0.0;
				double client = 0.0;
				double target = 0.0;
				double steady = 0.0;
				int left = 0;
				for (int tick = 0; tick < at; tick++) {
					int moved = stepsAt(tick, rate);
					if (moved > 0) {
						server += moved;
						target = server;
						left = TimeFlowPlayback.lerpSteps(rate, true);
					}
					double before = client;
					if (left > 0) {
						client += (target - client) / left;
						left--;
					}
					if (tick >= at / 2) {
						steady = Math.max(steady, client - before);
					}
				}
				left = TimeFlowPlayback.handBackSteps(left);
				double widest = 0.0;
				int ownFrom = -1;
				for (int tick = 0; tick < 6; tick++) {
					double before = client;
					if (ownFrom < 0 && left <= 0) {
						client = server;
						ownFrom = tick;
					}
					if (ownFrom >= 0) {
						client += 1.0;
					}
					else {
						client += (server - client) / left;
						left--;
					}
					widest = Math.max(widest, client - before);
				}
				if (widest > Math.max(steady, 1.0) + 1.0E-6) {
					return "Handed back at rate " + rate + ", the driver's boat leapt " + widest + " in a tick: its playback moved "
							+ steady + " at most and its own motion 1";
				}
				if (ownFrom < 0 || ownFrom > 3) {
					return "Handed back at rate " + rate + ", the driver's boat did not move itself within three ticks";
				}
			}
		}
		return null;
	}

	/**
	 * Null when the boat a slow field takes over from its driver's client keeps moving until its first pose comes and
	 * after it, never back and never faster than it moved itself. Else what went wrong. One unit a tick before the
	 * field; as ClientVehicleTimeFlow starts it, at every phase of the pose stream.
	 */
	public static String entryFault() {
		for (float rate : new float[] { 1.0F / 16.0F, 0.125F, 0.2F, 0.25F, 0.3F, 0.5F, 0.7F }) {
			int interval = TimeFlowPlayback.poseInterval(rate);
			for (int at = 100; at < 100 + interval; at++) {
				double server = 0.0;
				double client = 0.0;
				double target = 1.0;
				int left = TimeFlowPlayback.entrySteps(rate);
				for (int tick = at; tick < at + 4 * interval; tick++) {
					if (stepsAt(tick, rate) > 0) {
						server += 1.0;
						target = server;
						left = TimeFlowPlayback.lerpSteps(rate, true);
					}
					double before = client;
					if (left > 0) {
						client += (target - client) / left;
						left--;
					}
					double move = client - before;
					if (move <= 1.0E-9) {
						return "Taken over at rate " + rate + ", the driver's boat stood still or went back, tick " + (tick - at);
					}
					if (move > 1.0 + 1.0E-9) {
						return "Taken over at rate " + rate + ", the driver's boat sped up to " + move;
					}
				}
			}
		}
		return null;
	}
}
