package rotp.core.api.time;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * H1-D22 (TFC-22): the thought trigger of a time-flow field. A player is still after ten ticks without moving, and moving
 * after two ticks of it; moving is a displacement or a movement input, so one who holds forward against a wall is not still,
 * whether they stopped before or walked up to it. Made in Heaven and The World Over Heaven's fields share this trigger.
 * The source is read from {@code rotp.thought.root} (the project directory by default), so that a mutant copy can be checked.
 */
public final class ThoughtTriggerSmokeTest {
	private static final Path ROOT = Path.of(System.getProperty("rotp.thought.root", "."));
	private static final double STILL = 0.0;
	private static final double WALK = 0.2 * 0.2;

	private ThoughtTriggerSmokeTest() {}

	public static void main(String[] args) throws IOException {
		standingStillTakesTenTicks();
		pushingAgainstAWallAfterStandingIsNotStill();
		walkingUpToTheWallIsNotStillEither();
		releasingTheKeyTakesHalfASecond();
		movingTakesTwoTicksAndOneTickDoesNotCount();
		theTriggerFeedsItsInputToTheTracker();
		System.out.println("ThoughtTriggerSmokeTest passed");
	}

	private static TimeFlowFields.StillTracker stillAfterStanding() {
		TimeFlowFields.StillTracker tracker = new TimeFlowFields.StillTracker();
		for (int tick = 0; tick < 10; tick++) {
			tracker.update(STILL, false);
		}
		check(tracker.still(), "ten quiet ticks make a player still");
		return tracker;
	}

	private static void standingStillTakesTenTicks() {
		TimeFlowFields.StillTracker tracker = new TimeFlowFields.StillTracker();
		for (int tick = 0; tick < 9; tick++) {
			tracker.update(STILL, false);
		}
		check(!tracker.still(), "nine quiet ticks are not enough");
		tracker.update(STILL, false);
		check(tracker.still(), "the tenth is");
	}

	private static void pushingAgainstAWallAfterStandingIsNotStill() {
		TimeFlowFields.StillTracker tracker = stillAfterStanding();
		// the position does not change, the forward key is down
		tracker.update(STILL, true);
		check(tracker.still(), "one tick of input does not end it");
		tracker.update(STILL, true);
		check(!tracker.still(), "two ticks of input against a wall end stillness, as two ticks of walking would");
		for (int tick = 0; tick < 80; tick++) {
			tracker.update(STILL, true);
			check(!tracker.still(), "held input keeps a player not still: tick " + tick);
		}
	}

	private static void walkingUpToTheWallIsNotStillEither() {
		TimeFlowFields.StillTracker tracker = stillAfterStanding();
		tracker.update(WALK, true);
		tracker.update(WALK, true);
		check(!tracker.still(), "walking ends stillness");
		for (int tick = 0; tick < 80; tick++) {
			tracker.update(STILL, true);
			check(!tracker.still(), "then pressing the wall keeps it ended: tick " + tick);
		}
		TimeFlowFields.StillTracker slid = stillAfterStanding();
		slid.update(WALK, false);
		slid.update(WALK, false);
		check(!slid.still(), "being moved with no input ends stillness too");
	}

	private static void releasingTheKeyTakesHalfASecond() {
		TimeFlowFields.StillTracker tracker = stillAfterStanding();
		tracker.update(STILL, true);
		tracker.update(STILL, true);
		for (int tick = 0; tick < 9; tick++) {
			tracker.update(STILL, false);
			check(!tracker.still(), "nine ticks after the release the player is still moving: " + tick);
		}
		tracker.update(STILL, false);
		check(tracker.still(), "ten ticks after the release the player is still");
		TimeFlowFields.StillTracker entering = new TimeFlowFields.StillTracker();
		for (int tick = 0; tick < 100; tick++) {
			entering.update(STILL, tick % 2 == 0);
		}
		check(!entering.still(), "a player who presses a key every other tick never becomes still");
	}

	private static void movingTakesTwoTicksAndOneTickDoesNotCount() {
		TimeFlowFields.StillTracker tracker = stillAfterStanding();
		tracker.update(WALK, false);
		tracker.update(STILL, false);
		tracker.update(WALK, false);
		check(tracker.still(), "moving ticks that are not in a row do not end stillness");
	}

	private static void theTriggerFeedsItsInputToTheTracker() throws IOException {
		String source = Files.readString(ROOT.resolve("src/main/java/rotp/core/api/time/TimeFlowFields.java"));
		check(source.contains("tracker.update(distance, moving);"), "a trigger gives its tracker the displacement and the input");
		check(source.contains("boolean moving = input.left != 0.0F || input.forward != 0.0F || input.jumping"),
				"the movement input is the one the client reports");
		check(source.contains("boolean moved = distanceSquared > STOP_DISTANCE_SQUARED || movingInput;"), "input counts as moving while still");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
