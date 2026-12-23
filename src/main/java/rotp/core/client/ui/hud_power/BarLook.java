package rotp.core.client.ui.hud_power;

/**
 * What an ability bar of the R775 look shows, for {@link AbilityBars#render}. A bar keeps its one look and sets it anew every
 * frame: a value that is not set stays as it was.
 */
public final class BarLook {
	/** A stamina bar filled to this share or less warns in red. */
	public static final float LOW_SHARE = 0.25F;

	final BarSprites.Kind kind;
	float fill;
	float reserve;
	boolean low;
	boolean alert;
	boolean resolve;
	boolean locked;

	public BarLook(BarSprites.Kind kind) {
		this.kind = kind;
	}

	/** How full it is, 0 to 1. */
	public BarLook fill(float share) {
		this.fill = share;
		return this;
	}

	/** Hamon's breath: the bar shows in a paler tone that it could be filled up to this share (0 to 1). */
	public BarLook reserve(float share) {
		this.reserve = share;
		return this;
	}

	/** Its metal turns red and breathes slowly. */
	public BarLook low(boolean low) {
		this.low = low;
		return this;
	}

	/** Its metal is lit in red: the flash after a try without energy ({@link BarMotion#flashLit}). Only Hamon's bar has it. */
	public BarLook alert(boolean lit) {
		this.alert = lit;
		return this;
	}

	/** Resolve mode: its metal is gold and light runs along the fill, whatever is low. */
	public BarLook resolve(boolean resolve) {
		this.resolve = resolve;
		return this;
	}

	/** Out of use: dull iron, a hatched trough and no fill, whatever else is set. The slim bar has no such state. */
	public BarLook locked(boolean locked) {
		this.locked = locked;
		return this;
	}
}
