package rotp.addons.tusk.client.render.nail;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.act1.Act2DrillAura;
import rotp.addons.tusk.client.act1.GoldenSpinEffects;
import rotp.addons.tusk.client.act1.NailColors;
import rotp.addons.tusk.client.act1.SpinningNailModel;
import rotp.addons.tusk.client.hole.Act3HoleClient;
import rotp.addons.tusk.entity.HoleBodyEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.SurfacePath;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.HoleSurfaceFrame;

/** The user's arm, then torso, coming out of the piloted hole (0.8.0 HoleBodyRenderer). */
public final class HoleBodyRenderer extends EntityRenderer<HoleBodyEntity> {
    private final PlayerModel<AbstractClientPlayer> normal;
    private final PlayerModel<AbstractClientPlayer> slim;
    private final SpinningNailModel nails = new SpinningNailModel();
    private final Act2DrillAura aura = new Act2DrillAura();

    public HoleBodyRenderer(EntityRendererProvider.Context context) {
        super(context);
        normal = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    @Override
    public ResourceLocation getTextureLocation(HoleBodyEntity body) {
        return body.owner() instanceof AbstractClientPlayer player ? player.getSkin().texture()
                : DefaultPlayerSkin.getDefaultTexture();
    }

    @Override
    public Vec3 getRenderOffset(HoleBodyEntity body, float partial) {
        NailHoleEntity hole = body.hole();
        return hole == null ? Vec3.ZERO : hole.getPosition(partial).subtract(body.getPosition(partial));
    }

    @Override
    public boolean shouldRender(HoleBodyEntity body, Frustum frustum, double x, double y, double z) {
        return body.owner() == Minecraft.getInstance().player && Act3HoleClient.firstPerson()
                || super.shouldRender(body, frustum, x, y, z);
    }

    @Override
    public void render(HoleBodyEntity body, float yaw, float partial, PoseStack stack, MultiBufferSource buffers,
            int light) {
        if (!(body.owner() instanceof AbstractClientPlayer player) || !player.isAlive() || player.isInvisible()) {
            return;
        }
        TuskState state = TuskAddon.state(player);
        if (state == null || !state.holes().active() || state.holes().isWarping()) {
            return;
        }
        PlayerModel<AbstractClientPlayer> m = player.getSkin().model() == PlayerSkin.Model.SLIM ? slim : normal;
        m.young = false;
        m.riding = false;
        m.crouching = false;
        m.attackTime = 0.0F;
        for (ModelPart part : new ModelPart[] {m.head, m.hat, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg,
                m.jacket, m.rightSleeve, m.leftSleeve, m.rightPants, m.leftPants}) {
            part.resetPose();
            part.visible = true;
        }
        float pitch = (float) -Math.asin(Mth.clamp(body.look().dot(SurfacePath.normal(body.normal())), -1.0, 1.0));
        float emergence = Act3HoleClient.upperEmergence(player, partial);
        boolean upper = body.stage() == 2 && emergence > 0.0F;
        boolean local = player == Minecraft.getInstance().player && Act3HoleClient.controlling(player)
                && Act3HoleClient.firstPerson();
        m.head.xRot = pitch;
        m.rightArm.xRot = m.leftArm.xRot = (float) (-Math.PI / 2) + pitch;
        if (!upper) {
            m.rightArm.setPos(0.0F, 0.0F, 0.0F);
            if (!local) {
                m.rightArm.xRot -= 0.4F;
            }
        }
        if (state.getShotTicks() > 0) {
            ModelPart arm = state.getFiringArm() == HumanoidArm.RIGHT ? m.rightArm : m.leftArm;
            arm.xRot -= 0.12F * (state.getShotTicks() - partial) / 10.0F;
        }
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.head.visible = m.body.visible = upper && !local;
        m.hat.visible = m.head.visible && player.isModelPartShown(PlayerModelPart.HAT);
        m.jacket.visible = m.body.visible && player.isModelPartShown(PlayerModelPart.JACKET);
        m.leftArm.visible = upper;
        m.rightSleeve.visible = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        m.leftSleeve.visible = upper && player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        m.rightLeg.visible = m.leftLeg.visible = m.rightPants.visible = m.leftPants.visible = false;

        stack.pushPose();
        Vec3 root = new Vec3(0.0, upper ? 0.75 : 0.15, 0.0);
        Quaternionf renderFrame = new Quaternionf(body.frame());
        if (local && !upper) {
            Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            NailHoleEntity hole = body.hole();
            Vec3 origin = hole == null ? body.getPosition(partial) : hole.getPosition(partial);
            Vec3 tip = camera.getPosition()
                    .add(new Vec3(camera.getLookVector()).scale(0.3))
                    .add(new Vec3(camera.getLeftVector()).scale(-0.3))
                    .add(new Vec3(camera.getUpVector()).scale(-0.32));
            renderFrame.set(camera.rotation());
            m.rightArm.xRot -= pitch;
            m.rightSleeve.copyFrom(m.rightArm);
            root = HoleSurfaceFrame.rotate(new Quaternionf(renderFrame).conjugate(), tip.subtract(origin));
        }
        stack.mulPose(renderFrame);
        float appear = upper ? Math.max(0.02F, emergence) : 1.0F;
        stack.scale(appear, appear, appear);
        stack.translate(root.x, root.y, root.z);
        stack.scale(1.0F, -1.0F, -1.0F);
        float tint = player.hurtTime > 0 ? 0.6F : 1.0F;
        m.renderToBuffer(stack, buffers.getBuffer(RenderType.entityTranslucent(getTextureLocation(body))), light,
                OverlayTexture.NO_OVERLAY, NailColors.argb(1.0F, tint, tint, 1.0F));
        float ticks = player.tickCount + partial;
        for (boolean right : new boolean[] {true, false}) {
            if (!right && !upper) {
                continue;
            }
            stack.pushPose();
            (right ? m.rightArm : m.leftArm).translateAndRotate(stack);
            boolean firing = right == (state.getFiringArm() == HumanoidArm.RIGHT);
            if (state.isCharging() && state.getChargeTicks() >= 35 && state.getNailCount() > 0 && firing) {
                int finger = state.nextAct2Slot() % 5;
                float x = finger == 4 ? (right ? 0.095F : -0.09F)
                        : (right ? -0.125F + 0.055F * (3 - finger) : 0.13F - 0.055F * (3 - finger));
                GoldenSpinEffects.armRings(stack, buffers, ticks, x, finger == 4 ? -0.08F : -0.145F,
                        right ? -0.0625F : 0.0625F);
            }
            if (state.getNailCount() > 0 && firing) {
                stack.pushPose();
                stack.translate(right ? -0.15 : -0.05, local ? -0.5 : -0.7, 0.0);
                stack.scale(0.8F, 0.8F, 0.8F);
                aura.render(stack, buffers, ticks);
                stack.popPose();
            }
            stack.mulPose(Axis.XP.rotationDegrees(90.0F));
            stack.translate(right ? -0.125 : 0.13, -0.145, -0.6);
            int base = right == (player.getMainArm() == HumanoidArm.RIGHT) ? 0 : 5;
            for (int i = 0; i < 4; i++) {
                finger(stack, buffers, ticks, 4 - i, base + 3 - i, player, state, local);
                stack.translate(right ? 0.055 : -0.055, 0.0, 0.0);
            }
            stack.mulPose(Axis.ZP.rotationDegrees(90.0F));
            stack.translate(0.065, 0.0, 0.0);
            finger(stack, buffers, ticks, 0, base + 4, player, state, local);
            stack.popPose();
        }
        stack.popPose();
    }

    private void finger(PoseStack stack, MultiBufferSource buffers, float ticks, int finger, int slot,
            AbstractClientPlayer player, TuskState state, boolean firstPerson) {
        if (!state.isNailReady(slot)) {
            return;
        }
        boolean charging = slot == state.getVisualNailSlot() && state.isCharging();
        stack.pushPose();
        float scale = SpinningNailModel.fingerScale(firstPerson, charging, state.getChargeTicks());
        stack.scale(scale, scale, scale);
        nails.renderDrillNail(stack, buffers, ticks, finger, player, slot, charging, state.getChargeTicks(),
                charging && state.getChargeTicks() >= 35);
        stack.popPose();
    }
}
