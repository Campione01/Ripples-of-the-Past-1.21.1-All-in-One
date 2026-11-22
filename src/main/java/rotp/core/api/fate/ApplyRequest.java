package rotp.core.api.fate;

import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.phantom.PhantomMoments;

/**
 * How a ledger is brought about after the rewind to its landing.
 *
 * @param rememberedBy     the players who remember the span: each is shown the phantom of a fated death or large
 *                         injury within 48 blocks of him before it comes due
 * @param exempt           subjects none of whose nodes come due (a King Crimson eraser at the rewind)
 * @param phantomLeadTicks how long before a node its moment is sent to those who remember; 0 for no phantoms. Each
 *                         client lets the phantom appear its own lead before the node (60 ticks by default, 40 to
 *                         200), or at once if it was told later than that
 * @param tail             the ledger of the loop before: its nodes after this ledger's length are spliced on, so that
 *                         what was fated later in an earlier loop stays fated
 * @param voidAtBarrier    whether it ends, all of it that waits void, at a barrier in the world history: a timeline's end
 *                         such as Made in Heaven's cut or second reset (Epitaph's fixed future does not reach past it)
 */
public record ApplyRequest(Set<UUID> rememberedBy, Set<UUID> exempt, int phantomLeadTicks, @Nullable Ledger tail,
		boolean voidAtBarrier) {

	/** Long enough for every client's own setting. */
	public static final int DEFAULT_PHANTOM_LEAD_TICKS = PhantomMoments.MAX_LEAD_TICKS;

	public ApplyRequest(Set<UUID> rememberedBy, Set<UUID> exempt, int phantomLeadTicks, @Nullable Ledger tail) {
		this(rememberedBy, exempt, phantomLeadTicks, tail, false);
	}

	public ApplyRequest {
		rememberedBy = Set.copyOf(rememberedBy);
		exempt = Set.copyOf(exempt);
		if (phantomLeadTicks < 0 || phantomLeadTicks > PhantomMoments.MAX_CALL_AHEAD_TICKS) {
			throw new IllegalArgumentException("a phantom leads its node by up to " + PhantomMoments.MAX_CALL_AHEAD_TICKS
					+ " ticks, or is not shown: " + phantomLeadTicks);
		}
	}

	/** Nobody remembers, nobody is exempt, nothing is spliced on. */
	public static ApplyRequest plain() {
		return new ApplyRequest(Set.of(), Set.of(), 0, null);
	}

	public ApplyRequest rememberedBy(UUID... players) {
		return new ApplyRequest(Set.of(players), exempt, phantomLeadTicks == 0 ? DEFAULT_PHANTOM_LEAD_TICKS : phantomLeadTicks,
				tail, voidAtBarrier);
	}

	public ApplyRequest exempting(UUID... subjects) {
		return new ApplyRequest(rememberedBy, Set.of(subjects), phantomLeadTicks, tail, voidAtBarrier);
	}

	public ApplyRequest withTail(@Nullable Ledger before) {
		return new ApplyRequest(rememberedBy, exempt, phantomLeadTicks, before, voidAtBarrier);
	}

	/** It ends at a barrier in the world history, and what of it waited is void. */
	public ApplyRequest voidingAtBarrier() {
		return new ApplyRequest(rememberedBy, exempt, phantomLeadTicks, tail, true);
	}
}
