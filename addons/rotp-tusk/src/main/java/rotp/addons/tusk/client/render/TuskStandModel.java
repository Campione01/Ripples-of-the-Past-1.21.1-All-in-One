package rotp.addons.tusk.client.render;

import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.execution.ExecutionPoseBlend;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;

/**
 * One model per ACT rig (the ACT's skin package gives the geometry). On ACT4's rig the twelve skirt chains and the
 * front sheet move after the clip pose as 0.8.0 TuskModel.poseChainMotion moved them: a slow sway at rest, a ripple
 * through the barrage, and a drag and swing through a heavy punch's phases. While ACT4 stands idle the template and
 * 0.8.2fix's bell (Act4IdlePose, Act4ChainSway) pose them instead. Rigs without those bones are left as the clip posed
 * them.
 */
public final class TuskStandModel extends StandEntityModel<TuskEntity, TuskRenderState> {
    private static final int CHAINS = 12;
    private static final String[] SEGMENTS = { "root", "mid", "tip" };
    private static final float RAD = Mth.DEG_TO_RAD;

    @Nullable private final ModelPart[][] chains;
    @Nullable private final ModelPart skirtFront;
    @Nullable private final ModelPart head;
    private final Map<String, ModelPart> limbs = new HashMap<>();
    private final Map<String, ModelPart> idleParts = new HashMap<>();
    @Nullable private final Act4ChainSway idleChains;
    private final ExecutionPoseBlend executionBlend;

    public TuskStandModel(ModelPart root) {
        super(root);
        Model_1_21_2plus parts = (Model_1_21_2plus) (Object) this;
        ModelPart[][] found = new ModelPart[CHAINS][SEGMENTS.length];
        boolean any = false;
        for (int chain = 0; chain < CHAINS; chain++) {
            for (int segment = 0; segment < SEGMENTS.length; segment++) {
                found[chain][segment] = parts.jojo_ripples$getAnyDescendantWithName(
                        "act4_chain_" + chain + "_" + SEGMENTS[segment]).orElse(null);
                any |= found[chain][segment] != null;
            }
        }
        chains = any ? found : null;
        skirtFront = parts.jojo_ripples$getAnyDescendantWithName("act4_skirt_front").orElse(null);
        head = parts.jojo_ripples$getAnyDescendantWithName("head").orElse(null);
        for (String name : LIMBS) {
            parts.jojo_ripples$getAnyDescendantWithName(name).ifPresent(part -> limbs.put(name, part));
        }
        if (chains != null) {
            for (String name : Act4IdlePose.angles().keySet()) {
                parts.jojo_ripples$getAnyDescendantWithName(name).ifPresent(part -> idleParts.put(name, part));
            }
        }
        ModelPart idleTop = idleParts.get("body_rot");
        idleChains = idleTop == null ? null : Act4ChainSway.of(idleTop, Act4IdlePose.angles());
        executionBlend = new ExecutionPoseBlend(root);
    }

    /** The rig's head with its own children (the execution's flying head, ExecutionHeadVisual). */
    @Nullable
    public ModelPart head() {
        return head;
    }

    /** The ACT4 rig's bones that 0.8.0 posed by hand (its body, torso, arms, forearms, legs, shins, feet). */
    private static final String[] LIMBS = { "body_rot", "body", "torso_bend", "left_arm_xrot", "right_arm_xrot",
            "left_arm", "left_arm_bend", "right_arm", "right_arm_bend", "left_leg", "left_leg_bend", "right_leg",
            "right_leg_bend", "leftleg3", "rifhtleg3" };

    @Override
    public void setupAnim(TuskRenderState state) {
        super.setupAnim(state);
        if (state.act != TuskAddon.ACT_4) {
            return;
        }
        // 0.8.2fix clears chainPose after the template, so 0.8.0's chain motion does not run over the bell
        boolean held = state.act4Idle && !idleParts.isEmpty();
        if (held) {
            Act4IdlePose.apply(idleParts, idleChains, state.ageInTicks);
        }
        if (chains != null && !held) {
            poseChainMotion(state);
        }
        if (state.nailPhase == 6) {
            poseMountedEntrance();
        }
        if (state.chainMotion == TuskRenderState.ChainMotion.HEAVY && state.actionPhase != null) {
            poseHeavyLegs(state);
        }
        executionBlend.apply(state.entityId, state.combatStage, state.combatAge);
        if (state.drillBlend > 0.0F) {
            poseExecutionDrill(state.drillBlend);
        }
    }

