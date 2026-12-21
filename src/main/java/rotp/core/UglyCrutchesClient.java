package rotp.core;

import javax.annotation.Nullable;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import rotp.core.client.entityanim.IHumanoidAnimModel;
import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityanim.playerbend.IPlayerLimbBend;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimatedEntity;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesModel;
import rotp.core.util.functions.MathUtil;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public class UglyCrutchesClient {

	public static void adjustClothesWithVanillaAnim(HumanoidClothesModel clothesModel, LivingEntity entity, float partialTick) {
		if (entity == null) return;

		if (entity instanceof Player player) {
			((Model_1_21_2plus) clothesModel).jojo_ripples$getAnyDescendantWithName("coat").ifPresent(coat -> {
				coat.loadPose(coat.getInitialPose());

				// Ctrl+C Ctrl+V from CapeLayer
				double d0 = Mth.lerp(partialTick, player.xCloakO, player.xCloak) - Mth.lerp(partialTick, entity.xo, entity.getX());
				double d1 = Mth.lerp(partialTick, player.yCloakO, player.yCloak) - Mth.lerp(partialTick, entity.yo, entity.getY());
				double d2 = Mth.lerp(partialTick, player.zCloakO, player.zCloak) - Mth.lerp(partialTick, entity.zo, entity.getZ());
				float f = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
				double d3 = (double)Mth.sin(f * MathUtil.DEG_TO_RAD);
				double d4 = (double)(-Mth.cos(f * MathUtil.DEG_TO_RAD));
				float f1 = (float)d1 * 10.0F;
				f1 = Mth.clamp(f1, -6.0F, 32.0F);
				float f2 = (float)(d0 * d3 + d2 * d4) * 100.0F;
				f2 = Mth.clamp(f2, 0.0F, 150.0F);
				float f3 = (float)(d0 * d4 - d2 * d3) * 100.0F;
				f3 = Mth.clamp(f3, -20.0F, 20.0F);
				if (f2 < 0.0F) {
					f2 = 0.0F;
				}

				float f4 = Mth.lerp(partialTick, player.oBob, player.bob);
				f1 += Mth.sin(Mth.lerp(partialTick, entity.walkDistO, entity.walkDist) * 6.0F) * 32.0F * f4;
				if (entity.isCrouching()) {
					f1 += 25.0F;
				}

				coat.xRot += MathUtil.DEG_TO_RAD * (/*6.0F + */ f2 / 2.0F + f1);

				// official's legs here are the vanilla animation's; ours hold the pose, whose legs turn inside its leaned body
				if (Float.isNaN(jojoPoseLean(entity))) {
					coat.xRot = MathUtil.max(coat.xRot, clothesModel.leftLeg.xRot, clothesModel.rightLeg.xRot);
				}
				coat.xRot = Mth.clamp(coat.xRot, 0, MathUtil.PI * 0.5f);
			});
		}
	}

	// Official draws the coat with the lower torso and takes the pose's forward lean off it (adjustClothesInROTPAnim).
	// Here the body's children are drawn in the bent chest frame, so the coat gets the lower torso's frame as its pose.
	public static void adjustClothesInROTPAnim(HumanoidClothesModel clothesModel) {
		adjustClothesInROTPAnim(clothesModel, null);
	}

	/** @param wearer if given and in a JoJo pose, the lean is the pose's own */
	public static void adjustClothesInROTPAnim(HumanoidClothesModel clothesModel, @Nullable LivingEntity wearer) {
		if (!((IHumanoidAnimModel) clothesModel).jojo_rippes$isPlayingAnimation()) return;
		ModelPart coat = coatOnTorso(clothesModel.body);
		if (coat == null) return;
		IPlayerBendModel bends = (IPlayerBendModel) clothesModel;
		((IPlayerLimbBend) (Object) coat).jojo_ripples$setBendBone(null, false);
		float lean = jojoPoseLean(wearer);
		if (Float.isNaN(lean)) {
			lean = bends.jojo_ripples$animMainBody().xRot + bends.jojo_ripples$animTorso().xRot;
		}
		hangFromLowerTorso(coat, bends.jojo_ripples$animTorsoBend(), lean);
	}

	private static float jojoPoseLean(@Nullable LivingEntity entity) {
		AnimFramePose pose = entity != null
				? ((AnimatedEntity) entity).jojo_ripples$getModelPose(AnimatedEntity.PoseType.FINAL) : null;
		return pose != null ? pose.jojoPoseLeanXRot : Float.NaN;
	}

	@Nullable
	private static ModelPart coatOnTorso(ModelPart part) {
		ModelPart coat = part.children.get("coat");
		if (coat != null && !samePivotAsParent(coat)) return coat;
		for (ModelPart child : part.children.values()) {
			if (samePivotAsParent(child)) {
				coat = coatOnTorso(child);
				if (coat != null) return coat;
			}
		}
		return null;
	}

	private static boolean samePivotAsParent(ModelPart part) {
		PartPose pose = part.getInitialPose();
		return pose.x == 0 && pose.y == 0 && pose.z == 0 && pose.xRot == 0 && pose.yRot == 0 && pose.zRot == 0;
	}

	public static void hangFromLowerTorso(ModelPart coat, ModelPart torsoBend, float leanXRot) {
		Quaternionf rotation = new Quaternionf().rotationZYX(coat.zRot, coat.yRot, coat.xRot - leanXRot);
		if (torsoBend.xRot != 0 || torsoBend.yRot != 0 || torsoBend.zRot != 0) {
			// the lower torso half: PlayerModelBends.drawBentCubes with the body's inverted bend
			Quaternionf lowerTorso = new Quaternionf().rotationZYX(torsoBend.zRot, torsoBend.yRot, -torsoBend.xRot);
			Vector3f pivot = lowerTorso.transform(new Vector3f(coat.x, coat.y - torsoBend.getInitialPose().y, coat.z));
			coat.x = torsoBend.x + pivot.x;
			coat.y = torsoBend.y + pivot.y;
			coat.z = torsoBend.z + pivot.z;
			rotation = lowerTorso.mul(rotation);
		}
		// the quaternion's own getEulerAnglesZYX gets the X angle wrong once Y or Z turn as well (JOML 1.10.5)
		Vector3f angles = new Matrix3f().set(rotation).getEulerAnglesZYX(new Vector3f());
		coat.xRot = angles.x;
		coat.yRot = angles.y;
		coat.zRot = angles.z;
	}

}
