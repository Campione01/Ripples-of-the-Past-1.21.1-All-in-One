package rotp.core.impl.powers.hamon.sunburst.client;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.render.SkinOverlays;
import rotp.core.client.firstperson.FirstPersonModelLayer;
import rotp.core.impl.powers.hamon.sunburst.client.CrackSheets.Pair;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/** The cracks of an undead body burnt open by its own Hamon and the light in them, on its skin; on what it wears: WornCracks. */
public final class SunburstLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> implements FirstPersonModelLayer {
	public SunburstLayer(RenderLayerParent<T, M> renderer) {
		super(renderer);
	}

	@Override
	public void render(PoseStack poseStack, MultiBufferSource buffers, int light, T entity, float limbSwing, float limbSwingAmount,
			float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
		SunburstVisual visual = SunburstVisual.of(entity);
		if (visual == null) {
			return;
		}
		M model = getParentModel();
		if (SunburstClientEvents.isDrawingLevel() && !ClientRenderCompatibility.isIrisShadowPass() && !EntityMaskPostEffect.isCapturePass()) {
			visual.keepPose(model, poseStack, partialTick);
		}
		if (!visual.isCracked() || entity.isInvisible()) {
			return;
		}
		Pair pictures = visual.sheets(getTextureLocation(entity)).skin();
		if (pictures != null) {
			model.renderToBuffer(poseStack, buffers.getBuffer(SkinOverlays.translucent(pictures.dark)), light, OverlayTexture.NO_OVERLAY);
			model.renderToBuffer(poseStack, buffers.getBuffer(SkinOverlays.glow(pictures.light)), LightTexture.FULL_BRIGHT,
					OverlayTexture.NO_OVERLAY);
		}
		visual.paintIfNew();
	}

	@Override
	public void renderHandFirstPerson(HumanoidArm side, PoseStack poseStack, MultiBufferSource buffers, int light, LivingEntity entity,
			LivingEntityRenderer<?, ?> renderer, float partialTick) {
		SunburstVisual visual = SunburstVisual.of(entity);
		if (visual == null || entity.isInvisible() || !(renderer.getModel() instanceof HumanoidModel<?> model)) {
			return;
		}
		if (visual.isCracked()) {
			Pair pictures = visual.sheets(texture(renderer, entity)).skin();
			if (pictures != null) {
				FirstPersonModelLayer.defaultRender(side, poseStack, buffers, light, entity, model, SkinOverlays.translucent(pictures.dark),
						partialTick, 0xFFFFFFFF);
				FirstPersonModelLayer.defaultRender(side, poseStack, buffers, LightTexture.FULL_BRIGHT, entity, model,
						SkinOverlays.glow(pictures.light), partialTick, 0xFFFFFFFF);
			}
			visual.paintIfNew();
		}
		SunburstClientEvents.keepHand(visual, side, poseStack, FirstPersonModelLayer.getArm(model, side));
	}

	@SuppressWarnings("unchecked")
	private static <E extends LivingEntity> ResourceLocation texture(LivingEntityRenderer<E, ?> renderer, LivingEntity entity) {
		return renderer.getTextureLocation((E) entity);
	}
}
