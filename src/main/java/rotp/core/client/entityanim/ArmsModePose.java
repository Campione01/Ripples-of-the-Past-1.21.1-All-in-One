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
	private Move move = Move.OTHER;
	@Nullable private HumanoidArm strikingArm;
	@Nullable private RotpAnimDefinition clip;
	private boolean hasStruck;

	enum Move { GUARD, BARRAGE, OTHER }

	/**
	 * A frame of a move.
	 *
	 * @param rest where its arms stay if it ends now
	 * @param clip the move's
	 * @param hasStruck its windup is over
	 * @param strikingArm the arm its clip strikes with, null for both or for a move that does not strike
	 */
	void keep(AnimFramePose rest, Move move, RotpAnimDefinition clip, boolean hasStruck, @Nullable HumanoidArm strikingArm) {
		this.hasStruck = hasStruck;
		rest.copyTo(pose);
		this.move = move;
		this.clip = clip;
		this.strikingArm = strikingArm;
		kept = true;
	}

	/**
	 * A frame without a move.
	 *
	 * @param resting the pose to draw back to, which becomes the one to show
	 * @param goingBack they are on their way back; arms that rest stay in the kept pose, also while they are still coming out
	 * @param extent how far the arms are still out, 1 for all the way
	 */
	void show(AnimFramePose resting, boolean goingBack, float extent) {
		if (kept) {
			resting.blendToward(pose, goingBack ? extent : 1.0F);
		}
	}

	/**
	 * Whether that arm has yet to be turned after its user's look: a guard stays where it is, a barrage is turned by
	 * {@link rotp.core.client.entityanim.barrage.AfterimageArm#alignBarragePitch}, and some clips turn it themselves.
	 */
	public boolean needsLook(HumanoidArm side) {
		return move == Move.OTHER && clip != null && !clip.armFollowsLook(side);
	}

	/** Whether the last move was a guard, also while the arms rest from it. */
	public boolean isGuard() {
		return move == Move.GUARD;
	}

	/** Whether it was a guard whose clip leaves both arms as they are wherever its user looks. */
	public boolean isGuardWithoutLook() {
		return isGuard() && clip != null && !clip.armFollowsLook(HumanoidArm.LEFT) && !clip.armFollowsLook(HumanoidArm.RIGHT);
	}

	/** Whether it was another move, a blow or a skill. */
	public boolean isBlow() {
		return kept && move == Move.OTHER;
	}

	/** Whether it was one of those, from the end of its windup on: its arms have to be seen then. */
	public boolean hasStruck() {
		return isBlow() && hasStruck;
	}

	/** Whether it was a barrage, whose clip turns the arms after the look in its own way. */
	public boolean isBarrage() {
		return move == Move.BARRAGE;
	}

	/** The one arm the last blow struck with, null where the move does not say. */
	@Nullable
	public HumanoidArm strikingArm() {
		return strikingArm;
	}
}
