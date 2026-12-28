package rotp.addons.spicegirl.client;

import com.mojang.blaze3d.vertex.PoseStack;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;

import rotp.addons.spicegirl.entity.SpiceGirlStandEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.phys.Vec3;

public final class SpiceGirlStandModel extends StandEntityModel<
        SpiceGirlStandEntity, StandEntityRenderState> {
    static final float SUMMON_ANIMATION_TICKS = 20.0F;

    private final ModelPart torso;
    private final PoseStack neck = new PoseStack();

    public SpiceGirlStandModel(ModelPart root) {
        super(root);
        torso = body_rot.getChild("body").getChild("torso");
    }

    @Override
    public void setupAnim(StandEntityRenderState state) {
        super.setupAnim(state);
        anchorHead(neck, head, torso, torso_bend, torso_no_arms);
    }

    // The head and torso are siblings so the head can look independently. The top of
    // the chest moves around the waist. Use its final pivot after clip blending and
    // motion tilt, replacing the partial head translations in the elastic clips.
    static void anchorHead(PoseStack neck, ModelPart head, ModelPart torso, ModelPart bend, ModelPart chest) {
        neck.setIdentity();
        torso.translateAndRotate(neck);
        bend.translateAndRotate(neck);
        chest.translateAndRotate(neck);
        var pose = neck.last().pose();
        head.setPos(pose.m30() * 16, pose.m31() * 16, pose.m32() * 16);
    }

    @Override
    public Vec3 prepareMotionTilt(
            SpiceGirlStandEntity entity, float partialTick) {
        return suppressMotionTilt(entity.tickCount, partialTick)
                ? Vec3.ZERO
                : super.prepareMotionTilt(entity, partialTick);
    }

    static boolean suppressMotionTilt(
            int tickCount, float partialTick) {
        return tickCount + partialTick <= SUMMON_ANIMATION_TICKS;
    }
}
