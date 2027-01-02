package rotp.core.client.firstperson;

import javax.annotation.Nullable;

import rotp.core.client.entityanim.IHumanoidAnimModel;
import rotp.core.client.entityrender.RipplesPlayerRenderState;
import rotp.core.client.entityrender.RipplesPlayerRenderState.RipplesRenderStateExtensionMixin;
import rotp.core.compat.v1_21_4.renderstate.EntityRenderState;
import rotp.core.compat.v1_21_4.renderstate.HumanoidRenderState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

// TODO (1.16.5) render the layers in 1st person when the player is invisible
public interface FirstPersonModelLayer {
	void renderHandFirstPerson(HumanoidArm side, PoseStack poseStack, 
			MultiBufferSource buffer, int light, LivingEntity entity, 
			LivingEntityRenderer<?, ?> entityRenderer, float partialTick);

	static void defaultRender(HumanoidArm side, PoseStack poseStack, 
			MultiBufferSource buffer, int light, LivingEntity entity, 
			LivingEntityRenderer<?, ?> entityRenderer, 
			HumanoidModel<?> model, ResourceLocation texture, float partialTick) {
		defaultRender(side, poseStack, buffer, light, entity, entityRenderer, model, texture,
				partialTick, 0xFFFFFFFF);
	}

	static void defaultRender(HumanoidArm side, PoseStack poseStack, 
			MultiBufferSource buffer, int light, LivingEntity entity, 
			LivingEntityRenderer<?, ?> entityRenderer, 
			HumanoidModel<?> model, ResourceLocation texture,
			float partialTick, int color) {
		if (texture == null) return;
		defaultRender(side, poseStack, buffer, light, entity, model, RenderType.entityTranslucent(texture), partialTick, color);
	}

	static void defaultRender(HumanoidArm side, PoseStack poseStack,
			MultiBufferSource buffer, int light, LivingEntity entity,
			HumanoidModel<?> model, RenderType renderType,
			float partialTick, int color) {
		if (entity.isSpectator()) return;
		setupForFirstPersonRender(model, entity, partialTick);
		boolean ripplesAnimPlaying = model instanceof IHumanoidAnimModel animModel
				&& animModel.jojo_rippes$isPlayingAnimation();
		VertexConsumer vertexBuilder = buffer.getBuffer(renderType);
		renderArmAndOuter(model, side, poseStack, vertexBuilder, light, PlacedArm.overlay,
				color, ripplesAnimPlaying);
	}

	static boolean isRipplesAnimPlaying(HumanoidModel<?> model) {
		return model instanceof IHumanoidAnimModel animModel && animModel.jojo_rippes$isPlayingAnimation();
	}

	static void renderArmAndOuter(HumanoidModel<?> model, HumanoidArm side, PoseStack poseStack,
			VertexConsumer vertexBuilder, int light, int overlay, int color, boolean preserveCurrentPose) {
		ModelPart arm = getArm(model, side);
		if (!preserveCurrentPose) {
			arm.xRot = 0.0F;
		}
		arm.render(poseStack, vertexBuilder, light, overlay, color);

		if (model instanceof PlayerModel playerModel) {
			ModelPart armOuter = getArmOuter(playerModel, side);
			if (preserveCurrentPose) {
				armOuter.copyFrom(arm);
			}
			else {
				armOuter.xRot = 0.0F;
			}
			armOuter.render(poseStack, vertexBuilder, light, overlay, color);
		}
	}


	static ModelPart getArm(HumanoidModel<?> model, HumanoidArm side) {
		return side == HumanoidArm.LEFT ? model.leftArm : model.rightArm;
	}

	static ModelPart getArmOuter(PlayerModel<?> model, HumanoidArm side) {
		return side == HumanoidArm.LEFT ? model.leftSleeve : model.rightSleeve;
	}

	@SuppressWarnings("unchecked")
	static <T extends LivingEntity> void setupForFirstPersonRender(HumanoidModel<T> model, LivingEntity entity, float partialTick) {
		model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
		model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
		model.attackTime = 0.0F;
		model.crouching = false;
		model.swimAmount = 0.0F;
		resetForFirstPersonAnim(model);
		model.setupAnim((T) entity, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
		setupRipplesFirstPersonAnim(model, entity, partialTick);
		DrawnArm.pose(model);
	}

	static void resetForFirstPersonAnim(HumanoidModel<?> model) {
		if (model instanceof IHumanoidAnimModel) {
			EntityRenderState.resetPose(model);
		}
	}

	/**
	 * An animation of the body leaves the player's own hand alone, as vanilla draws it: neither the hand nor what lies on it
	 * moves with it. Somebody else through whose eyes the player looks has the hands of the animation.
	 */
	static void setupRipplesFirstPersonAnim(HumanoidModel<?> model, LivingEntity entity, float partialTick) {
		if (model instanceof IHumanoidAnimModel humanoidModel) {
			HumanoidRenderState renderState = new HumanoidRenderState();
			if (!PlacedArm.drawing && !(entity instanceof LocalPlayer)) {
				HumanoidRenderState.extractHumanoidRenderState(entity, renderState, partialTick);
				RipplesPlayerRenderState.extract(entity, renderState, ((RipplesRenderStateExtensionMixin) renderState).get(), partialTick);
			}
			humanoidModel.jojo_ripples$setupHumanoidAnim(renderState);
		}
	}

	/** The arm whose layers are drawn just now, as it was drawn: what the other hand holds may have turned it. */
	final class DrawnArm {
		@Nullable
		private static HumanoidArm side;
		private static PartPose pose = PartPose.ZERO;

		private DrawnArm() {}

		static void begin(HumanoidArm drawnSide, PartPose drawnPose) {
			side = drawnSide;
			pose = drawnPose;
		}

		static void end() {
			side = null;
		}

		private static void pose(HumanoidModel<?> model) {
			// an animation has posed the arm already, and with a scale, which a PartPose does not hold
			if (side == null || isRipplesAnimPlaying(model)) {
				return;
			}
			getArm(model, side).loadPose(pose);
			if (model instanceof PlayerModel<?> playerModel) {
				getArmOuter(playerModel, side).loadPose(pose);
			}
		}
	}

	/** An arm that its own renderer draws at a place of its own is straight, so an animation of the body must not bend its layers. */
	final class PlacedArm {
		static boolean drawing;
		/** The hurt tint the arm was drawn with: the layers over its skin flash with it, as they do on the body. */
		static int overlay = OverlayTexture.NO_OVERLAY;

		private PlacedArm() {}
	}
}
