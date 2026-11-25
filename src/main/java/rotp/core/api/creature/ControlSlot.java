package rotp.core.api.creature;

/** What of a mob a directive drives ({@link MobControl}): one controller per slot at a time. */
public enum ControlSlot {
	/** Its attack target (Mob#setTarget, or the brain's ATTACK_TARGET). */
	TARGET,
	/** Where it walks, flies or swims; holds its looking too, so no other goal turns its head meanwhile. */
	MOVE,
	/** Where it looks. */
	LOOK
}
