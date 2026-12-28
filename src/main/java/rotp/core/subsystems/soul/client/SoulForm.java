package rotp.core.subsystems.soul.client;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulAscensionMotion.Pose;
import rotp.core.util.mod.LogOnce;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/**
 * A living entity's model drawn alone and translucent, in a tint: its soul (SoulRenderer, SoulDescentFx), or its body
 * coming through as its soul lands. The pose is at the model's feet, the size and the model's age and stance as its own
 * renderer draws it standing, so that the body coming through meets the body drawn after. An ascending soul takes a pose
 * (SoulAscensionMotion.Pose) instead of standing still.
 */
final class SoulForm {
	/** The overlay a soul is drawn with: half lit, never the red of a hurt body. */
	static final int SOUL_OVERLAY = OverlayTexture.pack(OverlayTexture.u(0.5F), OverlayTexture.v(false));
	// the renderer's own scale (a player's 0.9375, a slime's size), protected in LivingEntityRenderer; null if not found
	@Nullable
	private static final Method RENDERER_SCALE = rendererScale();

	private SoulForm() {}

	/** The pose a soul takes, by whether its model is a humanoid one. */
	@FunctionalInterface
	interface Posing {
		Pose pose(boolean humanoid);
	}

	/** Standing still. @return the render type drawn into, null when the entity has no living model */
	@Nullable
	static RenderType draw(LivingEntity entity, float yBodyRotation, float yHeadRotation, float xRotation, float partialTick,
			PoseStack poseStack, MultiBufferSource buffers, int packedLight, int overlay, int tint, float alpha) {
		return draw(entity, yBodyRotation, yHeadRotation - yBodyRotation, xRotation, partialTick, poseStack, buffers,
				packedLight, overlay, tint, alpha, null);
	}

	/** In a pose, its body facing {@code yBodyRotation}. @return as standing still */
	@Nullable
	static RenderType draw(LivingEntity entity, float yBodyRotation, float partialTick, PoseStack poseStack,
			MultiBufferSource buffers, int packedLight, int overlay, int tint, float alpha, Posing posing) {
		return draw(entity, yBodyRotation, 0.0F, 0.0F, partialTick, poseStack, buffers, packedLight, overlay, tint, alpha,
				posing);
	}

