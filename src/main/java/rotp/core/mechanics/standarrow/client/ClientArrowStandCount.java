package rotp.core.mechanics.standarrow.client;

import java.util.OptionalInt;

import rotp.core.mechanics.standarrow.ArrowStandCount;

/** What this client was last told of how many Stands an Arrow could give its player. Client thread only. */
public final class ClientArrowStandCount {
	private static final long MILLIS_BETWEEN_QUESTIONS = ArrowStandCount.SECONDS_BETWEEN_ANSWERS * 1000L;

	private static OptionalInt known = OptionalInt.empty();
	private static boolean hasAsked;
	private static long lastAskedMillis;

	private ClientArrowStandCount() {}

	/**
	 * For whoever shows the number now: empty until the server's first answer.
	 *
	 * @param nowMillis a clock that only goes forward
	 * @param question sends the question; run at most once in {@link ArrowStandCount#SECONDS_BETWEEN_ANSWERS}
	 */
	public static OptionalInt look(long nowMillis, Runnable question) {
		if (!hasAsked || nowMillis - lastAskedMillis >= MILLIS_BETWEEN_QUESTIONS) {
			hasAsked = true;
			lastAskedMillis = nowMillis;
			question.run();
		}
		return known;
	}

	public static void onAnswer(int count) {
		known = OptionalInt.of(count);
	}

	/** The next server has a number of its own. */
	public static void forget() {
		known = OptionalInt.empty();
		hasAsked = false;
	}
}