    private void blendTo(String name, float x, float y, float z, float blend) {
        ModelPart part = limbs.get(name);
        if (part != null) {
            part.xRot = Mth.lerp(blend, part.xRot, x);
            part.yRot = Mth.lerp(blend, part.yRot, y);
            part.zRot = Mth.lerp(blend, part.zRot, z);
        }
    }

    /** 0.8.0 TuskModel.poseExecutionDrill: straight trunk, the right arm overhead, the left raised, legs together. */
    private void poseExecutionDrill(float blend) {
        blendTo("body_rot", 0.0F, 0.0F, 0.0F, blend);
        blendTo("body", 0.0F, 0.0F, 0.0F, blend);
        blendTo("torso_bend", 0.0F, 0.0F, 0.0F, blend);
        blendTo("right_arm_xrot", 0.0F, 0.0F, 0.0F, blend);
        blendTo("left_arm_xrot", 0.0F, 0.0F, 0.0F, blend);
        blendTo("right_arm", -Mth.PI, 0.0F, 0.04F, blend);
        blendTo("right_arm_bend", -0.04F, 0.0F, 0.0F, blend);
        blendTo("left_arm", -2.65F, 0.0F, -0.12F, blend);
        blendTo("left_arm_bend", -0.65F, 0.0F, 0.0F, blend);
        blendTo("left_leg", -0.06F, 0.0F, -0.04F, blend);
        blendTo("right_leg", 0.06F, 0.0F, 0.04F, blend);
        blendTo("left_leg_bend", 0.12F, 0.0F, 0.0F, blend);
        blendTo("right_leg_bend", 0.16F, 0.0F, 0.0F, blend);
        blendTo("leftleg3", 0.0F, 0.0F, 0.0F, blend);
        blendTo("rifhtleg3", 0.0F, 0.0F, 0.0F, blend);
    }

    private void set(String name, float x, float y, float z) {
        ModelPart part = limbs.get(name);
        if (part != null) {
            part.xRot = x;
            part.yRot = y;
            part.zRot = z;
        }
    }

    private void addX(String name, float x) {
        ModelPart part = limbs.get(name);
        if (part != null) {
            part.xRot += x;
        }
    }

    private void addZ(String name, float z) {
        ModelPart part = limbs.get(name);
        if (part != null) {
            part.zRot += z;
        }
    }

    /** 0.8.0 TuskModel.poseMountedEntrance: ACT4 lunging off the horse, nail arm raised (phase 6). */
    private void poseMountedEntrance() {
        set("body_rot", 0.0F, -0.28F, -0.12F);
        set("torso_bend", 0.08F, 0.0F, 0.0F);
        set("left_arm", -1.18F, 0.35F, -0.75F);
        set("left_arm_bend", -0.18F, 0.0F, 0.0F);
        set("right_arm", -2.35F, -0.25F, 0.7F);
        set("right_arm_bend", -1.15F, 0.0F, 0.0F);
        set("left_leg", -0.28F, 0.0F, -0.16F);
        set("left_leg_bend", 0.4F, 0.0F, 0.0F);
        set("right_leg", 0.22F, 0.0F, 0.18F);
        set("right_leg_bend", 0.2F, 0.0F, 0.0F);
    }

