package rotp.core.api.history;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * What one whole-world rewind is asked to do.
 *
 * @param untouched  players and entities, by UUID, the rewind leaves exactly as they are: not moved, not restored, not
 *                   removed. The core gives this no meaning of its own; the add-on that rewinds decides who is in it.
 * @param rewinder   who rewinds, for the {@link rotp.core.api.time.event.RewindAppliedEvent} of each level
 */
public record RewindRequest(Set<UUID> untouched, @Nullable UUID rewinder) {

	public static final RewindRequest EVERYTHING = new RewindRequest(Set.of(), null);

	public RewindRequest {
		untouched = Set.copyOf(Objects.requireNonNull(untouched, "untouched"));
	}

	public static RewindRequest by(@Nullable UUID rewinder) {
		return new RewindRequest(Set.of(), rewinder);
	}

	public RewindRequest leaving(UUID... uuids) {
		Set<UUID> left = new LinkedHashSet<>(untouched);
		for (UUID uuid : uuids) {
			left.add(Objects.requireNonNull(uuid, "uuid"));
		}
		return new RewindRequest(left, rewinder);
	}
}
