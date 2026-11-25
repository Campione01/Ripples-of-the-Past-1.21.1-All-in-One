package rotp.core.api.creature;

import net.minecraft.resources.ResourceLocation;

/** A live request of {@link MobControl}; keep it, and release it when done (it is not re-requested every tick). */
public interface ControlHandle {
	ControlSlot slot();

	ControlBand band();

	ResourceLocation key();

	Directive directive();

	boolean isLive();

	/** Whether this request is the one driving its slot now. */
	boolean isInCharge();

	/** Changes what is asked, keeping the request's place among the others; the directive must be of the same slot. */
	void update(Directive directive);

	void release();

	/** MOVE only: the paths asked of the mob's navigation for this request. */
	int repaths();

	/** MOVE only: the path requests in a row that found no way to the point (3 or more: unreachable). */
	int failedPaths();
}
