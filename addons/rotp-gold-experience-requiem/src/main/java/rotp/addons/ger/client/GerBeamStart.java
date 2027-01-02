package rotp.addons.ger.client;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.ger.ability.GerLifeShotAbility;
import rotp.addons.ger.entity.GerBeamEntity;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimatedEntity;
import rotp.core.client.entityrender.ModelUtil;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Where a Life Shot's beam is drawn from: the end of the raised arm, as this client draws it. The server reckons from the
 * Stand's eyes ({@link GerBeamEntity#position()}), and what the beam hits goes by that alone.
 */
final class GerBeamStart {
    static final String FOREARM = "right_arm_bend";
    /** In blocks from the elbow to the end of the hand: six pixels in every look of hers. */
    static final Vec3 HAND_END = new Vec3(0.0D, -6.0D / 16.0D, 0.0D);
    /** Of GameRenderer's hand pass, whatever the player's own field of view is. */
    private static final double HAND_FOV_DEGREES = 70.0D;

    private GerBeamStart() {}

    /**
     * In the world. It stays with the fist while the Stand holds the shot's pose, and where the fist was last after that:
     * the arm goes down before the beam has faded.
     */
    static Vec3 of(GerBeamEntity beam, float partialTick) {
        StandEntity stand = GerVisuals.standOf(beam.level(), beam.getOwnerUuid());
        if (stand != null && stand.getCurStandAction() instanceof GerLifeShotAbility.LifeShotAction
                && !GerRtzPackAccess.inShadowPass()) {
            Vec3 fist = fist(stand, ClientUtil.partialTickOfOther(stand, partialTick));
            if (fist != null) {
                beam.setDrawnFrom(fist);
            }
        }
        Vec3 drawnFrom = beam.getDrawnFrom();
        return drawnFrom != null && liesBeforeEnd(drawnFrom, beam) ? drawnFrom : beam.position();
    }

    // An arm that reaches past the first thing in its way would shoot backwards.
    private static boolean liesBeforeEnd(Vec3 start, GerBeamEntity beam) {
        Vec3 way = beam.getEnd().subtract(beam.position());
        return beam.getEnd().subtract(start).dot(way) > 0.0D;
    }

    @Nullable
    private static Vec3 fist(StandEntity stand, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.getMainCamera();
        if (camera.getEntity() == stand && !camera.isDetached()) {
            return fistInOwnView(stand, camera, partialTick);
        }
        Vec3 fromFeet = ModelUtil.getModelPartPos(stand, FOREARM, HAND_END);
        if (fromFeet == null) {
            return null;
        }
        float bodyYaw = Mth.rotLerp(partialTick, stand.yBodyRotO, stand.yBodyRot);
        return new Vec3(Mth.lerp(partialTick, stand.xOld, stand.getX()),
                Mth.lerp(partialTick, stand.yOld, stand.getY()),
                Mth.lerp(partialTick, stand.zOld, stand.getZ()))
                .add(minecraft.getEntityRenderDispatcher().getRenderer(stand).getRenderOffset(stand, partialTick))
                .add(fromFeet.yRot(-bodyYaw * Mth.DEG_TO_RAD));
    }

    // Seen with the Stand's own eyes its arms are drawn like a player's hands (StandEntityRenderer.setupFirstPersonRotations):
    // without the look's scale and in the hand's field of view. The same place on the screen, in the world's.
    @Nullable
    private static Vec3 fistInOwnView(StandEntity stand, Camera camera, float partialTick) {
        AnimFramePose pose = ((AnimatedEntity) stand).jojo_ripples$getModelPose(AnimatedEntity.PoseType.FINAL);
        EntityModel<?> model = ModelUtil.getEntityModel(stand);
        Vec3 fromFeet = pose != null && model != null ? ModelUtil.getModelPartPos(model, pose, FOREARM, HAND_END) : null;
        if (fromFeet == null) {
            return null;
        }
        fromFeet = fromFeet.scale(stand.getScale());
        float pitch = Mth.lerp(partialTick, stand.xRotO, stand.getXRot());
        Vec3 inHandView = new Vec3(-fromFeet.x, fromFeet.y - stand.getEyeHeight(), -fromFeet.z).xRot(-pitch * Mth.DEG_TO_RAD);
        double wider = 1.0D / (RenderSystem.getProjectionMatrix().m11() * Math.tan(Math.toRadians(HAND_FOV_DEGREES / 2.0D)));
        Vector3f inView = new Vector3f((float) (inHandView.x * wider), (float) (inHandView.y * wider), (float) inHandView.z);
        return camera.getPosition().add(new Vec3(inView.rotate(camera.rotation())));
    }
}
