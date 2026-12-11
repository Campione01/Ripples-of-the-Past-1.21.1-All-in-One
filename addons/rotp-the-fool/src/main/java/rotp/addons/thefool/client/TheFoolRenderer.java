package rotp.addons.thefool.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import rotp.addons.thefool.TheFoolEntity;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;

/** The donor's rig on the core's skeleton; the sand glider on its back shows only while its user glides (TheFoolModel). */
public final class TheFoolRenderer extends StandEntityRenderer<TheFoolEntity, TheFoolRenderer.State, TheFoolRenderer.Model> {
    public TheFoolRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TheFoolEntity entity, State renderState, float partialTick) {
        super.extractRenderState(entity, renderState, partialTick);
        renderState.gliding = entity.isGliding();
    }

    @Override
    public Model createStandModel(LayerDefinition definition) {
        return new Model(definition.bakeRoot());
    }

    public static final class State extends StandEntityRenderState {
        public boolean gliding;
    }

    public static class Model extends StandEntityModel<TheFoolEntity, State> {
        private final ModelPart glider;

        Model(ModelPart root) {
            super(root);
            glider = ((Model_1_21_2plus) this).jojo_ripples$getAnyDescendantWithName("glider").orElse(null);
        }

        @Override
        public void setupAnim(State state) {
            super.setupAnim(state);
            if (glider != null) {
                glider.visible = glider.visible && state.gliding;
            }
        }
    }
}
