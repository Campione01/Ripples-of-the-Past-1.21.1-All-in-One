package rotp.addons.bnrwk.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import rotp.addons.bnrwk.entity.BnrwkStandEntity;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;

public final class BnrwkStandRenderer extends
        StandEntityRenderer<BnrwkStandEntity, StandEntityRenderState, BnrwkStandRenderer.Model> {

    public BnrwkStandRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public Model createStandModel(LayerDefinition definition) {
        return new Model(definition.bakeRoot());
    }

    /** The donor's rig is a plain 1.16 HumanoidStandModel: its elbow and knee joints turn half as far as the limb below. */
    public static final class Model extends StandEntityModel<BnrwkStandEntity, StandEntityRenderState> {
        private final ModelPart[][] joints;

        Model(ModelPart root) {
            super(root);
            Model_1_21_2plus model = (Model_1_21_2plus) (Object) this;
            String[][] names = {{"left_arm_joint", "left_arm_bend"}, {"right_arm_joint", "right_arm_bend"},
                    {"left_leg_joint", "left_leg_bend"}, {"right_leg_joint", "right_leg_bend"}};
            joints = new ModelPart[names.length][];
            for (int i = 0; i < names.length; i++) {
                joints[i] = new ModelPart[] {
                        model.jojo_ripples$getAnyDescendantWithName(names[i][0]).orElse(null),
                        model.jojo_ripples$getAnyDescendantWithName(names[i][1]).orElse(null)};
            }
        }

        @Override
        public void setupAnim(StandEntityRenderState state) {
            super.setupAnim(state);
            for (ModelPart[] pair : joints) {
                ModelPart joint = pair[0];
                ModelPart limb = pair[1];
                // a core clip that keys the joint itself keeps its own angles
                if (joint != null && limb != null && joint.xRot == 0 && joint.yRot == 0 && joint.zRot == 0) {
                    joint.xRot = limb.xRot / 2.0F;
                    joint.yRot = limb.yRot / 2.0F;
                    joint.zRot = limb.zRot / 2.0F;
                }
            }
        }
    }
}
