package rotp.core.mechanics.standarrow.client;

import java.util.OptionalInt;

import rotp.core.mechanics.standarrow.ArrowStandCount;

/** The client's half of the number in an Arrow's tooltip: when it asks, and what it shows until it is told. */
public final class ClientArrowStandCountSmokeTest {
	private static int questions;

	private ClientArrowStandCountSmokeTest() {}

	public static void run() {
		long second = ArrowStandCount.SECONDS_BETWEEN_ANSWERS * 1000L;
		ClientArrowStandCount.forget();
		questions = 0;
		try {
			look(-5L, OptionalInt.empty(), 1, "the first look asks and has no number");
			look(second - 6L, OptionalInt.empty(), 1, "a tooltip that stays asks once a second");
			ClientArrowStandCount.onAnswer(0);
			look(second - 6L, OptionalInt.of(0), 1, "nothing left to awaken is a number too");
			look(second - 5L, OptionalInt.of(0), 2, "after a second it asks again and shows the last number meanwhile");
			ClientArrowStandCount.onAnswer(74);
			look(second, OptionalInt.of(74), 2, "the newest number shows at once");
			ClientArrowStandCount.forget();
			look(second, OptionalInt.empty(), 3, "another server's number is not shown, and it is asked at once");
		}
		finally {
			ClientArrowStandCount.forget();
		}
	}

	private static void look(long nowMillis, OptionalInt shown, int asked, String what) {
		OptionalInt number = ClientArrowStandCount.look(nowMillis, () -> questions++);
		if (!number.equals(shown) || questions != asked) {
			throw new AssertionError(what + ": shown " + number + ", asked " + questions + " times");
		}
	}
}
