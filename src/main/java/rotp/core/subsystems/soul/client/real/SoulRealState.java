package rotp.core.subsystems.soul.client.real;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.annotation.Nullable;

/**
 * Whether the realistic soul clouds may be drawn. The first failure of anything they need (a program that does not
 * compile or link, the noise, a target, a GL error in their pass, frames drawn without them) sends every soul back to its
 * pixel look until the next resource reload: it is logged as one line, the GL objects go, and later failures before the
 * reload are not logged again. No GL and no Minecraft class here, for the tests.
 */
public final class SoulRealState {
	/** Frames in a row with souls handed to the pass and the level drawn, but the pass not run, before it fails. */
	public static final int LOST_LIMIT = 2;
	private static final int MAX_DETAIL = 300;
	private boolean failed;
	private int failures;
	private int lost;

	/** Nothing has failed since the last reload. */
	public boolean usable() {
		return !failed;
	}

	/** Failures since the last reload, the logged one included. */
	public int failures() {
		return failures;
	}

	/**
	 * Runs {@code step} unless something has failed since the last reload. A throw is this state's failure (see
	 * {@link #fail}); true when the step ran through.
	 */
	public boolean attempt(String what, Runnable step, Consumer<String> log, Runnable release) {
		if (failed) {
			return false;
		}
		try {
			step.run();
			return true;
		}
		catch (RuntimeException | LinkageError failure) {
			fail(what, failure, log, release);
			return false;
		}
	}

	/**
	 * A failure of {@code what}: its line goes to {@code log} if it is the first since the last reload, and
	 * {@code release} runs (a throw of its own is dropped: the objects then go with the context).
	 */
	public void fail(String what, @Nullable Throwable cause, Consumer<String> log, Runnable release) {
		failures++;
		boolean first = !failed;
		failed = true;
		lost = 0;
		if (first) {
			log.accept(line(what, cause));
		}
		try {
			release.run();
		}
		catch (RuntimeException | LinkageError ignored) {
			// nothing more to do: the next reload starts from nothing
		}
	}

	/**
	 * The end of a frame: souls were handed to the pass ({@code claimed}, so their pixel look was not drawn), the level
	 * was drawn, the pass ran ({@code why} not, when known). {@link #LOST_LIMIT} frames in a row of the first two without
	 * the third fail the clouds.
	 */
	public void settle(boolean claimed, boolean levelDrawn, boolean drawn, @Nullable String why, Consumer<String> log,
			Runnable release) {
		if (failed || !claimed || drawn) {
			lost = 0;
			return;
		}
		if (levelDrawn && ++lost >= LOST_LIMIT) {
			fail("drawing the clouds", new IllegalStateException(LOST_LIMIT + " frames in a row went without them"
					+ (why != null ? ": " + why : "")), log, release);
		}
	}

	/** A resource reload: the clouds are tried again. */
	public void reset() {
		failed = false;
		failures = 0;
		lost = 0;
	}

	/** The one line logged for a failure: what failed, the first line of why, and what the player sees instead. */
	public static String line(String what, @Nullable Throwable cause) {
		String detail = cause == null ? "" : firstLine(describe(cause));
		return "Realistic soul clouds: " + what + " failed" + (detail.isEmpty() ? "" : " (" + detail + ")")
				+ "; every soul takes the pixel look until the resources reload.";
	}

	/**
	 * Every program by name, made all or none: when one fails the ones made are deleted and the failure is thrown.
	 */
	public static <P> Map<String, P> allOrNone(List<String> names, Function<String, P> make, Consumer<P> delete) {
		Map<String, P> made = new LinkedHashMap<>();
		try {
			for (String name : names) {
				made.put(name, make.apply(name));
			}
		}
		catch (RuntimeException | LinkageError failure) {
			for (P p : made.values()) {
				try {
					delete.accept(p);
				}
				catch (RuntimeException | LinkageError ignored) {
					// the first failure is the one reported
				}
			}
			throw failure;
		}
		return made;
	}

	private static String describe(Throwable cause) {
		String message = cause.getMessage();
		if (message == null || message.isBlank()) {
			return cause.getClass().getSimpleName();
		}
		return cause instanceof IllegalStateException ? message : cause.getClass().getSimpleName() + ": " + message;
	}

	static String firstLine(String text) {
		String t = text.strip();
		int end = t.indexOf('\n');
		String first = (end >= 0 ? t.substring(0, end) : t).strip();
		// a driver's log often names the file on the first line and the error on the next
		if (end >= 0 && first.endsWith(":")) {
			String rest = t.substring(end + 1).strip();
			int next = rest.indexOf('\n');
			first = first + " " + (next >= 0 ? rest.substring(0, next) : rest).strip();
		}
		return first.length() > MAX_DETAIL ? first.substring(0, MAX_DETAIL) + "..." : first;
	}
}
