package rotp.core.config.client;

/** When the HUD shows the leap icon beside the hotbar. */
public enum LeapIconMode {
	/** While the leap recharges after a leap; it fades out once full. */
	WHILE_RECHARGING,
	/** Always, as in 1.16. */
	ALWAYS,
	/** Never. */
	NEVER
}