	@Nullable
	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static RenderType draw(LivingEntity entity, float yBodyRotation, float headYaw, float headPitch,
			float partialTick, PoseStack poseStack, MultiBufferSource buffers, int packedLight, int overlay, int tint,
			float alpha, @Nullable Posing posing) {
		EntityRenderer rendererRaw = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
		if (!(rendererRaw instanceof LivingEntityRenderer livingRenderer)) {
			return null;
		}
		// the model is the renderer's own, shared by every entity it draws: set as its render sets it, then put back
		EntityModel model = livingRenderer.getModel();
		boolean young = model.young;
		boolean riding = model.riding;
		float attackTime = model.attackTime;
		model.young = entity.isBaby();
		model.riding = false;
		model.attackTime = 0.0F;
		HumanoidModel<?> humanoid = model instanceof HumanoidModel<?> limbs ? limbs : null;
		Pose pose = posing != null ? posing.pose(humanoid != null) : null;
		Joints joints = pose != null && humanoid != null ? new Joints(humanoid) : null;
		poseStack.pushPose();
		try {
			poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - yBodyRotation));
			if (pose != null) {
				float pivot = humanoid == null ? entity.getBbHeight() * 0.5F
						: SoulAscensionMotion.HUMANOID_PIVOT * entity.getScale() * (entity.isBaby() ? 0.5F : 1.0F);
				lean(poseStack, pose, pivot);
			}
			float scale = entity.getScale();
			poseStack.scale(scale, scale, scale);
			poseStack.scale(-1.0F, -1.0F, 1.0F);
			rendererScale(livingRenderer, entity, poseStack, partialTick);
			poseStack.translate(0.0D, -1.501F, 0.0D);
			model.prepareMobModel(entity, 0, 0, partialTick);
			model.setupAnim(entity, 0, 0, entity.tickCount + partialTick, pose != null ? pose.headYaw() : headYaw,
					pose != null ? pose.headPitch() : headPitch);
			if (joints != null) {
				joints.take(pose);
			}
			RenderType renderType = RenderType.itemEntityTranslucentCull(livingRenderer.getTextureLocation(entity));
			model.renderToBuffer(poseStack, buffers.getBuffer(renderType), packedLight, overlay,
					tint & 0xFFFFFF | (int) (alpha * 255.0F) << 24);
			SoulPackLate.keepForm(livingRenderer.getTextureLocation(entity), form -> model.renderToBuffer(poseStack, form,
					packedLight, overlay, tint & 0xFFFFFF | (int) (alpha * 255.0F) << 24));
			return renderType;
		}
		finally {
			poseStack.popPose();
			model.young = young;
			model.riding = riding;
			model.attackTime = attackTime;
			if (joints != null) {
				joints.restore();
			}
		}
	}

	/** Leans and rolls the whole model about {@code pivot} over its feet, before the model's own axes are set. */
	static void lean(PoseStack poseStack, Pose pose, float pivot) {
		poseStack.translate(0.0F, pose.bob() + pivot, 0.0F);
		poseStack.mulPose(Axis.XP.rotationDegrees(-pose.lean()));
		poseStack.mulPose(Axis.ZP.rotationDegrees(pose.roll()));
		poseStack.translate(0.0F, -pivot, 0.0F);
	}

	/**
	 * A humanoid model's joints: held as they stand before a soul poses them, and put back after, since every entity of
	 * the renderer is drawn with the one model and not all of it is set again for each.
	 */
	static final class Joints {
		private final HumanoidModel<?> model;
		private final boolean crouching;
		private final List<ModelPart> parts = new ArrayList<>();
		private final List<PartPose> poses = new ArrayList<>();
		private final List<float[]> scales = new ArrayList<>();

		Joints(HumanoidModel<?> model) {
			this.model = model;
			this.crouching = model.crouching;
			hold(model.head, model.hat, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg);
			if (model instanceof PlayerModel<?> player) {
				hold(player.jacket, player.rightSleeve, player.leftSleeve, player.rightPants, player.leftPants);
			}
			// the last player drawn may have been sneaking, which setupAnim would bend the body by
			model.crouching = false;
		}

		private void hold(ModelPart... held) {
			for (ModelPart part : held) {
				parts.add(part);
				poses.add(part.storePose());
				scales.add(new float[] {part.xScale, part.yScale, part.zScale});
			}
		}

		/** Sets every joint after the model's own setupAnim, the outer layers with them. */
		void take(Pose pose) {
			turn(model.head, pose.headPitch(), pose.headYaw(), 0.0F);
			turn(model.body, 0.0F, 0.0F, 0.0F);
			turn(model.rightArm, pose.rightArmX(), pose.rightArmY(), pose.rightArmZ());
			turn(model.leftArm, pose.leftArmX(), pose.leftArmY(), pose.leftArmZ());
			turn(model.rightLeg, pose.rightLegX(), 0.0F, pose.rightLegZ());
			turn(model.leftLeg, pose.leftLegX(), 0.0F, pose.leftLegZ());
			model.hat.copyFrom(model.head);
			if (model instanceof PlayerModel<?> player) {
				player.jacket.copyFrom(player.body);
				player.rightSleeve.copyFrom(player.rightArm);
				player.leftSleeve.copyFrom(player.leftArm);
				player.rightPants.copyFrom(player.rightLeg);
				player.leftPants.copyFrom(player.leftLeg);
			}
		}

		private static void turn(ModelPart part, float xDegrees, float yDegrees, float zDegrees) {
			part.setRotation(xDegrees * Mth.DEG_TO_RAD, yDegrees * Mth.DEG_TO_RAD, zDegrees * Mth.DEG_TO_RAD);
		}

		void restore() {
			model.crouching = crouching;
			for (int i = 0; i < parts.size(); i++) {
				ModelPart part = parts.get(i);
				part.loadPose(poses.get(i));
				float[] scale = scales.get(i);
				part.xScale = scale[0];
				part.yScale = scale[1];
				part.zScale = scale[2];
			}
		}
	}

	@Nullable
	private static Method rendererScale() {
		try {
			return ObfuscationReflectionHelper.findMethod(LivingEntityRenderer.class, "scale", LivingEntity.class,
					PoseStack.class, float.class);
		}
		catch (ObfuscationReflectionHelper.UnableToFindMethodException notFound) {
			LogOnce.warn(JojoMod.getLogger(), null, "LivingEntityRenderer.scale was not found; soul forms keep the default scale", notFound);
			return null;
		}
	}

	private static void rendererScale(LivingEntityRenderer<?, ?> renderer, LivingEntity entity, PoseStack poseStack,
			float partialTick) {
		if (RENDERER_SCALE == null) {
			return;
		}
		try {
			RENDERER_SCALE.invoke(renderer, entity, poseStack, partialTick);
		}
		catch (ReflectiveOperationException failed) {
			// the form keeps the entity's own scale
		}
	}
}
