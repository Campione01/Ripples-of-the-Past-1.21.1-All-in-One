package rotp.core.client.ui.screen.follower;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * Tracks a roster row's tooltip by the UUID of the entity under the pointer across list rebuilds.
 * A click hides its tooltip until the pointer leaves that entity's row.
 */
public final class RowHoverClock {
	private static final long HELD = Long.MAX_VALUE;

	@Nullable private UUID id;
	private long since;

	/** Records the entity under the pointer before the click can rebuild the list. */
	public void clicked(@Nullable UUID underPointer) {
		id = underPointer;
		since = HELD;
	}

	/** Whether the row under the pointer has been hovered for {@code delayMillis} without a click. */
	public boolean due(@Nullable UUID underPointer, long now, long delayMillis) {
		if (!Objects.equals(underPointer, id)) {
			id = underPointer;
			since = now;
		}
		return underPointer != null && since != HELD && now - since >= delayMillis;
	}
}
