package rotp.core.api.overwrite;

/** Only RESTORED means an undo was applied. Pending and conflicting records stay available. */
public enum RestoreOutcome {
	/** The provider reconnected a still-active effect during reconciliation. */
	ACTIVE,
	RESTORED,
	/** The effect ended naturally or was consumed. */
	FINISHED,
	/** A later change replaced the effect. Do not replay it. */
	SUPERSEDED,
	/** A subject or receipt version is temporarily unavailable. */
	UNAVAILABLE,
	/** The native state cannot currently be changed safely. */
	CONFLICT
}
