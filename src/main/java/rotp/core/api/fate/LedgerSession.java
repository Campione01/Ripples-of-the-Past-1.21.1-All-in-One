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

	/**
	 * Whether none of the subject's nodes comes due any more: he was named in the request, or taken out by {@link #exempt}, or
	 * he died for real since the landing (fate does not kill twice). For an add-on that foretells what is fated for a player
	 * and must not foretell a node that will not come.
	 */
	boolean isExempt(UUID subject);

	/** Voids every pending node and frees the world of this fate. A second call does nothing. */
	void end(ResourceLocation cause);

	LedgerSummary summary();

	/** What ended the session by {@link #end}; null while it runs and after it ran out by itself. */
	@Nullable
	ResourceLocation endCause();
}
