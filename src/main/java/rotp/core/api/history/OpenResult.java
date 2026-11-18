package rotp.core.api.history;

import java.util.Objects;

import javax.annotation.Nullable;

/**
 * The answer to an open request: a session, or the reason there is none.
 */
public record OpenResult<S extends HistorySession>(@Nullable S session, HistoryRefusal refusal) {

	public OpenResult {
		Objects.requireNonNull(refusal, "refusal");
		if ((session == null) == (refusal == HistoryRefusal.NONE)) {
			throw new IllegalArgumentException("an open result holds either a session or a refusal");
		}
	}

	public static <S extends HistorySession> OpenResult<S> opened(S session) {
		return new OpenResult<>(Objects.requireNonNull(session, "session"), HistoryRefusal.NONE);
	}

	public static <S extends HistorySession> OpenResult<S> refused(HistoryRefusal refusal) {
		return new OpenResult<>(null, refusal);
	}

	public boolean opened() {
		return session != null;
	}
}
