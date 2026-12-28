package rotp.core.config.client;

/** How the HUD shows the Resolve level under the Resolve icon. */
public enum ResolveHudLayout {
	/** A thin bar split into one part per level. */
	STRIP,
	/** The official version's four pips: filled up to the level, outlined up to the highest level reached. */
	PIPS;

	/** The layout the HUD draws for this setting: the classic look has only the official version's pips. */
	public ResolveHudLayout drawn(boolean classic) {
		return classic ? PIPS : this;
	}
}
