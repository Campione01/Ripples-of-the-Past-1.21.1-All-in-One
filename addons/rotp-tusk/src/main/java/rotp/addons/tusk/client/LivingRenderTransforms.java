package rotp.addons.tusk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.client.breach.BreachDefenderPlacement;
import rotp.addons.tusk.client.hole.HoleRecallVisuals;
import rotp.addons.tusk.client.spin.InfiniteSpinVisuals;

/**
 * Tusk's whole-entity moves of a living render (the breach defender's place, the recall warp, the spin and the prone
 * fall), applied inside the one pose scope ExactExecutionSkinMixin opens around LivingEntityRenderer.render and closes
 * in a finally. RenderLivingEvent.Pre/Post pairs cannot do this: a later Pre listener that cancels skips the Post.
 */
public final class LivingRenderTransforms {
    private LivingRenderTransforms() {}

    /** World-space moves first, then the turns about the entity's own origin. */
    public static void apply(LivingEntity entity, float partial, PoseStack pose) {
        BreachDefenderPlacement.place(entity, partial, pose);
        HoleRecallVisuals.place(entity, partial, pose);
        InfiniteSpinVisuals.place(entity, partial, pose);
    }

    /** Pops whatever the render left above {@code depth}: also a Pre listener's push whose Post never came. */
    public static void restore(PoseStack pose, int depth) {
        while (pose.poseStack.size() > depth && pose.poseStack.size() > 1) {
            pose.popPose();
        }
    }
}
