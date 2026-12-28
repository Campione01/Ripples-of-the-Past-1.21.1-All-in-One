package rotp.addons.tusk.client.act1;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientState;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.MountedExecutionAnimation;
import rotp.addons.tusk.util.NailAirSlashMotion;
import rotp.core.client.firstperson.FirstPersonRender;

/** The first-person arms with their nails (0.8.0 Act1HandModel). */
public class Act1HandModel extends HierarchicalModel<LivingEntity> {
    private final ModelPart root;
    private final ModelPart transform;
    private final ModelPart rightForm;
    private final ModelPart leftForm;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final boolean slim;
    private final SpinningNailModel nails = new SpinningNailModel();
    private final Act2DrillAura drillAura = new Act2DrillAura();
    private final Vector3f animationCache = new Vector3f();
    private boolean firstHandRight;
    private float otherHandTime;

    public Act1HandModel(boolean slim) {
        this.slim = slim;
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition tr = mesh.getRoot().addOrReplaceChild("transform", CubeListBuilder.create(),
                PartPose.offsetAndRotation(0.0F, 2.0F, 0.0F, -1.6144F, 0.0F, 0.0F));
        PartDefinition rf = tr.addOrReplaceChild("rform", CubeListBuilder.create(),
                PartPose.offsetAndRotation(-6.0F, 0.0F, 0.0F, -2.1226F, 1.0385F, -2.2938F));
        PartDefinition lf = tr.addOrReplaceChild("lform", CubeListBuilder.create(),
                PartPose.offsetAndRotation(6.0F, 0.0F, 0.0F, -2.1226F, -1.0385F, 2.2938F));
        float width = slim ? 3.0F : 4.0F;
        PartDefinition ra = rf.addOrReplaceChild("right_arm",
                CubeListBuilder.create().texOffs(40, 16).addBox(-3.0F, -2.0F, -2.0F, width, 12.0F, 4.0F),
                PartPose.offset(1.0F, 0.0F, 0.0F));
        ra.addOrReplaceChild("sleeve", CubeListBuilder.create().texOffs(40, 32)
                .addBox(-3.0F, -2.0F, -2.0F, width, 12.0F, 4.0F, new CubeDeformation(0.24F)), PartPose.ZERO);
        PartDefinition la = lf.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(32, 48)
                .addBox(slim ? 0.0F : -1.0F, -2.0F, -2.0F, width, 12.0F, 4.0F), PartPose.offset(-1.0F, 0.0F, 0.0F));
        la.addOrReplaceChild("sleeve", CubeListBuilder.create().texOffs(slim ? 49 : 48, 48)
                .addBox(slim ? 0.0F : -1.0F, -2.0F, -2.0F, width, 12.0F, 4.0F, new CubeDeformation(0.24F)),
                PartPose.ZERO);
        root = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        transform = root.getChild("transform");
        rightForm = transform.getChild("rform");
        leftForm = transform.getChild("lform");
        rightArm = rightForm.getChild("right_arm");
        leftArm = leftForm.getChild("left_arm");
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch) {
    }

    public void renderHands(AbstractClientPlayer player, TuskState state, float partial, PoseStack stack,
            MultiBufferSource buffers, int light) {
        root.getAllParts().forEach(ModelPart::resetPose);
        AnimationDefinition anim = Act1Animations.Shooting;
        float time = 0.0F;
        float ticks = player.tickCount + partial;
        boolean right = state.getFiringArm() == HumanoidArm.RIGHT;
        boolean burst = state.usesBothHands();
        if (!burst) {
            firstHandRight = right;
            otherHandTime = ticks;
        }
        boolean both = burst || state.isNailLeaping() || state.isShockwaving();
        rightForm.visible = right || both;
        leftForm.visible = !right || both;
        if (state.isNailLeaping()) {
            anim = Act1Animations.Launch;
            time = state.getNailLeapTicks() + partial;
        } else if (state.isShockwaving()) {
            anim = Act1Animations.Shockwave;
            time = state.getShockTicks() + partial;
        } else if (state.getShotTicks() > 0) {
            anim = burst ? (right ? Act1Animations.FireBothLeft : Act1Animations.FireBothRight)
                    : Act1Animations.Shoot;
            time = 10 - state.getShotTicks() + partial;
        } else if (burst) {
            anim = firstHandRight ? Act1Animations.RaiseLeft : Act1Animations.RaiseRight;
            time = Math.min(4.0F, ticks - otherHandTime);
        }
        boolean slashing = NailAirSlashEffects.active(player);
        if (slashing) {
            anim = Act1Animations.Shooting;
            time = 0.0F;
        }
        KeyframeAnimations.animate(this, anim, (long) (Math.max(0.0F, time) * 50.0F), 1.0F, animationCache);
        if (slashing) {
            boolean airRight = NailAirSlashEffects.arm(player) == HumanoidArm.RIGHT;
            rightForm.visible = airRight;
            leftForm.visible = !airRight;
            NailAirSlashArmPose.first(transform, airRight ? rightForm : leftForm, airRight ? rightArm : leftArm,
                    airRight, NailAirSlashEffects.charged(player), state.airThrowTicks(), partial);
        }
        TuskEntity mounted = TuskClientState.act4Stand(player);
        if (mounted != null && mounted.getNailPhase() == 6 && player.isPassenger()) {
            float p = Math.min(1.0F, (mounted.getNailTicks() + partial) / 16.0F);
            rightForm.visible = leftForm.visible = true;
            rightForm.xRot -= 0.45F * (float) Math.sin(p * Math.PI);
            rightForm.yRot += 0.25F;
            leftForm.xRot += 0.5F;
            leftForm.zRot -= 0.35F;
        }
        if (mounted != null && mounted.isExecuting()) {
            float w = MountedExecutionAnimation.at(mounted.getExecutionTicks(partial)).weight();
            rightForm.visible = true;
            leftForm.visible = false;
            rightForm.xRot -= 0.15F * w;
            rightForm.yRot += 0.18F * w;
            leftForm.xRot += 0.65F * w;
            leftForm.yRot -= 0.3F * w;
            leftForm.zRot -= 0.4F * w;
        }
        rightArm.getChild("sleeve").visible = FirstPersonRender.showsOuterSleeve(player, HumanoidArm.RIGHT);
        leftArm.getChild("sleeve").visible = FirstPersonRender.showsOuterSleeve(player, HumanoidArm.LEFT);
        float tint = player.hurtTime > 0 ? 0.6F : 1.0F;
        int color = NailColors.argb(1.0F, tint, tint, 1.0F);
        root.render(stack, buffers.getBuffer(RenderType.entityTranslucent(player.getSkin().texture())), light,
                OverlayTexture.NO_OVERLAY, color);
        if (rightForm.visible) {
            renderLayers(stack, buffers, light, color, true, player, partial);
            renderNails(stack, buffers, true, ticks, player, state);
        }
        if (leftForm.visible) {
            renderLayers(stack, buffers, light, color, false, player, partial);
            renderNails(stack, buffers, false, ticks, player, state);
        }
    }

    /** A worn sleeve and the other arm layers. The slim arm's box lies a pixel outwards of the player model's. */
    private void renderLayers(PoseStack stack, MultiBufferSource buffers, int light, int color, boolean right,
            AbstractClientPlayer player, float partial) {
        stack.pushPose();
        transform.translateAndRotate(stack);
        (right ? rightForm : leftForm).translateAndRotate(stack);
        (right ? rightArm : leftArm).translateAndRotate(stack);
        if (slim) {
            stack.translate(right ? -0.0625F : 0.0625F, 0.0F, 0.0F);
        }
        FirstPersonRender.renderLayersOnArm(player, stack, buffers, light,
                right ? HumanoidArm.RIGHT : HumanoidArm.LEFT, partial, OverlayTexture.NO_OVERLAY, color, true);
        stack.popPose();
    }

    private void renderNails(PoseStack stack, MultiBufferSource buffers, boolean right, float ticks,
            AbstractClientPlayer player, TuskState state) {
        stack.pushPose();
        transform.translateAndRotate(stack);
        (right ? rightForm : leftForm).translateAndRotate(stack);
        (right ? rightArm : leftArm).translateAndRotate(stack);
        boolean act1 = state.getAct() == TuskAddon.ACT_1;
        boolean nailsOut = state.getNailCount() > 0 || state.isExecutionCharging();
        if (!state.isShockwaving() && !state.isNailLeaping() && (!NailAirSlashEffects.active(player)
                || right != (NailAirSlashEffects.arm(player) == HumanoidArm.RIGHT))) {
            if (!act1 && state.isCharging() && state.getChargeTicks() >= 35
                    && right == (state.getFiringArm() == HumanoidArm.RIGHT) && nailsOut) {
                int finger = state.getVisualNailSlot() % 5;
                GoldenSpinEffects.armRings(stack, buffers, ticks, (right ? -1 : 1) * (finger == 4 ? 0.1F : 0.2F),
                        finger == 4 ? -0.15F : 0.1F - 0.075F * (3 - finger), right ? -0.0625F : 0.0625F);
            }
            if (!act1 && nailsOut) {
                stack.pushPose();
                stack.translate(right ? -0.2 : 0.0, -0.8, 0.0);
                stack.scale(0.9F, 0.9F, 0.9F);
                drillAura.render(stack, buffers, ticks);
                stack.popPose();
            }
            stack.translate(right ? -0.2 : 0.2, 0.6, 0.1);
            stack.mulPose(Axis.ZP.rotationDegrees(right ? -90.0F : 90.0F));
            int base = state.isExecutionCharging() ? (right ? 0 : 5)
                    : (right == (player.getMainArm() == HumanoidArm.RIGHT) ? 0 : 5);
            for (int i = 4; i >= 1; i--) {
                nails.renderFinger(stack, buffers, ticks, i, base + i - 1, player, state, true);
                stack.translate(0.0, 0.0, -0.075);
            }
            stack.mulPose(Axis.XP.rotationDegrees(90.0F));
            stack.translate(0.0, 0.05, -0.1);
            nails.renderFinger(stack, buffers, ticks, 5, base + 4, player, state, true);
        } else {
            int mask = state.airThrowTicks() > 0 ? state.airThrowMask()
                    : NailAirSlashMotion.readyMask(player, state, right ? HumanoidArm.RIGHT : HumanoidArm.LEFT);
            if (!act1 && mask != 0) {
                stack.pushPose();
                stack.translate(right ? -0.2 : 0.0, -0.8, 0.0);
                stack.scale(0.9F, 0.9F, 0.9F);
                drillAura.render(stack, buffers, ticks);
                stack.popPose();
            }
            NailAirSlashEffects.firstPersonHand(stack, buffers, nails, ticks, state.getAct(), mask, right);
        }
        stack.popPose();
    }
}
