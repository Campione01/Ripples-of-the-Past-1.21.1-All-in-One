package rotp.core.client.sound.barrage;

import java.util.ArrayList;
import java.util.List;

/**
 * A looping barrage's queue of samples not yet played (StandCrySoundHandler.refillQueue): kept while the resolved normal
 * event stays the same object, refilled once it is used up, and replaced at once when the normal event resolves to
 * another object (a provider switched the Stand's skin, or a resource reload rebuilt the sound events).
 */
public final class StandCryQueueSmokeTest {

	private StandCryQueueSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		Object oldSkinEvent = new Object();
		Object newSkinEvent = new Object();
		List<String> queue = new ArrayList<>();

		Object source = StandCrySoundHandler.refillQueue(queue, null, oldSkinEvent, List.of("old_1", "old_2", "old_3"));
		check(source == oldSkinEvent && queue.equals(List.of("old_1", "old_2", "old_3")), "the first sample did not fill the queue");
		queue.remove("old_2");

		source = StandCrySoundHandler.refillQueue(queue, source, oldSkinEvent, List.of("old_1", "old_2", "old_3"));
		check(queue.equals(List.of("old_1", "old_3")), "the same normal event refilled a queue that still had samples");

		source = StandCrySoundHandler.refillQueue(queue, source, newSkinEvent, List.of("new_1", "new_2"));
		check(source == newSkinEvent && queue.equals(List.of("new_1", "new_2")),
				"a new normal event kept the previous skin's samples: " + queue);

		queue.clear();
		source = StandCrySoundHandler.refillQueue(queue, source, newSkinEvent, List.of("new_1", "new_2"));
		check(queue.equals(List.of("new_1", "new_2")), "a used-up queue was not refilled");

		source = StandCrySoundHandler.refillQueue(queue, source, null, List.of());
		check(source == null && queue.isEmpty(), "an unresolvable normal event kept old samples");
		System.out.println("Stand cry queue smoke test passed");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
