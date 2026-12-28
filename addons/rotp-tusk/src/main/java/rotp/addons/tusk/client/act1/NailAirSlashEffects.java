package rotp.addons.tusk.client.act1;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskClientState;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.client.fx.TuskRenderTypes;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.NailAirSlashMotion;

public final class NailAirSlashEffects {
    private static final String SLASH = "tusk_nail_air_slash";
    private static final String CHARGE = "tusk_nail_air_slash_charge";
    private static final float CELL = PixelFx.gridFor(NailAirSlashMotion.ringRadius(1.0F));
    private static final int OUTER = 0x3380FF;
    private static final int CORE = 0x7FC2F9;
    private static final int HIGHLIGHT = 0xB8E8FF;
    private static final Vector3f ORIGIN = new Vector3f();
    private static final Vector3f U = new Vector3f(1, 0, 0);
    private static final Vector3f V = new Vector3f(0, 1, 0);

    public static boolean charged(LivingEntity player) {
        return TuskClientState.performing(player, CHARGE);
    }

    @Nullable
    public static HumanoidArm arm(LivingEntity player) {
        TuskState state = TuskAddon.state(player);
        if (state == null) {
            return null;
        }
        return state.airThrowTicks() > 0 ? state.airThrowArm() : NailAirSlashMotion.arm(player, state);
    }

    public static boolean active(LivingEntity player) {
        TuskState state = TuskAddon.state(player);
        return state != null && TuskClientState.enabled(player) && state.getAct() < TuskAddon.ACT_4
                && (TuskClientState.performing(player, SLASH) || charged(player) || state.airThrowTicks() > 0);
    }

    public static void hand(PoseStack stack, MultiBufferSource buffers, SpinningNailModel nails, float time, int act,
            int mask) {
        RenderType glow = TuskRenderTypes.glow();
        for (int finger = 0; finger < 5; finger++) {
            if ((mask & 1 << finger) == 0) {
                continue;
            }
            stack.pushPose();
            emitterPose(stack, finger);
            rings(stack, buffers.getBuffer(glow), time, finger);
            nailPose(stack, finger, time, act);
            nails.renderNail(stack, buffers, time, finger, act != TuskAddon.ACT_1, false, false);
            stack.popPose();
        }
    }

    public static void firstPersonHand(PoseStack stack, MultiBufferSource buffers, SpinningNailModel nails,
            float time, int act, int mask, boolean right) {
        RenderType glow = TuskRenderTypes.glow();
        for (int finger = 0; finger < 5; finger++) {
            if ((mask & 1 << finger) == 0) {
                continue;
            }
            stack.pushPose();
            firstPersonEmitterPose(stack, finger, right);
            rings(stack, buffers.getBuffer(glow), time, finger);
            nailPose(stack, finger, time, act);
            nails.renderNail(stack, buffers, time, finger, act != TuskAddon.ACT_1, false, false);
            stack.popPose();
        }
    }

    public static void firstPersonEmitterPose(PoseStack stack, int finger, boolean right) {
        if (finger == 4) {
            stack.translate(right ? -0.1 : 0.1, 0.6, -0.15);
        } else {
            stack.translate(right ? -0.2 : 0.2, 0.6, 0.1 - finger * 0.075);
            stack.mulPose(Axis.YP.rotationDegrees(right ? 90.0F : -90.0F));
        }
    }

    public static void emitterPose(PoseStack stack, int finger) {
        if (finger == 4) {
            stack.translate(0.1, 0.53, -0.01);
            stack.mulPose(Axis.YP.rotationDegrees(-90.0F));
        } else {
            stack.translate(-0.15 + finger * 0.055, 0.6, -0.13);
        }
    }

    private static void rings(PoseStack stack, VertexConsumer consumer, float time, int finger) {
        for (int ring = 0; ring < 4; ring++) {
            ring(stack, consumer, time, finger, ring);
        }
    }

    /**
     * 0.8.0's expanding ring, two arcs of 150 degrees with gaps, redrawn on a pixel grid: a two-cell outer tier and
     * a one-cell core, the brightest tier on the core's inner edge; the fade steps in quarters.
     */
    public static void ring(PoseStack stack, VertexConsumer consumer, float time, int finger, int ring) {
        float p = NailAirSlashMotion.ringProgress(ring, finger, time);
        float radius = NailAirSlashMotion.ringRadius(p);
        float alpha = (1.0F - p * p) * Math.min(1.0F, p * 7.0F);
        stack.pushPose();
        stack.translate(0.0F, 0.0F, -0.125F * p);
        stack.mulPose(Axis.ZP.rotation(time * 0.95F + finger * 0.7F + ring));
        var pose = stack.last().pose();
        float arc = (float) (Math.PI * 10.0 / 12.0);
        for (int half = 0; half < 2; half++) {
            float start = (float) (half * Math.PI);
            PixelFx.arc(pose, consumer, ORIGIN, U, V, radius, CELL * 1.5F, start, arc, CELL,
                    PixelFx.color(OUTER, alpha * 0.25F));
            PixelFx.arc(pose, consumer, ORIGIN, U, V, radius, CELL * 0.5F, start, arc, CELL,
                    PixelFx.color(CORE, alpha));
            PixelFx.arc(pose, consumer, ORIGIN, U, V, radius - CELL, CELL * 0.5F, start + 0.2F, arc - 0.4F, CELL,
                    PixelFx.color(HIGHLIGHT, alpha * 0.5F));
        }
        stack.popPose();
    }

    public static void nailPose(PoseStack stack, int finger, float time, int act) {
        stack.translate(0.0F, 0.0F, -0.125F + NailAirSlashMotion.bob(finger, time));
        stack.mulPose(Axis.XP.rotationDegrees(90.0F));
        stack.mulPose(Axis.YP.rotation(time * 0.95F + finger));
        float size = act == TuskAddon.ACT_1 ? 1.0F : 0.75F;
        stack.scale(size, size, size);
    }

    private NailAirSlashEffects() {}
}
