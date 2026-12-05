package rotp.core.client.ui.screen.follower;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * R773 FUI-8: when a roster row's tooltip is due. The count follows the follower's id, not the row's object: a pick rebuilds
 * the list, and the server's next answer replaces its rows, so the same follower under the pointer is a new row each time and
 * its count began again, showing the tooltip it had hidden for the click (now saying "picked") about half a second after it.
 * A click holds the tooltip back until the pointer is on another follower.
 */
public final class RowHoverClock {
	private static final long HELD = Long.MAX_VALUE;

	@Nullable private UUID id;
	private long since;

	/** The click on the follower under the pointer (the one before the click rebuilt the list), or on none. */
	public void clicked(@Nullable UUID underPointer) {
		id = underPointer;
		since = HELD;
	}

	/** Whether the tooltip of the follower under the pointer (null for none) is due after {@code delayMillis} at rest. */
	public boolean due(@Nullable UUID underPointer, long now, long delayMillis) {
		if (!Objects.equals(underPointer, id)) {
			id = underPointer;
			since = now;
		}
		return underPointer != null && since != HELD && now - since >= delayMillis;
	}
}
