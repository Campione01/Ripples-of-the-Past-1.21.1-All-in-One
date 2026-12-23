package rotp.core.client.entityrender.stand;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.joml.Matrix3f;
import org.joml.Matrix4f;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.EntityModel;
import net.minecraft.world.entity.HumanoidArm;

/**
 * Where the arms of a Stand's barrage afterimages hold its weapon. A swing notes it while it draws its arm, and
 * {@link StandItemInHandLayer} draws the weapon there right after the held one: an item has a texture and a buffer of its own.
 */
public final class AfterimageWeapons {
	/** Of one Stand at a time; the faintest give way. */
	static final int MAX_PER_STAND = 12;
	/** Of all Stands in one frame. */
	static final int MAX_PER_FRAME = 48;
	private static final float MIN_ALPHA = 0.05F;
	private static int roomInFrame = MAX_PER_FRAME;

	private final Copy[] copies = Stream.generate(Copy::new).limit(MAX_PER_STAND).toArray(Copy[]::new);
	private int count;
	private boolean noting;

	/** One weapon: the pose of its hand and the opacity of its swing, without the Stand's own. */
	static final class Copy {
		final Matrix4f pose = new Matrix4f();
		final Matrix3f normal = new Matrix3f();
		HumanoidArm arm = HumanoidArm.RIGHT;
		float alpha;
	}

	/** Once per frame, before any entity is drawn. */
	public static void beginFrame() {
		roomInFrame = MAX_PER_FRAME;
	}

	/**
	 * Notes the weapon in the hand of a Stand's afterimage arm; does nothing for an empty hand, an ordinary item or any
	 * other model. For a swing that draws an arm itself: call it with the arm in its final pose, before drawing it.
	 *
	 * @param poseStack where the swing draws the whole model; unchanged afterwards
	 * @param alpha the swing's own opacity, 0 to 1
	 */
	public static void note(EntityModel<?> model, HumanoidArm arm, PoseStack poseStack, float alpha) {
		StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
		if (renderState != null && alpha >= MIN_ALPHA && renderState.holdsWeapon(arm)
				&& model instanceof StandEntityModel<?, ?> standModel) {
			renderState.afterimageWeapons.note(standModel, arm, renderState.hold(arm), poseStack, alpha);
		}
	}

	private void note(StandEntityModel<?, ?> model, HumanoidArm arm, @Nullable StandWeaponHold.InHand hold, PoseStack poseStack, float alpha) {
		if (!noting) {
			return;
		}
		Copy copy;
		if (count < copies.length) {
			copy = copies[count++];
		}
		else {
			copy = faintest();
			if (copy.alpha >= alpha) {
				return;
			}
		}
		poseStack.pushPose();
		model.translateToHand(arm, hold, poseStack);
		copy.pose.set(poseStack.last().pose());
		copy.normal.set(poseStack.last().normal());
		poseStack.popPose();
		copy.arm = arm;
		copy.alpha = alpha;
	}

	private Copy faintest() {
		Copy faintest = copies[0];
		for (Copy copy : copies) {
			if (copy.alpha < faintest.alpha) {
				faintest = copy;
			}
		}
		return faintest;
	}

	/** Before a Stand is drawn. A shadow pass casts the arms' shadows without their weapons'. */
	void begin() {
		count = 0;
		noting = !ClientRenderCompatibility.isIrisShadowPass();
	}

	/** Before a Stand's afterimages are drawn: each of its layers draws them all again. */
	void restart() {
		count = 0;
	}

	/** What the frame has room for of the weapons noted; the layers after this one note no more. */
	List<Copy> take() {
		int taken = noting ? Math.min(count, roomInFrame) : 0;
		roomInFrame -= taken;
		count = 0;
		noting = false;
		return Arrays.asList(copies).subList(0, taken);
	}
}
