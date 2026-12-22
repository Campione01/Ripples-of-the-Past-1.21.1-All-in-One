package rotp.core.util.mod;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A fault met again and again is one line with its cause's stack trace, another cause is another line. */
public final class LogOnceSmokeTest {
	private static final Logger ONE = LoggerFactory.getLogger("rotp.test.log_once.one");
	private static final Logger TWO = LoggerFactory.getLogger("rotp.test.log_once.two");
	private static final List<LogEvent> LINES = Collections.synchronizedList(new ArrayList<>());

	private LogOnceSmokeTest() {}

	public static void main(String[] args) throws InterruptedException {
		capture();
		RuntimeException fault = new IllegalStateException("broken hinge");
		check(LogOnce.warn(ONE, "door", "The {} does not open", "door", fault), "the first fault says that it wrote its line");
		for (int i = 0; i < 100; i++) {
			check(!LogOnce.warn(ONE, "door", "The {} does not open", "door", new IllegalStateException()), "a repeat writes nothing");
		}
		LogEvent line = only("The door does not open");
		check(line.getLevel() == Level.WARN && line.getThrown() == fault, "the line keeps its level and the exception");

		check(LogOnce.warn(ONE, "window", "The {} does not open", "window"), "another cause is another line");
		check(LogOnce.error(ONE, "door", "The {} is lost", "door"), "another text for the same cause is another line");
		check(LogOnce.warn(TWO, "door", "The {} does not open", "door"), "another logger is another line");
		check(LogOnce.warn(ONE, null, "The house is dark") && !LogOnce.warn(ONE, null, "The house is dark"), "no cause: once for the text");
		check(only("The door is lost").getLevel() == Level.ERROR, "an error is written as an error");

		LogOnce.forget(ONE);
		check(LogOnce.warn(ONE, "door", "The {} does not open", "door"), "after a reload the fault may be written again");
		check(!LogOnce.warn(TWO, "door", "The {} does not open", "door"), "another logger's lines are not forgotten with it");

		inParallel();
		tooManyCauses();
		System.out.println("Log once smoke test passed");
	}

	private static void inParallel() throws InterruptedException {
		LINES.clear();
		CountDownLatch start = new CountDownLatch(1);
		List<Thread> threads = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			Thread thread = new Thread(() -> {
				try {
					start.await();
				}
				catch (InterruptedException stopped) {
					Thread.currentThread().interrupt();
				}
				LogOnce.warn(ONE, "stairs", "The stairs creak");
			});
			threads.add(thread);
			thread.start();
		}
		start.countDown();
		for (Thread thread : threads) {
			thread.join();
		}
		only("The stairs creak");
	}

	private static void tooManyCauses() {
		LINES.clear();
		LogOnce.forget(ONE);
		LogOnce.forget(TWO);
		int written = 0;
		for (int i = 0; i < LogOnce.MAX_CAUSES + 50; i++) {
			written += LogOnce.warn(ONE, i, "Brick {} is loose", i) ? 1 : 0;
		}
		check(written == LogOnce.MAX_CAUSES && LINES.size() == LogOnce.MAX_CAUSES + 1,
				"at the limit one more line explains the silence: " + written + " written, " + LINES.size() + " lines");
		check(LINES.getLast().getMessage().getFormattedMessage().contains("are logged already"), "the last line is that explanation");
		LogOnce.forget(ONE);
		check(LogOnce.warn(ONE, 1, "Brick {} is loose", 1), "a reload makes room again");
	}

	private static LogEvent only(String text) {
		List<LogEvent> found = LINES.stream().filter(line -> line.getMessage().getFormattedMessage().equals(text)).toList();
		check(found.size() == 1, "\"" + text + "\" was written " + found.size() + " times");
		return found.getFirst();
	}

	private static void capture() {
		AbstractAppender appender = new AbstractAppender("log-once-capture", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				if (event.getLoggerName().startsWith("rotp.test.log_once.")) {
					LINES.add(event.toImmutable());
				}
			}
		};
		appender.start();
		LoggerContext context = (LoggerContext) LogManager.getContext(false);
		context.getConfiguration().getRootLogger().addAppender(appender, Level.ALL, null);
		context.updateLoggers();
		ONE.error("capture probe");
		check(LINES.size() == 1, "the test cannot see the log, so it could not tell a line from silence");
		LINES.clear();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
