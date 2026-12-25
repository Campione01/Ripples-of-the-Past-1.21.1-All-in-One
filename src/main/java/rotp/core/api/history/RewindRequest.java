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
 * @param rewinder   who rewinds, for the {@link rotp.core.api.time.event.RewindAppliedEvent} of each level and, with the
 *                   session's source, for the rules of {@link rotp.core.api.time.TimeImmunities}
 * @param respectsTimeImmunities whether to also leave out entities and blocks exempt at the selected mark
 * @param returnForm how those who go back come back; null for just as they were at the mark
 */
public record RewindRequest(Set<UUID> untouched, @Nullable UUID rewinder, boolean respectsTimeImmunities,
		@Nullable ReturnForm returnForm) {

	public static final RewindRequest EVERYTHING = new RewindRequest(Set.of(), null);

	public RewindRequest {
		untouched = Set.copyOf(Objects.requireNonNull(untouched, "untouched"));
	}

	public RewindRequest(Set<UUID> untouched, @Nullable UUID rewinder, boolean respectsTimeImmunities) {
		this(untouched, rewinder, respectsTimeImmunities, null);
	}

	public RewindRequest(Set<UUID> untouched, @Nullable UUID rewinder) {
		this(untouched, rewinder, false);
	}

	public static RewindRequest by(@Nullable UUID rewinder) {
		return new RewindRequest(Set.of(), rewinder);
	}

	/**
	 * Honor {@link rotp.core.api.time.TimeImmunities} for the actual mark chosen by the session, using each level's
	 * saved game time. The effective request sent to listeners includes the exempt entity UUIDs.
	 */
	public RewindRequest respectingTimeImmunities() {
		return respectsTimeImmunities ? this : new RewindRequest(untouched, rewinder, true, returnForm);
	}

	/** The same request, with the caller's word on how each of those who go back comes back. */
	public RewindRequest returningAs(ReturnForm form) {
		return new RewindRequest(untouched, rewinder, respectsTimeImmunities, Objects.requireNonNull(form, "form"));
	}

	public RewindRequest leaving(UUID... uuids) {
		Set<UUID> left = new LinkedHashSet<>(untouched);
		for (UUID uuid : uuids) {
			left.add(Objects.requireNonNull(uuid, "uuid"));
		}
		return new RewindRequest(left, rewinder, respectsTimeImmunities, returnForm);
	}
}
