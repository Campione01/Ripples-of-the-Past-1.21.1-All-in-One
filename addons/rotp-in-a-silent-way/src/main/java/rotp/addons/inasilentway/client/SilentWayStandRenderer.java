package rotp.addons.inasilentway.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityrender.stand.HumanoidPart;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class SilentWayStandRenderer extends StandEntityRenderer<StandEntity, StandEntityRenderState,
        StandEntityModel<StandEntity, StandEntityRenderState>> {
    public SilentWayStandRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public StandEntityModel<StandEntity, StandEntityRenderState> createStandModel(LayerDefinition definition) {
        return new BodyModel(definition.bakeRoot());
    }

    /**
     * The rear tabard hangs beside the torso, not under it, so the core, which shows a Stand by its head, torso, arms and
     * legs, neither shows nor poses it.
     */
    private static final class BodyModel extends StandEntityModel<StandEntity, StandEntityRenderState> {
        private static final String REAR_TABARD = "tabard_back";
        // null on the core's stand_default, which is baked through this class when a skin has no model
        @Nullable
        private final ModelPart rearTabard;

        private BodyModel(ModelPart root) {
            super(root);
            rearTabard = ((Model_1_21_2plus) (Object) this).jojo_ripples$getAnyDescendantWithName(REAR_TABARD).orElse(null);
        }

        @Override
        public void setupAnim(StandEntityRenderState state) {
            super.setupAnim(state);
            showRearTabard(state);
            AnimFramePose pose = state.action.pose;
            AnimFramePose.ModelPartFrame frame = pose != null ? pose.getIfPresent(REAR_TABARD) : null;
            if (rearTabard != null && frame != null) {
                frame.apply(rearTabard, pose.blendWeight, false);
            }
        }

        @Override
        public void renderClassicSolidToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight,
                int packedOverlay, int color) {
            showRearTabard(RenderStateCrutches.currentStandEntityRenderState);
            super.renderClassicSolidToBuffer(poseStack, buffer, packedLight, packedOverlay, color);
        }

        @Override
        public void renderClassicLayerToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight,
                int packedOverlay, int color) {
            showRearTabard(RenderStateCrutches.currentStandEntityRenderState);
            super.renderClassicLayerToBuffer(poseStack, buffer, packedLight, packedOverlay, color);
        }

        private void showRearTabard(@Nullable StandEntityRenderState state) {
            if (state != null) {
                setVisible(rearTabard, HumanoidPart.contains(state.visibleParts, HumanoidPart.BODY));
            }
        }
    }
}
