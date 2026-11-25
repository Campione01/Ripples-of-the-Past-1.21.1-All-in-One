package rotp.core.api.creature;

/** How a mob fights on its own, from its goals and brain ({@link StandCombatControl#styleOf}). */
public enum MobCombatStyle {
	/** It has a melee attack goal or a brain that attacks (zombie, spider, wolf, hoglin): it walks to its target itself. */
	MELEE_NATIVE,
	/** It shoots (skeleton, pillager, a mob with a ranged attack goal): it keeps its distance itself. */
	RANGED_NATIVE,
	/** It has no attack of its own (cow, villager, fish). */
	NO_NATIVE_ATTACK
}
