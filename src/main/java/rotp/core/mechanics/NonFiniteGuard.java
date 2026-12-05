package rotp.core.mechanics;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

/**
 * Keeps amounts that are no number (NaN, an infinity) out of health. The game's own clamps let NaN through
 * ({@code Mth.clamp}, {@code Math.min}), and a creature whose health is NaN neither lives nor dies: no blow, no
 * {@code /kill} and no relog ends it. An amount that is not finite is refused where it would be taken (a blow, a change
 * to a blow being taken, a heal, {@code setHealth}, absorption), and whatever the amount was before stands.
 */
public final class NonFiniteGuard {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final int MAX_SOURCES = 256;
	private static final StackWalker WALKER = StackWalker.getInstance();
	private static final Set<String> SOURCES = ConcurrentHashMap.newKeySet();
	private static final AtomicLong REFUSED = new AtomicLong();

	private NonFiniteGuard() {}

	/**
	 * @param what what the amount was meant for, for the log
	 * @return whether the amount is refused; each place in code that hands one over is logged once, with its stack
	 */
	public static boolean refuses(String what, float amount) {
		if (Float.isFinite(amount)) {
			return false;
		}
		REFUSED.incrementAndGet();
		String source = WALKER.walk(frames -> frames
				.filter(frame -> !plumbing(frame.getClassName()))
				.findFirst()
				.map(frame -> frame.getClassName() + '#' + frame.getMethodName() + ':' + frame.getLineNumber())
				.orElse("unknown"));
		if (SOURCES.size() < MAX_SOURCES && SOURCES.add(what + '@' + source)) {
			LOGGER.warn("Refused {} as {}: handed over by {}. This source is logged once.", amount, what, source,
					new IllegalArgumentException(what + " is not finite: " + amount));
		}
		return true;
	}

	/** Saved data that is repaired as it is read: logged each time, with whose it is. */
	public static void repaired(String what, Object owner, float saved, float used) {
		REFUSED.incrementAndGet();
		LOGGER.warn("Saved {} of {} was {}; read as {}", what, owner, saved, used);
	}

	/** How many amounts were refused or repaired since the game started. */
	public static long refused() {
		return REFUSED.get();
	}

	/** How many places in code were logged for it. */
	public static int loggedSources() {
		return SOURCES.size();
	}

	// the guard itself, and the game's and the loader's own frames between it and whoever computed the amount
	private static boolean plumbing(String className) {
		return className.equals(NonFiniteGuard.class.getName()) || className.startsWith("net.minecraft.")
				|| className.startsWith("net.neoforged.") || className.startsWith("com.mojang.")
				|| className.startsWith("java.") || className.startsWith("jdk.");
	}
}
