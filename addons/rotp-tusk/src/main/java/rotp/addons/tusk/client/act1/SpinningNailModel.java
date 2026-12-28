package rotp.addons.tusk.client.act1;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.state.TuskState;

public class SpinningNailModel extends HierarchicalModel<LivingEntity> {
    public static final ResourceLocation TEXTURE = TuskAddon.id("textures/reference/nail.png");
    private static final ResourceLocation DRILL = TuskAddon.id("textures/reference/drill_nail.png");
    private final ModelPart root;
    private final ModelPart drill;
    private final Vector3f animationCache = new Vector3f();

    public SpinningNailModel() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("bb_main",
                CubeListBuilder.create().texOffs(-2, 0).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 0.0F, 1.0F), PartPose.ZERO);
        root = LayerDefinition.create(mesh, 32, 32).bakeRoot();
        MeshDefinition drillMesh = new MeshDefinition();
        drillMesh.getRoot().addOrReplaceChild("nail1",
                CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 0.0F, 2.0F), PartPose.ZERO);
        drill = LayerDefinition.create(drillMesh, 16, 16).bakeRoot();
    }

    public static float fingerScale(boolean firstPerson, boolean charging, int chargeTicks) {
        float charge = charging ? Act2Nails.chargeScale(chargeTicks) : 0.0F;
        return firstPerson ? 0.75F + 0.25F * charge : 1.0F + 1.3F * charge;
    }

    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch) {
    }

    /** A nail on a player's finger. One that is growing back stays smaller than a grown one until it can be shot. */
    public void renderFinger(PoseStack stack, MultiBufferSource buffers, float ticks, int finger, int slot,
            AbstractClientPlayer player, TuskState state, boolean firstPerson) {
        float size = 1.0F;
        if (!state.isNailReady(slot) && !(state.isExecutionCharging() && slot == 0)) {
            size = state.availableHoleSlot(slot) ? 0.8F * state.getNailGrowth(slot) : 0.0F;
        }
        if (size <= 0.0F) {
            return;
        }
        stack.pushPose();
        if (state.getAct() == TuskAddon.ACT_1) {
            stack.scale(size, size, size);
            renderNail(stack, buffers, ticks, finger, false, false);
        } else {
            boolean charging = state.isCharging() && slot == state.getVisualNailSlot();
            size *= fingerScale(firstPerson, charging, state.getChargeTicks());
            stack.scale(size, size, size);
            renderDrillNail(stack, buffers, ticks, finger, player, slot, charging, state.getChargeTicks(),
                    charging && state.getChargeTicks() >= 35);
        }
        stack.popPose();
    }

    public void renderNail(PoseStack stack, MultiBufferSource buffers, float ticks, int finger, boolean useDrill,
            boolean golden) {
        renderNail(stack, buffers, ticks, finger, useDrill, golden, true);
    }

    public void renderNail(PoseStack stack, MultiBufferSource buffers, float ticks, int finger, boolean useDrill,
            boolean golden, boolean floating) {
        renderNail(stack, buffers, ticks, finger, useDrill, golden, floating,
                (ticks + finger * 3) * DrillNailSpin.IDLE_SPEED);
    }

    public void renderDrillNail(PoseStack stack, MultiBufferSource buffers, float ticks, int finger, LivingEntity owner,
            int slot, boolean charging, int chargeTicks, boolean golden) {
        float angle = DrillNailSpin.angle(owner, slot, ticks, charging, chargeTicks)
                + finger * 3 * DrillNailSpin.IDLE_SPEED;
        renderNail(stack, buffers, ticks, finger, true, golden, false, angle);
    }

    private void renderNail(PoseStack stack, MultiBufferSource buffers, float ticks, int finger, boolean useDrill,
            boolean golden, boolean floating, float angle) {
        if (useDrill) {
            drill.getChild("nail1").yRot = angle;
            stack.pushPose();
            stack.scale(0.65F, 0.65F, 0.65F);
            drill.render(stack, buffers.getBuffer(RenderType.entityTranslucent(DRILL)), 0xF000F0,
                    OverlayTexture.NO_OVERLAY, NailColors.blueOrGold(golden));
            stack.popPose();
            return;
        }
        root.getAllParts().forEach(ModelPart::resetPose);
        if (floating) {
            KeyframeAnimations.animate(this, Act1Animations.NAIL_FLOAT, (long) ((ticks + finger * 3) * 50.0F), 1.0F,
                    animationCache);
        }
        float r = NailColors.BLUE_R * (0.95F + (float) Math.sin(ticks + finger) * 0.05F);
        float g = NailColors.BLUE_G * (0.95F + (float) Math.sin(ticks + finger * 2) * 0.05F);
        float b = NailColors.BLUE_B * (0.95F + (float) Math.sin(ticks + finger * 3) * 0.05F);
        root.render(stack, buffers.getBuffer(RenderType.entityTranslucent(TEXTURE)), 0xF000F0,
                OverlayTexture.NO_OVERLAY, NailColors.argb(r, g, b, 1.0F));
    }
}
