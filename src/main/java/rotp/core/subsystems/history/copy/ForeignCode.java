package rotp.core.subsystems.history.copy;

import java.util.concurrent.Callable;
import java.util.function.Consumer;

import javax.annotation.Nullable;

/**
 * Calls into other mods while a copy is taken or put back. Whatever a broken mod throws is handed to the caller, who
 * says once which type it was; only what stops the whole game (no memory, a stopped thread) goes through.
 */
public final class ForeignCode {
	private ForeignCode() {}

	/** @return what the work gave; null if it failed or gave nothing */
	@Nullable
	public static <T> T get(Callable<T> work, Consumer<Throwable> failed) {
		try {
			return work.call();
		}
		catch (Exception | LinkageError | StackOverflowError | AssertionError failure) {
			failed.accept(failure);
			return null;
		}
	}

	/** @return whether the work ran to its end */
	public static boolean run(Runnable work, Consumer<Throwable> failed) {
		try {
			work.run();
			return true;
		}
		catch (Exception | LinkageError | StackOverflowError | AssertionError failure) {
			failed.accept(failure);
			return false;
		}
	}
}
