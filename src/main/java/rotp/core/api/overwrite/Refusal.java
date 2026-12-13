package rotp.core.api.overwrite;

import java.util.Objects;
import java.util.Optional;

/** Shared reasons for planning or committing a write. Detail is safe for the intended viewer. */
public record Refusal(Code code, Optional<OperationSchema.Label> detail)
		implements WritePlan, OverwriteProvider.ApplyResult {
	public enum Code {
		WRONG_TARGET, DISABLED, PVP_OFF, PROTECTED, IMMUNE, TARGET_LOST, NO_PERMISSION, LIMIT_REACHED,
		OUT_OF_REACH, OFFLINE, ALREADY_EXISTS, SPECIAL, NOT_OWNED, TOO_RARE, PART_REQUIRED,
		TIER_REQUIRED, COMPLETE_REQUIRED, POSITION_UNSAFE, INSUFFICIENT_RESOURCE, CONFLICT
	}

	public Refusal {
		Objects.requireNonNull(code);
		Objects.requireNonNull(detail);
	}

	public Refusal(Code code) {
		this(code, Optional.empty());
	}
}
