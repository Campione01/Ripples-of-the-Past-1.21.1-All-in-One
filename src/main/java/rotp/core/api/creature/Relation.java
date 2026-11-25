package rotp.core.api.creature;

/** What another being is to a bonded creature ({@link CreatureBonds#relation}). */
public enum Relation {
	SELF,
	/** The owner, or a Stand of the owner. */
	OWNER,
	/** Another creature of the same owner, a player the owner cannot harm, or one allied to the owner. */
	FRIEND,
	NEUTRAL,
	/** One that fought the owner, the creature or a friend lately, the owner's fight, or a monster after them. */
	HOSTILE;

	public boolean isFriendly() {
		return this == OWNER || this == FRIEND;
	}
}
