package rotp.core.client.entityrender.stand;

import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandInView;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How far one Stand has faded in its user's first-person view. Two fades, each with a switch of its own: right at the camera
 * ({@link #wantedAtTheCamera}) the body goes down to nothing by its distance, and in the way ({@link #wantedInTheWay}) it goes
 * down to {@link #BODY_SHARE}, so that one sees what one fights. In both the arms and all they hold keep the usual opacity,
 * but for two cases: an arm that itself fills the view in its action goes down with the rest, and so do all arms of a Stand
 * that a wall has pushed into its user. Which parts fade and how near is said here alone.
 */
public final class StandViewFade {
	/** What is left of the usual opacity of a body in the way. */
	static final float BODY_SHARE = 0.25F;
	static final float EASING_TICKS = 5.0F;
	/** From the camera to the middle line of the body, for a user of the usual size. */
	static final float NEAR_FADE_BEGINS_BLOCKS = 1.0F;
	static final float NEAR_FADE_ENDS_BLOCKS = 0.4F;
	/** The arms' own, nearer than the 0.3 blocks at which a Stand guards its user: there they are to be seen. */
	static final float ARMS_FADE_BEGINS_BLOCKS = 0.25F;
	static final float ARMS_FADE_ENDS_BLOCKS = 0.15F;
	/** For {@link #advance}: without the fade at the camera. */
	static final double FAR_AWAY = Double.POSITIVE_INFINITY;

	private float inTheWay;
	private float armsInTheWay;
	private float bodyNearShare = 1.0F;
	private float armsNearShare = 1.0F;
	/** The Stand's age at the last advance; NaN before the first and after a reset. */
	private float ageTicks = Float.NaN;

	/** Whether the player wants his Stand to fade right at the camera, however he sees it in his view otherwise. */
	static boolean wantedAtTheCamera(ClientModSettings.Settings settings) {
		return settings.standFadeAtCamera;
	}

	/** Whether the player wants his Stand to fade while it stands in the way. */
	static boolean wantedInTheWay(ClientModSettings.Settings settings) {
		return settings.standFadeInView && settings.standInView == StandInView.TRANSLUCENT;
	}

	/** A Stand whose own place is its user's is always at the camera: it would never be seen. */
	static boolean restsAtItsUser(Vec3 idleOffset) {
		return idleOffset.x == 0.0D && idleOffset.z == 0.0D;
	}

	/**
	 * Eases towards what holds now, by the time since the last call; a repeated call for one frame changes nothing. The first
	 * call after a reset is at once where it leads: nothing was seen of the Stand before.
	 *
	 * @param ageTicks the Stand's age with the partial tick
	 * @param nearBlocks from the camera to the middle line of its body, over the user's size, or {@link #FAR_AWAY}; what goes
	 *                   by it needs no easing
	 */
	void advance(float ageTicks, boolean standsInTheWay, boolean armsFillTheView, double nearBlocks) {
		float passed = Float.isNaN(this.ageTicks) ? EASING_TICKS : ageTicks - this.ageTicks;
		this.ageTicks = ageTicks;
		inTheWay = step(inTheWay, standsInTheWay, passed);
		armsInTheWay = step(armsInTheWay, armsFillTheView, passed);
		bodyNearShare = nearShare(nearBlocks);
		armsNearShare = share(nearBlocks, ARMS_FADE_BEGINS_BLOCKS, ARMS_FADE_ENDS_BLOCKS);
	}

	/** The Stand is seen from elsewhere: the next look through its user's eyes begins anew. */
	void reset() {
		ageTicks = Float.NaN;
		bodyNearShare = 1.0F;
		armsNearShare = 1.0F;
	}

	static float step(float progress, boolean up, float passedTicks) {
		float change = Math.max(passedTicks, 0.0F) / EASING_TICKS;
		return Mth.clamp(up ? progress + change : progress - change, 0.0F, 1.0F);
	}

	/** What is left of the usual opacity of all that is no arm. */
	float bodyShare() {
		return Mth.lerp(eased(inTheWay), 1.0F, BODY_SHARE) * bodyNearShare;
	}

	/** What is left of the usual opacity of the arms and all they hold. */
	float armsShare() {
		float withTheBody = eased(armsInTheWay);
		return Mth.lerp(eased(inTheWay) * withTheBody, 1.0F, BODY_SHARE) * Mth.lerp(withTheBody, armsNearShare, bodyNearShare);
	}

	/**
	 * How much shows of the arms behind the body, 0 to 1: a Stand drawn as one hides them behind its nearest surface, and
	 * they come out as the body fades.
	 */
	float armsThroughBody() {
		return (1.0F - (1.0F - eased(inTheWay)) * bodyNearShare) * (1.0F - eased(armsInTheWay));
	}

	/** What the distance from the camera to the Stand leaves of its body's opacity: all of it where the Stand stands at rest. */
	static float nearShare(double distanceBlocks) {
		return share(distanceBlocks, NEAR_FADE_BEGINS_BLOCKS, NEAR_FADE_ENDS_BLOCKS);
	}

	private static float share(double distanceBlocks, float beginsBlocks, float endsBlocks) {
		return eased((float) (distanceBlocks - endsBlocks) / (beginsBlocks - endsBlocks));
	}

	/** From a point to the upright line through the middle of a body, from its feet to its top. */
	static double distanceBlocks(Vec3 point, Vec3 feet, double heightBlocks) {
		double nearestY = Mth.clamp(point.y, feet.y, feet.y + heightBlocks);
		return point.distanceTo(new Vec3(feet.x, nearestY, feet.z));
	}

	/** An opacity with a share of it left; a whole one stays exactly whole, as an opaque Stand is drawn in another material. */
	static float times(float opacity, float share) {
		float left = opacity * share;
		return left > 0.9999F ? 1.0F : left;
	}

	private static float eased(float progress) {
		float x = Mth.clamp(progress, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}
}
