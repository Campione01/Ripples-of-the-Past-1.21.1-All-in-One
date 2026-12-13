package rotp.core.api.overwrite;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Fresh commit authority. The host assigns the ID, clock and binding after rechecking the plan.
 * An absent deadline lasts until undo or native completion. Group members may end earlier.
 */
public record ApplyContext(WriteRequest request, UUID recordId, long gameTime, OptionalLong expiresAt,
		Optional<UUID> realmSession) {
	public ApplyContext {
		Objects.requireNonNull(request);
		Objects.requireNonNull(recordId);
		Objects.requireNonNull(expiresAt);
		Objects.requireNonNull(realmSession);
	}
}
