package rotp.core.client.ui.hud_power;

import net.minecraft.resources.ResourceLocation;

/** One frame of a styled 152 x 10 HUD bar, for {@link SteelBars#renderStyled}: its fill and the state it shows in. */
public final class BarLook {
	/** A mark of the bar's own: the stamina's 50 % clasp, the vampire's 80 % pin. */
	public enum Mark { NONE, STAMINA_CLASP, VAMPIRE_PIN }

	final ResourceLocation atlas;
	final float fill;
	float reserve = -1;
	float ghost = -1;
	int shimmer = -1;
	int bead = -1;
	float alert;
	boolean resolve;
	int sheen = -1;
	boolean locked;
	boolean jewel;
	Mark mark = Mark.NONE;

	/** {@code atlas}: the power's fill atlas (see {@link SteelBars#renderStyled}); {@code fill}: 0..1. */
	public BarLook(ResourceLocation atlas, float fill) {
		this.atlas = atlas;
		this.fill = fill;
		this.jewel = fill >= 1;
	}

	/** The drop ghost, the regen shimmer and bead of the bar's motion. */
	public BarLook motion(BarMotion motion) {
		ghost = motion.ghost();
		shimmer = motion.shimmerFrame();
		bead = motion.beadFrame();
		return this;
	}

	/** Hamon's breath reserve: the hatched room from the fill to {@code reserve} (0..1). */
	public BarLook reserve(float reserve) {
		this.reserve = reserve;
		return this;
	}

	/** The crimson alert rim's opacity: 0, 0.5 or 1 ({@link BarMotion#alertStep}). */
	public BarLook alert(float alert) {
		this.alert = alert;
		return this;
	}

	/** Resolve mode: gold rims, the gold jewel and the sheen's frame ({@link BarMotion#sheenFrame}). */
	public BarLook resolve(int sheenFrame) {
		this.resolve = true;
		this.sheen = sheenFrame;
		return this;
	}

	/** Out of use: iron housing, no fill. */
	public BarLook locked(boolean locked) {
		this.locked = locked;
		return this;
	}

	/** The jewel in the right end cap: a full bar has it; the vampire's from 80 %. */
	public BarLook jewel(boolean jewel) {
		this.jewel = jewel;
		return this;
	}

	public BarLook mark(Mark mark) {
		this.mark = mark;
		return this;
	}
}
