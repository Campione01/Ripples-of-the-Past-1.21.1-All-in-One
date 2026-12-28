package rotp.core.subsystems.entity_puppetcontrol.mob;

/** What the one inside a steered creature makes it do besides its steps; sent by ordinal. */
public enum MobCommand {
	PRESS_LEFT,
	RELEASE_LEFT,
	PRESS_RIGHT,
	RELEASE_RIGHT,
	SWAP_HANDS,
	TOSS_ONE,
	TOSS_STACK,
	/** A witch takes the potion of a slot into her hand, see {@link WitchPotions#slotNumber}. */
	PICK_POTION
}
