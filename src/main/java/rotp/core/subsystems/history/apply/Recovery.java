package rotp.core.subsystems.history.apply;

import javax.annotation.Nullable;

/** One broken inverse must not prevent the remaining independent inverses from running, whatever it broke with. */
public final class Recovery {
	/** The first failure with all others in it, or null. An {@link Error} goes before any exception. */
	@Nullable private Throwable failure;

	public void attempt(Runnable inverse) {
		try {
			inverse.run();
		}
		catch (RuntimeException | Error next) {
			if (failure == null) {
				failure = next;
			}
			else if (next instanceof Error && !(failure instanceof Error)) {
				next.addSuppressed(failure);
				failure = next;
			}
			else if (failure != next) {
				failure.addSuppressed(next);
			}
		}
	}

	@Nullable
	public Throwable failure() {
		return failure;
	}

	public void throwIfFailed() {
		if (failure instanceof Error error) {
			throw error;
		}
		if (failure != null) {
			throw (RuntimeException) failure;
		}
	}
}