    /** 0.8.0 TuskModel.poseHeavyLegs: the lead knee lifts into a heavy punch and the rear leg braces. */
    private void poseHeavyLegs(TuskRenderState state) {
        float p = Mth.clamp(state.phaseCompletion, 0.0F, 1.0F);
        float lift;
        float knee;
        float trail = 0.0F;
        float bend = 0.0F;
        float weight;
        switch (state.actionPhase) {
            case WINDUP -> {
                weight = smooth(Math.min(1.0F, p / 0.25F));
                lift = -60.0F * weight;
                knee = 65.0F * weight;
                trail = 10.0F * p * weight;
            }
            case PERFORM -> {
                weight = 1.0F;
                float s = smooth(p);
                lift = -60.0F - 20.0F * s;
                knee = 65.0F + 30.0F * s;
                trail = 10.0F * (1.0F - s);
                bend = 45.0F * s;
            }
            case RECOVERY -> {
                weight = 1.0F - smooth(Math.max(0.0F, (p - 0.5F) * 2.0F));
                lift = -80.0F * weight;
                knee = 95.0F * weight;
                bend = 45.0F * weight;
            }
            default -> {
                return;
            }
        }
        boolean right = state.heavyRightHand;
        String lead = right ? "left_leg" : "right_leg";
        String rear = right ? "right_leg" : "left_leg";
        float side = right ? 1.0F : -1.0F;
        addX(lead, lift * RAD);
        addX(rear, trail * RAD);
        addZ(lead, -side * 10.0F * weight * RAD);
        addZ(rear, side * 10.0F * weight * RAD);
        addX(lead + "_bend", knee * RAD);
        addX(rear + "_bend", bend * RAD);
        addX(right ? "leftleg3" : "rifhtleg3", -5.0F * weight * RAD);
        addX(right ? "rifhtleg3" : "leftleg3", bend / 45.0F * 8.0F * RAD);
    }

    private void poseChainMotion(TuskRenderState state) {
        float ticks = state.ageInTicks;
        boolean barrage = state.chainMotion == TuskRenderState.ChainMotion.BARRAGE;
        boolean heavy = state.chainMotion == TuskRenderState.ChainMotion.HEAVY && state.actionPhase != null;
        float drag = barrage ? 16.0F : 0.0F;
        float energy = barrage ? 1.0F : 0.0F;
        if (barrage && skirtFront != null) {
            skirtFront.xRot = (-2.0F + 0.9F * Mth.sin(ticks * 0.55F)) * RAD;
            skirtFront.yRot = 0.4F * Mth.sin(ticks * 0.61F) * RAD;
            skirtFront.zRot = 0.5F * Mth.sin(ticks * 0.69F) * RAD;
        }
        if (heavy) {
            float p = Mth.clamp(state.phaseCompletion, 0.0F, 1.0F);
            switch (state.actionPhase) {
                case WINDUP -> {
                    drag = -10.0F * smooth(p);
                    energy = 0.35F * smooth(p);
                }
                case PERFORM -> {
                    drag = -10.0F + 38.0F * smooth(Math.min(1.0F, p * 3.0F));
                    energy = 0.6F + 0.4F * smooth(p);
                }
                case RECOVERY -> {
                    drag = 28.0F * (1.0F - smooth(p)) * Mth.cos(p * Mth.PI * 2.0F);
                    energy = 1.0F - smooth(p);
                }
                default -> {}
            }
        }
        for (int i = 0; i < CHAINS; i++) {
            for (int j = 0; j < SEGMENTS.length; j++) {
                ModelPart part = chains[i][j];
                if (part == null) {
                    continue;
                }
                float nx = i == 4 || i == 10 ? -1.0F : (i != 5 && i != 11 ? 0.0F : 1.0F);
                float nz = i < 4 ? -1.0F : (i >= 6 && i < 10 ? 1.0F : 0.0F);
                float phase = i * 0.91F - j * 0.8F;
                float idle = Mth.sin(ticks * 0.075F + phase);
                float ripple = Mth.sin(ticks * 0.86F + phase) + 0.22F * Mth.sin(ticks * 1.73F + i * 1.41F - j * 1.1F);
                float amp = (3.5F + j * 4.0F) * energy;
                float x = drag * (0.65F - j * 0.15F) + nz * (idle * 0.7F + ripple * amp);
                if (barrage && i < 4) {
                    x = Mth.clamp(-3.0F + ripple * amp * 0.7F, -18.0F, -0.5F);
                }
                float z = -nx * ripple * amp + Mth.sin(ticks * 0.69F + i * 1.17F - j * 0.9F) * (1.8F + j * 2.2F) * energy;
                part.xRot = Mth.clamp(x, -38.0F, 38.0F) * RAD;
                part.zRot = Mth.clamp(z, -28.0F, 28.0F) * RAD;
            }
        }
    }

    private static float smooth(float p) {
        return p * p * (3.0F - 2.0F * p);
    }
}
