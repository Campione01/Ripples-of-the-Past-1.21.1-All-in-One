package rotp.core.client.entityrender.stand;

import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.powersystem.standpower.entity.StandEntity;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;

/**
 * While a Stand begins or ends to fade in the view, its body takes away from the arms behind it what does not show of them
 * yet ({@link StandViewFade#armsThroughBody}); drawn apart, they would come up through it at once.
 */
final class StandViewVeilLayer<
				T extends StandEntity,
				S extends StandEntityRenderState,
				M extends StandEntityModel<T, S>>
		extends RenderLayer<T, M> {
	private final StandEntityRenderer<T, S, M> renderer;

	@SuppressWarnings("unchecked")
	StandViewVeilLayer(RenderLayerParent<T, M> renderer) {
		super(renderer);
		this.renderer = (StandEntityRenderer<T, S, M>) renderer;
	}

	@SuppressWarnings("unchecked")
	@Override
	public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, T entity,
			float walkAnimPos, float walkAnimSpeed, float partialTick,
			float ticks, float headYRotation, float headXRotation) {
		S renderState = (S) RenderStateCrutches.currentStandEntityRenderState;
		if (renderState == null || !renderState.drawsArmsAlone || renderState.armsThroughBody >= 1.0F) {
			return;
		}
		M model = getParentModel();
		HumanoidPart[] arms = renderState.visibleParts;
		renderState.drawsArmsAlone = false;
		renderState.visibleParts = renderState.veilParts;
		try {
			model.setupAnim(renderState);
			model.renderClassicLayerToBuffer(poseStack,
					buffer.getBuffer(ModRenderTypes.standViewVeil(renderer.getTextureLocation(renderState))),
					packedLight, OverlayTexture.NO_OVERLAY,
					FastColor.ARGB32.color(FastColor.as8BitChannel(1.0F - renderState.armsThroughBody), 0xFFFFFF));
		}
		finally {
			renderState.drawsArmsAlone = true;
			renderState.visibleParts = arms;
			model.setupAnim(renderState);
		}
	}
}
