package rotp.core.subsystems.soul.client;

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

/**
 * A living entity's model drawn alone, still and translucent, in a tint: its soul (SoulRenderer, SoulDescentFx), or its
 * body coming through as its soul lands. The pose is at the model's feet.
 */
final class SoulForm {
	/** The overlay a soul is drawn with: half lit, never the red of a hurt body. */
	static final int SOUL_OVERLAY = OverlayTexture.pack(OverlayTexture.u(0.5F), OverlayTexture.v(false));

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
		EntityModel model = livingRenderer.getModel();
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - yBodyRotation));
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.translate(0.0D, -1.501F, 0.0D);
		model.prepareMobModel(entity, 0, 0, partialTick);
		model.setupAnim(entity, 0, 0, entity.tickCount + partialTick, yHeadRotation - yBodyRotation, xRotation);
		RenderType renderType = RenderType.itemEntityTranslucentCull(livingRenderer.getTextureLocation(entity));
		model.renderToBuffer(poseStack, buffers.getBuffer(renderType), packedLight, overlay,
				tint & 0xFFFFFF | (int) (alpha * 255.0F) << 24);
		poseStack.popPose();
		return renderType;
	}
}
