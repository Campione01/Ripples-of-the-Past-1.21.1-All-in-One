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
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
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
import rotp.addons.tusk.state.HoleControl;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.HoleSurfaceFrame;
import rotp.core.api.client.render.BodyPartLayers;
import rotp.core.client.util.functions.ClientUtil;

/** The user's arm, then torso, coming out of the piloted hole (0.8.0 HoleBodyRenderer). */
public final class HoleBodyRenderer extends EntityRenderer<HoleBodyEntity> {
    private final PlayerModel<AbstractClientPlayer> normal;
    private final PlayerModel<AbstractClientPlayer> slim;
    private final SpinningNailModel nails = new SpinningNailModel();
    private final Act2DrillAura aura = new Act2DrillAura();
    private final HoleBodyPose poses = new HoleBodyPose();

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
        return hole == null ? Vec3.ZERO : hole.getPosition(ClientUtil.partialTick(hole)).subtract(body.getPosition(partial));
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
        HoleBodyPose.Pose pose = pose(body, player, state, partial);
        float pitch = pose.pitch();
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
        m.hat.visible = m.head.visible && BodyPartLayers.showsOuterLayer(player, BodyPartLayers.Part.HEAD);
        m.jacket.visible = m.body.visible && BodyPartLayers.showsOuterLayer(player, BodyPartLayers.Part.BODY);
        m.leftArm.visible = upper;
        m.rightSleeve.visible = BodyPartLayers.showsOuterLayer(player, BodyPartLayers.Part.RIGHT_ARM, local);
        m.leftSleeve.visible = upper && BodyPartLayers.showsOuterLayer(player, BodyPartLayers.Part.LEFT_ARM, local);
        m.rightLeg.visible = m.leftLeg.visible = m.rightPants.visible = m.leftPants.visible = false;

        stack.pushPose();
        Vec3 root = new Vec3(0.0, upper ? 0.75 : 0.15, 0.0);
        Quaternionf renderFrame = pose.frame();
        if (local && !upper) {
            Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            NailHoleEntity hole = body.hole();
            Vec3 origin = hole == null ? body.getPosition(partial) : hole.getPosition(ClientUtil.partialTick(hole));
            Vec3 tip = camera.getPosition()
                    .add(new Vec3(camera.getLookVector()).scale(0.3))
                    .add(new Vec3(camera.getLeftVector()).scale(-0.3))
                    .add(new Vec3(camera.getUpVector()).scale(-0.32));
            renderFrame = HoleBodyPose.cameraFrame(camera.rotation());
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
        int color = NailColors.argb(1.0F, tint, tint, 1.0F);
        m.renderToBuffer(stack, buffers.getBuffer(RenderType.entityTranslucent(getTextureLocation(body))), light,
                OverlayTexture.NO_OVERLAY, color);
        layers(player, BodyPartLayers.Part.BODY, m.body, stack, buffers, light, color, partial, local);
        layers(player, BodyPartLayers.Part.HEAD, m.head, stack, buffers, light, color, partial, local);
        layers(player, BodyPartLayers.Part.RIGHT_ARM, m.rightArm, stack, buffers, light, color, partial, local);
        layers(player, BodyPartLayers.Part.LEFT_ARM, m.leftArm, stack, buffers, light, color, partial, local);
        float ticks = player.tickCount + partial;
        for (boolean right : new boolean[] {true, false}) {
            if (!right && !upper) {
                continue;
            }
            stack.pushPose();
            (right ? m.rightArm : m.leftArm).translateAndRotate(stack);
            boolean firing = right == (state.getFiringArm() == HumanoidArm.RIGHT);
            if (state.isCharging() && state.getChargeTicks() >= 35 && state.getNailCount() > 0 && firing) {
                int finger = state.getVisualNailSlot() % 5;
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
                nails.renderFinger(stack, buffers, ticks, 4 - i, base + 3 - i, player, state, local);
                stack.translate(right ? 0.055 : -0.055, 0.0, 0.0);
            }
            stack.mulPose(Axis.ZP.rotationDegrees(90.0F));
            stack.translate(0.065, 0.0, 0.0);
            nails.renderFinger(stack, buffers, ticks, 0, base + 4, player, state, local);
            stack.popPose();
        }
        stack.popPose();
    }

    /**
     * The clothes the player wears on a part that is out of the hole, and the other arm layers on an arm.
     *
     * @param local whether it is the pilot's own first-person view of his arms
     */
    private static void layers(AbstractClientPlayer player, BodyPartLayers.Part part, ModelPart own, PoseStack stack,
            MultiBufferSource buffers, int light, int color, float partial, boolean local) {
        if (!own.visible) {
            return;
        }
        stack.pushPose();
        own.translateAndRotate(stack);
        BodyPartLayers.render(player, part, stack, buffers, light, OverlayTexture.NO_OVERLAY, color, partial, local);
        stack.popPose();
    }

    /** The pilot draws its own body from this frame's look; another player's body eases between synced ticks. */
    private HoleBodyPose.Pose pose(HoleBodyEntity body, AbstractClientPlayer player, TuskState state, float partial) {
        if (player == Minecraft.getInstance().player) {
            HoleControl control = state.holes();
            NailHoleEntity hole = control.hole();
            Direction normal = hole != null ? hole.getSurfaceNormal() : body.normal();
            return HoleBodyPose.pilot(normal, control.look(), control.forward(), body.frame());
        }
        return poses.eased(body.getId(), body.tickCount, body.level().getGameTime(), body.frame(),
                HoleBodyPose.pitch(body.look(), body.normal()), partial);
    }
}
