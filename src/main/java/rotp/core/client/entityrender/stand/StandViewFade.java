package rotp.core.client.entityrender.stand;

import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandInView;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How far one Stand has faded in its user's first-person view, where the player wants that ({@link #wanted}). In the way, its
 * arms keep the usual opacity and the rest of it goes down to {@link #BODY_SHARE}, so that one sees what one fights; an arm
 * that itself fills the view in its action goes down with the rest. Right at the camera all of it fades to nothing.
 */
public final class StandViewFade {
	/** What is left of the usual opacity of a body in the way. */
	static final float BODY_SHARE = 0.25F;
	static final float EASING_TICKS = 5.0F;
	static final float NEAR_FADE_BEGINS_BLOCKS = 1.0F;
	static final float NEAR_FADE_ENDS_BLOCKS = 0.4F;

	private float inTheWay;
	private float armsInTheWay;
	/** The Stand's age at the last advance; NaN before the first and after a reset. */
	private float ageTicks = Float.NaN;

	/** Whether the player wants his Stand to fade; nothing of this is computed otherwise. */
	static boolean wanted(ClientModSettings.Settings settings) {
		return settings.standFadeInView && settings.standInView == StandInView.TRANSLUCENT;
	}

	/**
	 * Eases towards what holds now, by the time since the last call; a repeated call for one frame changes nothing. The first
	 * call after a reset is at once where it leads: nothing was seen of the Stand before.
	 *
	 * @param ageTicks the Stand's age with the partial tick
	 */
	void advance(float ageTicks, boolean standsInTheWay, boolean armsFillTheView) {
		float passed = Float.isNaN(this.ageTicks) ? EASING_TICKS : ageTicks - this.ageTicks;
		this.ageTicks = ageTicks;
		inTheWay = step(inTheWay, standsInTheWay, passed);
		armsInTheWay = step(armsInTheWay, armsFillTheView, passed);
	}

	/** The Stand is seen from elsewhere: the next look through its user's eyes begins anew. */
	void reset() {
		ageTicks = Float.NaN;
	}

	static float step(float progress, boolean up, float passedTicks) {
		float change = Math.max(passedTicks, 0.0F) / EASING_TICKS;
		return Mth.clamp(up ? progress + change : progress - change, 0.0F, 1.0F);
	}

	/** What is left of the usual opacity of all that is no arm. */
	float bodyShare() {
		return Mth.lerp(eased(inTheWay), 1.0F, BODY_SHARE);
	}

	/** What is left of the usual opacity of the arms and all they hold. */
	float armsShare() {
		return Mth.lerp(eased(inTheWay) * eased(armsInTheWay), 1.0F, BODY_SHARE);
	}

	/**
	 * How much shows of the arms behind the body, 0 to 1: a Stand drawn as one hides them behind its nearest surface, and
	 * they come out as the body fades.
	 */
	float armsThroughBody() {
		return eased(inTheWay) * (1.0F - eased(armsInTheWay));
	}

	/** What the distance from the camera to the Stand leaves of its opacity: all of it where the Stand stands at rest. */
	static float nearShare(double distanceBlocks) {
		return eased((float) (distanceBlocks - NEAR_FADE_ENDS_BLOCKS) / (NEAR_FADE_BEGINS_BLOCKS - NEAR_FADE_ENDS_BLOCKS));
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
