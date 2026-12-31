package rotp.core.client.entityrender.stand;

import rotp.core.client.entityrender.stand.StandEntityRenderState.ObstructionRenderMode;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

public class StandClassicObstructionLayer<
			T extends StandEntity,
			S extends StandEntityRenderState,
			M extends StandEntityModel<T, S>>
		extends RenderLayer<T, M> {
	private final StandEntityRenderer<T, S, M> entityRenderer;

	public StandClassicObstructionLayer(StandEntityRenderer<T, S, M> entityRenderer) {
		super(entityRenderer);
		this.entityRenderer = entityRenderer;
	}

	@SuppressWarnings("unchecked")
	@Override
	public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
			T entity, float walkAnimPos, float walkAnimSpeed, float partialTick,
			float ticks, float headYRotation, float headXRotation) {
		if (!(RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState currentState)
				|| currentState.obstructionRenderMode != ObstructionRenderMode.CLASSIC_OUTLINE) {
			return;
		}

		S renderState = (S) currentState;
		M model = getParentModel();
		renderClassicOutline(poseStack, bufferSource, packedLight, entity, partialTick, renderState, model);

		renderState.obstructionRenderMode = ObstructionRenderMode.CLASSIC_ARMS_ONLY;
		model.setVisibleParts(renderState, renderState.classicSolidParts);
		if (renderState.classicSolidParts.length > 0) {
			VertexConsumer vertexConsumer = bufferSource.getBuffer(entityRenderer.classicSolidRenderType(entity));
			model.renderClassicSolidToBuffer(poseStack, vertexConsumer, packedLight,
					entityRenderer.getPackedOverlay(entity, partialTick), entityRenderer.classicSolidColor(entity));
		}
	}

	private void renderClassicOutline(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
			T entity, float partialTick, S renderState, M model) {
		model.setVisibleParts(renderState, renderState.classicOutlineParts);
		if (renderState.classicOutlineParts.length > 0) {
			VertexConsumer outlineConsumer = bufferSource.getBuffer(entityRenderer.classicOutlineRenderType(entity, renderState));
			model.renderClassicLayerToBuffer(poseStack, outlineConsumer, packedLight,
					entityRenderer.getPackedOverlay(entity, partialTick), -1);
		}
		entityRenderer.renderClassicOutlineLayers(poseStack, bufferSource, packedLight, entity, renderState);
	}
}
