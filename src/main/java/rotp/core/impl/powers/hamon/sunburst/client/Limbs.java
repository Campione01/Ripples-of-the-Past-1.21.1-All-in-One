package rotp.core.impl.powers.hamon.sunburst.client;

import java.util.EnumMap;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.core.api.client.render.BodyJoints;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Part;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;

/** Where the parts of a body are: from each part's own space into another one, the half below the waist, elbow or knee apart. */
final class Limbs {
	/** PlayerRenderer.scale and LivingEntityRenderer.render. */
	private static final float MODEL_SCALE = 0.9375F;
	private static final float MODEL_FLOOR = 1.501F;

	private final Map<Part, Matrix4f> upper;
	private final Map<Part, Matrix4f> lower;

	private Limbs(Map<Part, Matrix4f> upper, Map<Part, Matrix4f> lower) {
		this.upper = upper;
		this.lower = lower;
	}

	/** Of a model as it is posed now; {@code toSpace} leads from the model's space to the wanted one. */
	static Limbs of(HumanoidModel<?> model, Matrix4f toSpace) {
		Map<Part, Matrix4f> upper = new EnumMap<>(Part.class);
		Map<Part, Matrix4f> lower = new EnumMap<>(Part.class);
		for (Part part : Part.ALL) {
			PoseStack pose = new PoseStack();
			pose.mulPose(toSpace);
			if (part == Part.RIGHT_LEG || part == Part.LEFT_LEG) {
				BodyJoints.toHips(model, pose);
			}
			else {
				BodyJoints.toChest(model, pose);
			}
			partOf(model, part).translateAndRotate(pose);
			upper.put(part, new Matrix4f(pose.last().pose()));
			switch (part) {
				case HEAD -> {}
				case BODY -> BodyJoints.belowWaist(model, pose);
				case RIGHT_ARM -> BodyJoints.belowElbow(model, HumanoidArm.RIGHT, pose);
				case LEFT_ARM -> BodyJoints.belowElbow(model, HumanoidArm.LEFT, pose);
				case RIGHT_LEG -> BodyJoints.belowKnee(model, HumanoidArm.RIGHT, pose);
				case LEFT_LEG -> BodyJoints.belowKnee(model, HumanoidArm.LEFT, pose);
			}
			lower.put(part, new Matrix4f(pose.last().pose()));
		}
		return new Limbs(upper, lower);
	}

	/** Two arms alone; whatever belongs to another part is far below. */
	static Limbs ofArms(Matrix4f right, Matrix4f left) {
		Map<Part, Matrix4f> arms = new EnumMap<>(Part.class);
		for (Part part : Part.ALL) {
			arms.put(part, part == Part.RIGHT_ARM ? right : part == Part.LEFT_ARM ? left : new Matrix4f().translation(0.0F, -40.0F, 0.0F));
		}
		return new Limbs(arms, arms);
	}

	/** Where the game draws a bare hand at rest in the user's own view (ItemInHandRenderer.renderPlayerArm). */
	static Matrix4f restingHand(HumanoidArm side) {
		float f = side == HumanoidArm.RIGHT ? 1.0F : -1.0F;
		return new Matrix4f().translate(f * 0.64F, -0.6F, -0.72F).rotate(Axis.YP.rotationDegrees(f * 45.0F))
				.translate(-f, 3.6F, 3.5F).rotate(Axis.ZP.rotationDegrees(f * 120.0F)).rotate(Axis.XP.rotationDegrees(200.0F))
				.rotate(Axis.YP.rotationDegrees(f * -135.0F)).translate(f * 5.6F, 0.0F, 0.0F)
				.translate(SunburstPlan.onModel(Part.HEAD, SunburstPlan.pivot(side == HumanoidArm.RIGHT ? Part.RIGHT_ARM : Part.LEFT_ARM)));
	}

	/** A body that stands upright with its feet at the origin, as the game draws one without a pose. */
	static Limbs standing(float scale, float bodyYawDegrees) {
		Matrix4f toSpace = new Matrix4f().scale(scale).rotate(Axis.YP.rotationDegrees(180.0F - bodyYawDegrees))
				.scale(-MODEL_SCALE, -MODEL_SCALE, MODEL_SCALE).translate(0.0F, -MODEL_FLOOR, 0.0F);
		Map<Part, Matrix4f> limbs = new EnumMap<>(Part.class);
		for (Part part : Part.ALL) {
			limbs.put(part, new Matrix4f(toSpace).translate(SunburstPlan.onModel(Part.HEAD, SunburstPlan.pivot(part))));
		}
		return new Limbs(limbs, limbs);
	}

	private static ModelPart partOf(HumanoidModel<?> model, Part part) {
		return switch (part) {
			case HEAD -> model.head;
			case BODY -> model.body;
			case RIGHT_ARM -> model.rightArm;
			case LEFT_ARM -> model.leftArm;
			case RIGHT_LEG -> model.rightLeg;
			case LEFT_LEG -> model.leftLeg;
		};
	}

	/** These limbs taken on by {@code further}. */
	Limbs then(Matrix4f further) {
		return new Limbs(then(upper, further), then(lower, further));
	}

	private static Map<Part, Matrix4f> then(Map<Part, Matrix4f> limbs, Matrix4f further) {
		Map<Part, Matrix4f> out = new EnumMap<>(Part.class);
		limbs.forEach((part, limb) -> out.put(part, new Matrix4f(further).mul(limb)));
		return out;
	}

	/** The matrix for what sits at {@code place} of the plan. */
	Matrix4f at(Part part, Vector3f place) {
		return (place.y < SunburstPlan.jointHeight(part) ? lower : upper).get(part);
	}

	/** Where a place of the plan is. */
	Vector3f place(Part part, Vector3f place) {
		return at(part, place).transformPosition(SunburstPlan.onModel(part, place));
	}

	/** Where a direction of the plan points at a place of it. */
	Vector3f direction(Part part, Vector3f place, Vector3f direction) {
		return at(part, place).transformDirection(SunburstPlan.directionOnModel(direction)).normalize();
	}
}
