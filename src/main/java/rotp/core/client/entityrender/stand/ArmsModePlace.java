package rotp.core.client.entityrender.stand;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Where the arms of the arms' mode come out of their user (owner, R778 #802: from both shoulders, a little forward, towards
 * the crosshair). The shoulders of a Stand a head taller are at its user's eyes, and its clips turn the trunk under them,
 * which carries an arm through the camera; so each arm's joint is set at the user's shoulder whatever the trunk does, and the
 * arm keeps its clip's direction, turned as far as that shoulder lies beside the view's line. Everything here is in blocks of
 * a user of a man's size, in the axes of a model (x to its left, y down, z to its back).
 *
 * @param widthScale the Stand model's size without that of its user
 * @param heightScale the same for its height
 * @param offset the Stand's place from its user at rest
 * @param eyeHeight the user's eyes over the Stand's place
 * @param lookXRot where the user looks, in degrees, down positive
 * @param guard the arms guard: they are not turned to the crosshair, which has to stay free
 * @param ownView the user sees them, in first person
 * @param staysLow a guard of this Stand keeps under the crosshair's height in its user's own view (StandEntityRenderer#guardStaysLow)
 * @param needsLook the clip leaves the arm level wherever the user looks, so it is turned up or down here; for a guard, both
 *        arms, which only {@link GuardInView#withTheLook} turns
 */
public record ArmsModePlace(float widthScale, float heightScale, Vec3 offset, float eyeHeight, float lookXRot, boolean guard,
		boolean ownView, boolean staysLow, boolean needsLook) {
	private static final float PIXELS = 16;
	/** LivingEntityRenderer moves a model down by so much from its origin to its feet. */
	private static final float MODEL_FEET = 1.501F;
	/** The shoulder of vanilla's player model: its joint 5 pixels out and 22 high, its top 24 high. */
	public static final float USER_SHOULDER_OUT = 5 * ClientUtil.PLAYER_RENDER_SCALE / PIXELS;
	public static final float USER_SHOULDER_HEIGHT = 22 * ClientUtil.PLAYER_RENDER_SCALE / PIXELS;
	public static final float USER_SHOULDER_TOP = 24 * ClientUtil.PLAYER_RENDER_SCALE / PIXELS;
	private static final float AIM_AT = (float) Player.DEFAULT_BLOCK_INTERACTION_RANGE;

	/**
	 * The arm's joint in model pixels: at the user's shoulder, as far out as the Stand is broad itself, but never further in
	 * than the user's. A Stand whose own joint lies within that shoulder keeps its height.
	 *
	 * @param own the joint in the model at rest, in pixels
	 */
	public Vector3f joint(Vector3f own, Vector3f dest) {
		float out = Math.max(Math.abs(own.x) * widthScale / PIXELS, USER_SHOULDER_OUT);
		float height = (MODEL_FEET - own.y / PIXELS) * heightScale + (float) offset.y;
		if (height < USER_SHOULDER_HEIGHT || height > USER_SHOULDER_TOP) {
			height = USER_SHOULDER_HEIGHT;
		}
		return dest.set(
				((own.x < 0 ? -out : out) - (float) offset.x) * PIXELS / widthScale,
				(MODEL_FEET - (height - (float) offset.y) / heightScale) * PIXELS,
				(float) (offset.z - StandOffsetFromUser.ARMS_FORWARD_BLOCKS) * PIXELS / widthScale);
	}

	/** Turns the look's direction to the one from that joint to the point the user looks at as far as they reach; a guard not at all. */
	public Quaternionf aim(Vector3f joint, Quaternionf dest) {
		if (guard) {
			return dest.identity();
		}
		float xRot = lookXRot * Mth.DEG_TO_RAD;
		Vector3f look = new Vector3f(0, Mth.sin(xRot), -Mth.cos(xRot));
		dest.rotationTo(look, fromEye(joint, new Vector3f()).negate().fma(AIM_AT, look));
		return needsLook ? dest.rotateX(xRot) : dest;
	}

	/** The same place for an arm whose clip does, or does not, turn it after the look. */
	public ArmsModePlace withNeedsLook(boolean needsLook) {
		return needsLook == this.needsLook ? this
				: new ArmsModePlace(widthScale, heightScale, offset, eyeHeight, lookXRot, guard, ownView, staysLow, needsLook);
	}

	/** The same place while its user looks level. */
	public ArmsModePlace lookingLevel() {
		return new ArmsModePlace(widthScale, heightScale, offset, eyeHeight, 0, guard, ownView, staysLow, needsLook);
	}

	/** From the user's eye to a point of the model given in pixels, still in the model's axes. */
	private Vector3f fromEye(Vector3f pixels, Vector3f dest) {
		return dest.set(
				pixels.x * widthScale / PIXELS + (float) offset.x,
				(pixels.y / PIXELS - MODEL_FEET) * heightScale + eyeHeight,
				pixels.z * widthScale / PIXELS - (float) offset.z);
	}

	/** The same point as the user sees it: x to the side, y up, z ahead along the look. */
	public Vector3f inView(Vector3f pixels, Vector3f dest) {
		fromEye(pixels, dest);
		float xRot = lookXRot * Mth.DEG_TO_RAD;
		return dest.set(dest.x, -dest.y * Mth.cos(xRot) - dest.z * Mth.sin(xRot), dest.y * Mth.sin(xRot) - dest.z * Mth.cos(xRot));
	}

	/** The way back from {@link #inView}, in place: the point of the model, in pixels, that the user sees there. */
	public Vector3f fromView(Vector3f seen) {
		float xRot = lookXRot * Mth.DEG_TO_RAD;
		float down = -seen.y * Mth.cos(xRot) + seen.z * Mth.sin(xRot);
		float behind = -seen.y * Mth.sin(xRot) - seen.z * Mth.cos(xRot);
		return seen.set(
				(seen.x - (float) offset.x) * PIXELS / widthScale,
				((down - eyeHeight) / heightScale + MODEL_FEET) * PIXELS,
				(behind + (float) offset.z) * PIXELS / widthScale);
	}

	/** So many blocks to the left and up in the user's view, no nearer and no further, as a step of the model in pixels. */
	public Vector3f leftAndUpInView(float left, float up, Vector3f dest) {
		upInView(up, dest).x = left * PIXELS / widthScale;
		return dest;
	}

	/** So many blocks up in the user's view, as a step of the model in pixels. */
	public Vector3f upInView(float blocks, Vector3f dest) {
		float xRot = lookXRot * Mth.DEG_TO_RAD;
		return dest.set(0, -Mth.cos(xRot) * blocks * PIXELS / heightScale, -Mth.sin(xRot) * blocks * PIXELS / widthScale);
	}
}
