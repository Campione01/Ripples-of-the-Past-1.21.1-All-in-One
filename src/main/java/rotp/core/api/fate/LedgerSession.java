package rotp.core.api.fate;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;

/**
 * A ledger coming due: from the rewind's landing on, each node at its offset. It ends by itself when its last node
 * has come due, and at once when {@link #end} is called. What came due stands.
 */
public interface LedgerSession {

	UUID id();

	ResourceLocation source();

	/** Whether nodes are still to come due. */
	boolean running();

	/** Ticks since the landing. */
	int offset();

	/** The ledger this session brings about: the one applied, with its tail spliced on. */
	Ledger ledger();

	/** From now on none of the subject's nodes comes due (a King Crimson erase, a Return to Zero press in the loop). */
	void exempt(UUID subject, ResourceLocation cause);

	/** Voids every pending node and frees the world of this fate. A second call does nothing. */
	void end(ResourceLocation cause);

	LedgerSummary summary();

	/** What ended the session by {@link #end}; null while it runs and after it ran out by itself. */
	@Nullable
	ResourceLocation endCause();
}
