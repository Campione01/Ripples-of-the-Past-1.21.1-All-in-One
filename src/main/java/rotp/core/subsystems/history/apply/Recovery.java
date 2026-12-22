package rotp.core.subsystems.history.apply;

import javax.annotation.Nullable;

/** One broken inverse must not prevent the remaining independent inverses from running. */
public final class Recovery {
	@Nullable private RuntimeException first;

	public void attempt(Runnable inverse) {
		try {
			inverse.run();
		}
		catch (RuntimeException failure) {
			if (first == null) {
				first = failure;
			}
			else if (first != failure) {
				first.addSuppressed(failure);
			}
		}
	}

	public void throwIfFailed() {
		if (first != null) {
			throw first;
		}
	}
}
