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
 * the crosshair). A Stand's own shoulders are at the eyes of a user a head smaller, and its clips turn the trunk under them,
 * which carries an arm through the camera; so each arm's joint is set at the user's shoulder whatever the trunk does, and the
 * arm keeps its clip's direction, turned as far as that shoulder lies beside the view's line. Everything here is in blocks of
 * a user of a man's size, in the axes of a model (x to its left, y down, z to its back).
 *
 * @param widthScale the Stand model's size without that of its user
 * @param heightScale the same for its height
 * @param offset the Stand's place from its user at rest
 * @param eyeHeight the user's eyes over the Stand's place
 * @param lookXRot where the user looks, in degrees, down positive
 */
public record ArmsModePlace(float widthScale, float heightScale, Vec3 offset, float eyeHeight, float lookXRot) {
	private static final float PIXELS = 16;
	/** LivingEntityRenderer moves a model down by so much from its origin to its feet. */
	private static final float MODEL_FEET = 1.501F;
	/** The shoulder joint of vanilla's player model, 5 pixels out and 22 high. */
	public static final float USER_SHOULDER_OUT = 5 * ClientUtil.PLAYER_RENDER_SCALE / PIXELS;
	public static final float USER_SHOULDER_HEIGHT = 22 * ClientUtil.PLAYER_RENDER_SCALE / PIXELS;
	private static final float AIM_AT = (float) Player.DEFAULT_BLOCK_INTERACTION_RANGE;

	/**
	 * The arm's joint in model pixels: at the user's shoulder, as far out as the Stand is broad itself, but never further in
	 * than the user's.
	 *
	 * @param ownX the joint's x in the model at rest, in pixels
	 */
	public Vector3f joint(float ownX, Vector3f dest) {
		float out = Math.max(Math.abs(ownX) * widthScale / PIXELS, USER_SHOULDER_OUT);
		return dest.set(
				((ownX < 0 ? -out : out) - (float) offset.x) * PIXELS / widthScale,
				(MODEL_FEET - (USER_SHOULDER_HEIGHT - (float) offset.y) / heightScale) * PIXELS,
				(float) (offset.z - StandOffsetFromUser.ARMS_FORWARD_BLOCKS) * PIXELS / widthScale);
	}

	/** Turns the look's direction to the one from that joint to the point the user looks at as far as they reach. */
	public Quaternionf aim(Vector3f joint, Quaternionf dest) {
		float xRot = lookXRot * Mth.DEG_TO_RAD;
		Vector3f look = new Vector3f(0, Mth.sin(xRot), -Mth.cos(xRot));
		Vector3f to = new Vector3f(look).mul(AIM_AT).add(
				-(float) offset.x - joint.x * widthScale / PIXELS,
				-eyeHeight - (joint.y / PIXELS - MODEL_FEET) * heightScale,
				(float) offset.z - joint.z * widthScale / PIXELS);
		return dest.rotationTo(look, to);
	}
}
