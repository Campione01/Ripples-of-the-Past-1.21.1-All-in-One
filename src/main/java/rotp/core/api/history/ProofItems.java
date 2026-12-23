package rotp.core.api.history;

/** What becomes of items that are proof against Stands ({@link rotp.core.api.stand.StandProofItems}) when a copy goes back. */
public enum ProofItems {
	/** They stay with whoever has them now, and a block that holds one is not taken away. For a rewind. */
	STAY,
	/** They go back with everything else. Only for a caller who undoes all that happened since, the players' moves included. */
	GO_BACK
}
