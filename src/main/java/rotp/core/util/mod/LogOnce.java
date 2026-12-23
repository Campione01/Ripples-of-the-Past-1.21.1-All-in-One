package rotp.core.util.mod;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.event.Level;

/**
 * One log line for a fault that can come again every tick or frame: the first time its cause is met, then never again
 * until {@link #forget}. Safe on every thread and on both sides.
 * <p>
 * The cause says what is broken: an entity type, a block type, a class, a file, a setting. Never an entity, a position or
 * a player: those are new each time, so each would write its line again. Null when the text alone names the fault.
 * An exception goes last in the arguments, without a placeholder of its own, and is written with its stack trace.
 */
public final class LogOnce {
	/** A cause that is new each time must neither fill the log nor the memory. */
	static final int MAX_CAUSES = 1000;

	private record Line(String logger, Level level, String text, @Nullable Object cause) {}

	private static final Set<Line> WRITTEN = ConcurrentHashMap.newKeySet();

	private LogOnce() {}

	/** For what a player or admin cannot act on and nobody misses in play. True when the line was written now. */
	public static boolean debug(Logger logger, @Nullable Object cause, String text, Object... args) {
		return write(logger, Level.DEBUG, cause, text, args);
	}

	/** For something left out or replaced by a default. True when the line was written now. */
	public static boolean warn(Logger logger, @Nullable Object cause, String text, Object... args) {
		return write(logger, Level.WARN, cause, text, args);
	}

	/** For something lost for good. True when the line was written now. */
	public static boolean error(Logger logger, @Nullable Object cause, String text, Object... args) {
		return write(logger, Level.ERROR, cause, text, args);
	}

	/** Everything this logger wrote may be written once more: after a reload of what its causes come from. */
	public static void forget(Logger logger) {
		WRITTEN.removeIf(line -> line.logger().equals(logger.getName()));
	}

	private static boolean write(Logger logger, Level level, @Nullable Object cause, String text, Object[] args) {
		if (!logger.isEnabledForLevel(level)) {
			return false;
		}
		Line line = new Line(logger.getName(), level, text, cause);
		if (WRITTEN.contains(line)) {
			return false;
		}
		if (WRITTEN.size() >= MAX_CAUSES) {
			// one more line, so that the silence after it is explained
			line = new Line(logger.getName(), Level.WARN, "", null);
			if (WRITTEN.add(line)) {
				logger.warn("{} different faults are logged already; further new ones of this kind are not", MAX_CAUSES);
			}
			return false;
		}
		if (!WRITTEN.add(line)) {
			return false;
		}
		switch (level) {
			case ERROR -> logger.error(text, args);
			case WARN -> logger.warn(text, args);
			default -> logger.debug(text, args);
		}
		return true;
	}
}
