package rotp.addons.ger.client.evolution;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.core.api.client.render.StandAuraFx;
import rotp.core.client.entityrender.ModelPartWithName;
import rotp.core.client.entityrender.ModelWithExtraFeatures;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.entityrender.stand.StandEntityRenderState.ObstructionRenderMode;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.powersystem.standpower.entity.StandEntity;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Drawn on the core Gold Experience renderer while its user evolves (DESIGN-ger-evo.md 5.2-5.4): records where the
 * posed model puts the wound, the bones and (from tick 100) the whole shell for the effects drawn elsewhere, and draws
 * the cracks over the model with its own UVs: a dark rim in the Stand's light, a glowing core at full brightness.
 */
public final class GerEvolutionCrackLayer extends net.minecraft.client.renderer.entity.layers.RenderLayer<
        StandEntity, StandEntityModel<StandEntity, StandEntityRenderState>> {
    private static final int AURA_COLOR = 0xFFD040;
    private static final int CAPTURE_SHELL_FROM = 100;
    private static final double MAX_WOUND_FROM_ENTITY = 2.5D;
    private static final ResourceLocation MISSING = ResourceLocation.withDefaultNamespace("missingno");
    @Nullable private static Set<String> crackBones;

    public GerEvolutionCrackLayer(net.minecraft.client.renderer.entity.RenderLayerParent<
            StandEntity, StandEntityModel<StandEntity, StandEntityRenderState>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, StandEntity entity,
            float walkAnimPos, float walkAnimSpeed, float partialTick, float ageInTicks, float netHeadYaw,
            float headPitch) {
        if (!(entity.getUser() instanceof Player user)) {
            return;
        }
        EvolutionView view = GerEvolutionClient.view(user.getId());
        if (view == null || !view.shows(entity.getId(), GerEvolutionClient.usersCurrentStand(user, entity))) {
            return;
        }
        StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
        StandEntityModel<StandEntity, StandEntityRenderState> model = getParentModel();
        float t = view.time(partialTick);
        capture(view, entity, model, poseStack, renderState, t);

        if (renderState == null || renderState.alpha <= 0.0F
                || renderState.isInvisibleToPlayer && !renderState.visibleForSpectator
                || renderState.obstructionRenderMode != ObstructionRenderMode.NONE) {
            return;
        }
        float fade = view.fade(partialTick);
        if (fade <= 0.0F || t < GerEvolutionTimeline.IMPACT) {
            return;
        }
        if (!view.ended() && t < GerEvolutionTimeline.SHATTER) {
            StandAuraFx.renderAura(entity, AURA_COLOR);
        }
        int stage = EvolutionCracks.stage(EvolutionCracks.reach(t));
        if (stage < 0) {
            return;
        }
        boolean ownSkin = renderState.skin != null && renderState.skin.isDefault;
        model.setupAnim(renderState);
        int rimAlpha = Mth.clamp(Math.round(255 * fade), 0, 255);
        model.renderToBuffer(poseStack, buffer.getBuffer(RenderType.entityTranslucent(
                EvolutionCracks.rim(stage, ownSkin))), packedLight, OverlayTexture.NO_OVERLAY,
                FastColor.ARGB32.color(rimAlpha, 255, 255, 255));
        // additive: the Stand's alpha and the pulse go into the colour, not the alpha
        float pulse = t >= GerEvolutionTimeline.SHATTER - 12 ? 1.0F
                : (1.0F + 0.15F * Mth.sin(t * (float) Math.PI / 20.0F)) / 1.15F;
        RenderType glow = RenderType.eyes(EvolutionCracks.glow(stage, ownSkin));
        model.renderToBuffer(poseStack, buffer.getBuffer(glow), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                grey(pulse * renderState.alpha * fade));
        if (t >= GerEvolutionTimeline.SHATTER - 12) {
            model.renderToBuffer(poseStack, buffer.getBuffer(glow), LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, grey(0.4F * renderState.alpha * fade));
        }
    }

    private static int grey(float value) {
        int c = Mth.clamp(Math.round(255 * value), 0, 255);
        return FastColor.ARGB32.color(255, c, c, c);
    }

    // What the effects drawn after the entities need from this frame's pose. A pass drawn from another point of view
    // (a shader pack's shadow pass comes before the main one) leaves the wound far from the entity and is not kept;
    // the main pass, drawn last, is what the frame's effects read.
    private static void capture(EvolutionView view, StandEntity entity,
            StandEntityModel<StandEntity, StandEntityRenderState> model, PoseStack poseStack,
            @Nullable StandEntityRenderState renderState, float t) {
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Matrix4f woundBone = bonePose(model, poseStack, EvolutionCracks.WOUND_BONE);
        if (woundBone == null) {
            return;
        }
        float[] w = EvolutionCracks.wound();
        Vector3f p = woundBone.transformPosition(w[0] / 16.0F, w[1] / 16.0F, w[2] / 16.0F, new Vector3f());
        Vec3 wound = camera.add(p.x(), p.y(), p.z());
        if (wound.distanceTo(entity.position()) > MAX_WOUND_FROM_ENTITY) {
            return;
        }
        view.standId = entity.getId();
        view.cameraAtCapture = camera;
        view.woundWorld = wound;
        if (t >= GerEvolutionTimeline.CRACKS && t < GerEvolutionTimeline.SHATTER) {
            for (String bone : crackBones()) {
                Matrix4f pose = bonePose(model, poseStack, bone);
                if (pose != null) {
                    view.bonePoses.put(bone, pose);
                }
            }
        }
        if (!view.ended() && (t >= CAPTURE_SHELL_FROM || view.preview)) {
            ResourceLocation texture = renderState != null && renderState.skin != null
                    ? renderState.skin.getStandTexture(MISSING) : MISSING;
            view.shell = ShellSnapshot.capture(model, poseStack, camera, texture);
        }
    }

    @Nullable
    private static Matrix4f bonePose(StandEntityModel<StandEntity, StandEntityRenderState> model, PoseStack poseStack,
            String bone) {
        ModelPartWithName[] path = ((ModelWithExtraFeatures) model).jojo_ripples$getPathToModelPart(bone);
        if (path == null) {
            return null;
        }
        poseStack.pushPose();
        try {
            for (ModelPartWithName part : path) {
                part.part().translateAndRotate(poseStack);
            }
            return new Matrix4f(poseStack.last().pose());
        }
        finally {
            poseStack.popPose();
        }
    }

    private static Set<String> crackBones() {
        if (crackBones == null) {
            Set<String> bones = new HashSet<>();
            for (EvolutionCracks.Point point : EvolutionCracks.points()) {
                bones.add(point.bone());
            }
            crackBones = Set.copyOf(bones);
        }
        return crackBones;
    }
}
