package rotp.core.client.entityanim;

import javax.annotation.Nullable;

import rotp.core.client.entityanim.pose.AnimFramePose;

import net.minecraft.world.entity.HumanoidArm;

/**
 * What the arms of the arms' mode did last on this client. Once a move is over they stay where it ended, then draw back to
 * the shoulders while they fade (owner, R778 #802): in their resting pose nothing of them would be seen in that time.
 */
public final class ArmsModePose {
	private final AnimFramePose pose = new AnimFramePose();
	private boolean kept;
	private boolean guard;
	@Nullable private HumanoidArm strikingArm;

	/**
	 * A frame of a move.
	 *
	 * @param strikingArm the arm its clip strikes with, null for both or for a move that does not strike
	 */
	void keep(AnimFramePose shown, boolean guard, @Nullable HumanoidArm strikingArm) {
		shown.copyTo(pose);
		this.guard = guard;
		this.strikingArm = strikingArm;
		kept = true;
	}

	/**
	 * A frame without a move.
	 *
	 * @param resting the pose to draw back to, which becomes the one to show
	 * @param extent how far the arms are still out, 1 for all the way
	 */
	void show(AnimFramePose resting, float extent) {
		if (kept) {
			resting.blendToward(pose, extent);
		}
	}

	/** Whether the last move was a guard, also while the arms rest from it. */
	public boolean isGuard() {
		return guard;
	}

	/** The one arm the last blow struck with, null where the move does not say. */
	@Nullable
	public HumanoidArm strikingArm() {
		return strikingArm;
	}
}
