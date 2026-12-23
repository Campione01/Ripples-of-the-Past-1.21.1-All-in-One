package rotp.core.api.stand;

/** The kinds of blow a {@link StandWeaponProfile} tells apart. Grabs, kicks and shots are none of them. */
public enum StandBlow {
	/** A light blow: the punch and every punch of a combo. */
	LIGHT,
	/** A heavy blow, the charged one and a finisher too. */
	HEAVY,
	/** The barrage. */
	BARRAGE
}
