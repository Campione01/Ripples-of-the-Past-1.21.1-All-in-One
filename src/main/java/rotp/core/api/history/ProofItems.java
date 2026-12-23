package rotp.core.api.history;

/** What becomes of items that are proof against Stands ({@link rotp.core.api.stand.StandProofItems}) when a copy goes back. */
public enum ProofItems {
	/**
	 * They stay with whoever has them now. All else goes back, a box around one too, and one whose block goes lies there
	 * then. For a rewind.
	 */
	STAY,
	/** They go back with everything else. Only for a caller who undoes all that happened since, the players' moves included. */
	GO_BACK
}
