package rotp.addons.wired.client;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityanim.IHumanoidAnimModel;
import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityanim.playerbend.PlayerModelBends;

final class WiredRigHead extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    WiredRigHead(PlayerRenderer renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack stack, MultiBufferSource buffers, int light,
            AbstractClientPlayer player, float swing, float amount, float partialTick,
            float age, float yaw, float pitch) {
        WiredRigMotion motion = WiredRigMotion.forPlayer(player);
        if (motion == null || WiredRig.parts == null || !ClientGlobals.canSeeStands
                || player.isSpectator() || !getParentModel().head.visible) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = getParentModel();
        ModelPart anchor = motion.mouth ? WiredRig.parts.mouth() : WiredRig.parts.winch();
        ModelPart drum = anchor.getChild("drum");
        drum.xRot = motion.rotation(partialTick);
        float open = motion.opening(partialTick);
        stack.pushPose();
        try {
            if (model instanceof IHumanoidAnimModel anim && anim.jojo_rippes$isPlayingAnimation()
                    && model instanceof IPlayerBendModel bends) {
                // This is the same body/torso/torso_bend chain used by renderWithBends.
                PlayerModelBends.repositionCloak(model, bends, stack);
            }
            model.head.translateAndRotate(stack);
            if (motion.mouth) {
                ModelPart jaw = anchor.getChild("jaw_lower");
                jaw.xRot = 22.0F * open * Mth.DEG_TO_RAD;
                jaw.getChild("hook_left").visible = motion.leftSeated;
                jaw.getChild("hook_right").visible = motion.rightSeated;
                drawChin(stack, buffers, light, player, jaw);
            }
            anchor.render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(WiredRig.MOUTH)),
                    light, OverlayTexture.NO_OVERLAY);
            WiredRigWire.capture(player, outlet(stack, drum, 1), outlet(stack, drum, -1));
        }
        finally {
            stack.popPose();
        }
    }

    private void drawChin(PoseStack stack, MultiBufferSource buffers, int light,
            AbstractClientPlayer player, ModelPart jaw) {
        ModelPart skin = jaw.getChild("jaw_skin");
        stack.pushPose();
        try {
            jaw.translateAndRotate(stack);
            skin.visible = true;
            skin.render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(player.getSkin().texture())),
                    light, OverlayTexture.NO_OVERLAY);
        }
        finally {
            skin.visible = false;
            stack.popPose();
        }
    }

    // The two guides meet the front of the square spool as it turns.
    private static Vec3 outlet(PoseStack stack, ModelPart drum, int side) {
        float radius = 0.75F / Math.max(Math.abs(Mth.cos(drum.xRot)), Math.abs(Mth.sin(drum.xRot)));
        return new Vec3(stack.last().pose().transformPosition(
                side / 16.0F, drum.y / 16.0F, (drum.z - radius) / 16.0F, new Vector3f()));
    }
}
