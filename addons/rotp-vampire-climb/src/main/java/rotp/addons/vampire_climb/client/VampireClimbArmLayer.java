package rotp.addons.vampire_climb.client;

import java.util.function.BooleanSupplier;

import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.api.client.render.FirstPersonPostArmLayers;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import org.joml.Matrix4f;

import rotp.addons.vampire_climb.VampireClimbAddon;
import rotp.addons.vampire_climb.ability.VampireWallClimbAbility;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;

public final class VampireClimbArmLayer {
    private VampireClimbArmLayer() {}

    public static void render(
            FirstPersonPostArmLayers.Context arm) {
        if (!(arm.entity() instanceof AbstractClientPlayer player)
                || player != Minecraft.getInstance().player
                || player.isSpectator()
                || player.isInvisible()
                || arm.placedElsewhere()
                || arm.handSide() != player.getMainArm()
                || !player.getMainHandItem().isEmpty()
                || !player.getOffhandItem().isEmpty()
                || !showsClimbingArm(
                        isWallClimbing(player),
                        isClimbSelected(),
                        posesUser(player, LivingComponentAction.getCurEntityAction(player))
                                || posesUser(player, LivingComponentAction.getCurEntityAction(player, PowerClass.STAND)),
                        () -> AddonPlayerAnimations.resolve(player, arm.partialTick()) != null)) {
            return;
        }

        float attack = player.getAttackAnim(arm.partialTick());
        boolean offSwing =
                player.swingingArm == InteractionHand.OFF_HAND;
        PoseStack poseStack = arm.poseStack();
        poseStack.pushPose();
        toOffHandArm(
                poseStack,
                arm.handSide(),
                offSwing ? 0.0F : attack,
                offSwing ? attack : 0.0F);
        arm.renderOtherArm();
        poseStack.popPose();
    }

    /**
     * 1.16 drew the free off hand where vanilla draws a bare arm on that side. The context stands at the main arm's
     * place, so that is undone and the off side's is taken. Both arms keep the main arm's equip offset, which the
     * context does not give.
     */
    static void toOffHandArm(
            PoseStack poseStack,
            HumanoidArm mainArm,
            float mainSwing,
            float offSwing) {
        PoseStack main = new PoseStack();
        vanillaArm(main, mainArm, mainSwing);
        poseStack.mulPose(
                main.last().pose().invert(new Matrix4f()));
        vanillaArm(poseStack, mainArm.getOpposite(), offSwing);
    }

    /** ItemInHandRenderer.renderPlayerArm up to the arm draw, without the equip offset. */
    private static void vanillaArm(
            PoseStack poseStack,
            HumanoidArm side,
            float swingProgress) {
        float f = side != HumanoidArm.LEFT ? 1.0F : -1.0F;
        float f1 = Mth.sqrt(swingProgress);
        float f2 = -0.3F * Mth.sin(f1 * (float) Math.PI);
        float f3 = 0.4F * Mth.sin(f1 * (float) (Math.PI * 2));
        float f4 = -0.4F * Mth.sin(swingProgress * (float) Math.PI);
        poseStack.translate(
                f * (f2 + 0.64000005F),
                f3 + -0.6F,
                f4 + -0.71999997F);
        poseStack.mulPose(Axis.YP.rotationDegrees(f * 45.0F));
        float f5 = Mth.sin(
                swingProgress * swingProgress * (float) Math.PI);
        float f6 = Mth.sin(f1 * (float) Math.PI);
        poseStack.mulPose(Axis.YP.rotationDegrees(f * f6 * 70.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(f * f5 * -20.0F));
        poseStack.translate(f * -1.0F, 3.6F, 3.5F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(f * 120.0F));
        poseStack.mulPose(Axis.XP.rotationDegrees(200.0F));
        poseStack.mulPose(Axis.YP.rotationDegrees(f * -135.0F));
        poseStack.translate(f * 5.6F, 0.0F, 0.0F);
    }

    /**
     * 1.16 drew the free off hand whenever the climb was selected in the shown HUD; a running climb counts as selected.
     * The context cannot tell the vanilla hand pass from a renderer that has vanilla draw this arm at another place, so the
     * arm keeps off while another add-on poses the player (the Chocolate Disco bracer press), and a climb that is only
     * selected keeps off while another action poses the user, as the climbing arm takes that pose.
     * Some add-on pose providers keep state per call, so they are asked last.
     */
    static boolean showsClimbingArm(
            boolean climbing,
            boolean selected,
            boolean actionPosesUser,
            BooleanSupplier addonPosesUser) {
        return (climbing || selected && !actionPosesUser)
                && !addonPosesUser.getAsBoolean();
    }

    private static boolean isClimbSelected() {
        PowerHud.AbilityHud hud = PowerHud.abilityHUDInstance;
        return hud != null
                && hud.isAbilitySelected(VampireClimbAddon.ABILITY_NAME);
    }

    private static boolean posesUser(
            AbstractClientPlayer player,
            EntityActionInstance action) {
        return action != null
                && !action.isOver()
                && !(action.ability instanceof VampireWallClimbAbility)
                && action.getPerformer() == player;
    }

    /** A climb the client still holds after the server ended it does not count: the climb must be able to go on now. */
    static boolean isWallClimbing(
            AbstractClientPlayer player) {
        EntityActionInstance action =
                LivingComponentAction.getCurEntityAction(player);
        return action != null
                && !action.isOver()
                && action.ability
                        instanceof VampireWallClimbAbility climb
                && climb.canContinueAction(action);
    }
}
