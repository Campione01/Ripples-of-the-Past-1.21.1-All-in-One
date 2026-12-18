package rotp.core.subsystems.soul.client;

import java.lang.reflect.Method;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/**
 * A living entity's model drawn alone, still and translucent, in a tint: its soul (SoulRenderer, SoulDescentFx), or its
 * body coming through as its soul lands. The pose is at the model's feet, the size and the model's age and stance as its
 * own renderer draws it standing, so that the body coming through meets the body drawn after.
 */
final class SoulForm {
	/** The overlay a soul is drawn with: half lit, never the red of a hurt body. */
	static final int SOUL_OVERLAY = OverlayTexture.pack(OverlayTexture.u(0.5F), OverlayTexture.v(false));
	// the renderer's own scale (a player's 0.9375, a slime's size), protected in LivingEntityRenderer; null if not found
	@Nullable
	private static final Method RENDERER_SCALE = rendererScale();

	private SoulForm() {}

	/** @return the render type drawn into, null when the entity has no living model */
	@Nullable
	@SuppressWarnings({ "rawtypes", "unchecked" })
	static RenderType draw(LivingEntity entity, float yBodyRotation, float yHeadRotation, float xRotation, float partialTick,
			PoseStack poseStack, MultiBufferSource buffers, int packedLight, int overlay, int tint, float alpha) {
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
		poseStack.pushPose();
		try {
			poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - yBodyRotation));
			float scale = entity.getScale();
			poseStack.scale(scale, scale, scale);
			poseStack.scale(-1.0F, -1.0F, 1.0F);
			rendererScale(livingRenderer, entity, poseStack, partialTick);
			poseStack.translate(0.0D, -1.501F, 0.0D);
			model.prepareMobModel(entity, 0, 0, partialTick);
			model.setupAnim(entity, 0, 0, entity.tickCount + partialTick, yHeadRotation - yBodyRotation, xRotation);
			RenderType renderType = RenderType.itemEntityTranslucentCull(livingRenderer.getTextureLocation(entity));
			model.renderToBuffer(poseStack, buffers.getBuffer(renderType), packedLight, overlay,
					tint & 0xFFFFFF | (int) (alpha * 255.0F) << 24);
			return renderType;
		}
		finally {
			poseStack.popPose();
			model.young = young;
			model.riding = riding;
			model.attackTime = attackTime;
		}
	}

	@Nullable
	private static Method rendererScale() {
		try {
			return ObfuscationReflectionHelper.findMethod(LivingEntityRenderer.class, "scale", LivingEntity.class,
					PoseStack.class, float.class);
		}
		catch (RuntimeException notFound) {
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
