package rotp.addons.tusk.client.act1;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientState;
import rotp.addons.tusk.client.execution.ExecutionVisuals;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.NailAirSlashMotion;
import rotp.core.api.client.render.BodyJoints;

/** The nails on the fingers in third person (0.8.0 TuskNailLayer). */
public class TuskNailLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private final SpinningNailModel nails = new SpinningNailModel();
    private final Act2DrillAura drillAura = new Act2DrillAura();

    public TuskNailLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack stack, MultiBufferSource buffers, int light, AbstractClientPlayer player,
            float limbSwing, float limbSwingAmount, float partial, float ticks, float netHeadYaw, float headPitch) {
        if (!TuskClientState.enabled(player)) {
            return;
        }
        TuskState state = TuskAddon.state(player);
        if (state == null || state.holes().active()) {
            return;
        }
        boolean drill = state.getAct() != TuskAddon.ACT_1;
        boolean golden = drill && state.isCharging() && state.getChargeTicks() >= 35;
        boolean slashing = NailAirSlashEffects.active(player);
        HumanoidArm slashArm = slashing ? NailAirSlashEffects.arm(player) : null;
        for (boolean right : new boolean[] {true, false}) {
            stack.pushPose();
            ModelPart arm = right ? getParentModel().rightArm : getParentModel().leftArm;
            if (!ExecutionVisuals.forearm(arm, right, stack)) {
                BodyJoints.toChest(getParentModel(), stack);
                arm.translateAndRotate(stack);
                BodyJoints.belowElbow(getParentModel(), right ? HumanoidArm.RIGHT : HumanoidArm.LEFT, stack);
            }
            boolean firing = right == (state.getFiringArm() == HumanoidArm.RIGHT);
            boolean nailsOut = state.getNailCount() > 0 || state.isExecutionCharging();
            if (!state.isShockwaving() && !state.isNailLeaping()
                    && (!slashing || right != (slashArm == HumanoidArm.RIGHT))) {
                if (golden && nailsOut && firing) {
                    int finger = state.getVisualNailSlot() % 5;
                    float x = finger == 4 ? (right ? 0.095F : -0.09F)
                            : (right ? -0.125F + 0.055F * (3 - finger) : 0.13F - 0.055F * (3 - finger));
                    GoldenSpinEffects.armRings(stack, buffers, ticks, x, finger == 4 ? -0.08F : -0.145F,
                            right ? -0.0625F : 0.0625F);
                }
                if (drill && nailsOut && firing) {
                    stack.pushPose();
                    stack.translate(right ? -0.15 : -0.05, -0.7, 0.0);
                    stack.scale(0.8F, 0.8F, 0.8F);
                    drillAura.render(stack, buffers, ticks);
                    stack.popPose();
                }
                stack.mulPose(Axis.XP.rotationDegrees(90.0F));
                stack.translate(right ? -0.125 : 0.13, -0.145, -0.6);
                int base = state.isExecutionCharging() ? (right ? 0 : 5)
                        : (right == (player.getMainArm() == HumanoidArm.RIGHT) ? 0 : 5);
                for (int i = 0; i < 4; i++) {
                    nails.renderFinger(stack, buffers, ticks, 4 - i, base + 3 - i, player, state, false);
                    stack.translate(right ? 0.055 : -0.055, 0.0, 0.0);
                }
                stack.mulPose(Axis.ZP.rotationDegrees(90.0F));
                stack.translate(0.065, 0.0, 0.0);
                nails.renderFinger(stack, buffers, ticks, 0, base + 4, player, state, false);
            } else {
                int mask = state.airThrowTicks() > 0 ? state.airThrowMask()
                        : NailAirSlashMotion.readyMask(player, state, right ? HumanoidArm.RIGHT : HumanoidArm.LEFT);
                if (drill && mask != 0) {
                    stack.pushPose();
                    stack.translate(right ? -0.15 : -0.05, -0.7, 0.0);
                    stack.scale(0.8F, 0.8F, 0.8F);
                    drillAura.render(stack, buffers, ticks);
                    stack.popPose();
                }
                if (!right) {
                    stack.scale(-1.0F, 1.0F, 1.0F);
                }
                NailAirSlashEffects.hand(stack, buffers, nails, ticks, state.getAct(), mask);
            }
            stack.popPose();
        }
    }
}
