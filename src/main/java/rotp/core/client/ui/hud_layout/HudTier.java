package rotp.core.client.ui.hud_layout;

/**
 * The order a stack places its members in, before "core first, then by place". A member placed later moves out of the way
 * of the earlier ones; those that come and go are placed after every stack's others, so they never move one that stays.
 */
public enum HudTier {
	/** Continues a vanilla row (more effect icons, more boss bars): placed right after the vanilla boxes. */
	INLINE,
	/** Shows as long as a state holds: a power, a Stand, a held item. */
	PERSISTENT,
	/** Comes and goes in seconds: notices, progress, flashes, the Stand's toggles. */
	TRANSIENT,
	/** The skill bar: below everything else in its column that stays. */
	LAST
}
