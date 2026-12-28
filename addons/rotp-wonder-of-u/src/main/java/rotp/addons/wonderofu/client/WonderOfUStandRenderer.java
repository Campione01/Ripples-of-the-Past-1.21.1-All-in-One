package rotp.addons.wonderofu.client;

import javax.annotation.Nullable;

import rotp.core.client.entityrender.stand.HumanoidPart;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;

import rotp.addons.wonderofu.entity.WonderOfUStandEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

public final class WonderOfUStandRenderer extends StandEntityRenderer<
        WonderOfUStandEntity,
        StandEntityRenderState,
        StandEntityModel<WonderOfUStandEntity, StandEntityRenderState>> {
    public WonderOfUStandRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public StandEntityModel<WonderOfUStandEntity, StandEntityRenderState>
            createStandModel(LayerDefinition definition) {
        return new CaneModel(definition.bakeRoot());
    }

    /** The cane is not drawn while the right fist, which has it, holds an item. */
    private static final class CaneModel extends StandEntityModel<
            WonderOfUStandEntity, StandEntityRenderState> {
        private static final String CANE = "stick";
        // null on the core's stand_default, which is baked through this class when a skin has no model
        @Nullable
        private final ModelPart cane;

        private CaneModel(ModelPart root) {
            super(root);
            cane = ((Model_1_21_2plus) (Object) this)
                    .jojo_ripples$getAnyDescendantWithName(CANE).orElse(null);
        }

        @Override
        public void setupAnim(StandEntityRenderState state) {
            super.setupAnim(state);
            showCane(state);
        }

        // the core shows every bone of the arms again before these two
        @Override
        public void renderClassicSolidToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight,
                int packedOverlay, int color) {
            showCane(RenderStateCrutches.currentStandEntityRenderState);
            super.renderClassicSolidToBuffer(poseStack, buffer, packedLight, packedOverlay, color);
        }

        @Override
        public void renderClassicLayerToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight,
                int packedOverlay, int color) {
            showCane(RenderStateCrutches.currentStandEntityRenderState);
            super.renderClassicLayerToBuffer(poseStack, buffer, packedLight, packedOverlay, color);
        }

        private void showCane(@Nullable StandEntityRenderState state) {
            if (state != null) {
                setVisible(cane, state.rightHandItem.isEmpty()
                        && HumanoidPart.contains(state.visibleParts, HumanoidPart.RIGHT_ARM));
            }
        }
    }
}
