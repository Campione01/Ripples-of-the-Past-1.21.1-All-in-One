package rotp.core.api.fate;

import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * How a ledger is brought about after the rewind to its landing.
 *
 * @param rememberedBy     the players who remember the span: each is shown the phantom of a fated death or large
 *                         injury near him shortly before it comes due
 * @param exempt           subjects none of whose nodes come due (a King Crimson eraser at the rewind)
 * @param phantomLeadTicks how long before a node its phantom appears; 0 for none
 * @param tail             the ledger of the loop before: its nodes after this ledger's length are spliced on, so that
 *                         what was fated later in an earlier loop stays fated
 */
public record ApplyRequest(Set<UUID> rememberedBy, Set<UUID> exempt, int phantomLeadTicks, @Nullable Ledger tail) {

	public static final int DEFAULT_PHANTOM_LEAD_TICKS = 60;

	public ApplyRequest {
		rememberedBy = Set.copyOf(rememberedBy);
		exempt = Set.copyOf(exempt);
		if (phantomLeadTicks < 0) {
			throw new IllegalArgumentException("a phantom leads its node or is not shown: " + phantomLeadTicks);
		}
	}

	/** Nobody remembers, nobody is exempt, nothing is spliced on. */
	public static ApplyRequest plain() {
		return new ApplyRequest(Set.of(), Set.of(), 0, null);
	}

	public ApplyRequest rememberedBy(UUID... players) {
		return new ApplyRequest(Set.of(players), exempt, phantomLeadTicks == 0 ? DEFAULT_PHANTOM_LEAD_TICKS : phantomLeadTicks,
				tail);
	}

	public ApplyRequest exempting(UUID... subjects) {
		return new ApplyRequest(rememberedBy, Set.of(subjects), phantomLeadTicks, tail);
	}

	public ApplyRequest withTail(@Nullable Ledger before) {
		return new ApplyRequest(rememberedBy, exempt, phantomLeadTicks, before);
	}
}
