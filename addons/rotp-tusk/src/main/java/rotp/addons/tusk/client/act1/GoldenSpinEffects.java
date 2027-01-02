package rotp.addons.tusk.client.act1;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.WorldRenderBuffers;
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.client.fx.TuskRenderTypes;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.client.execution.ExecutionVisuals;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.standpower.StandPower;

@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class GoldenSpinEffects {
    private static final ResourceLocation[] AURAS = new ResourceLocation[4];
    private static final int RING_OUTER = 0xFFA90F;
    private static final int RING_CORE = 0xFFE667;
    private static final Vector3f U = new Vector3f(1, 0, 0);
    private static final Vector3f V = new Vector3f(0, 0, 1);

    static {
        for (int i = 0; i < AURAS.length; i++) {
            AURAS[i] = TuskAddon.id("textures/steel_spin/charge_" + (i + 1) + ".png");
        }
    }

    private GoldenSpinEffects() {}

    /**
     * 0.8.0's four golden rings climbing the firing arm, redrawn as pixel rings: four 72-degree dashes each, a
     * one-cell core and a one-cell outer tier.
     */
    public static void armRings(PoseStack stack, MultiBufferSource buffers, float time, float nailX, float nailZ,
            float armX) {
        VertexConsumer consumer = buffers.getBuffer(TuskRenderTypes.glow());
        var pose = stack.last().pose();
        for (int ring = 0; ring < 4; ring++) {
            float blend = ring / 3.0F;
            float radius = 0.075F + ring * 0.04F;
            Vector3f centre = new Vector3f(nailX + (armX - nailX) * blend, 0.65F - ring * 0.19F, nailZ * (1.0F - blend));
            float cell = PixelFx.gridFor(radius);
            float spin = time * 0.95F + ring * 0.7F;
            for (int dash = 0; dash < 4; dash++) {
                float start = spin + (float) (dash * Math.PI / 2.0 - ring * 3 * Math.PI / 20.0);
                float length = (float) (Math.PI * 2.0 * 8.0 / 40.0);
                PixelFx.arc(pose, consumer, centre, U, V, radius, cell * 1.5F, start, length, cell,
                        PixelFx.color(RING_OUTER, 75 / 255.0F));
                PixelFx.arc(pose, consumer, centre, U, V, radius, cell * 0.5F, start, length, cell,
                        PixelFx.color(RING_CORE, 235 / 255.0F));
            }
        }
    }

    @SubscribeEvent
    public static void worldAura(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = WorldRenderBuffers.ordered(mc.renderBuffers().bufferSource());
        PoseStack stack = event.getPoseStack();
        RenderType glow = TuskRenderTypes.glow();
        boolean drawn = false;
        boolean rings = false;
        for (AbstractClientPlayer player : mc.level.players()) {
            if (!player.isAlive() || player.isInvisible() || player.isSpectator()
                    || player.position().distanceToSqr(camera) > 16384.0) {
                continue;
            }
            float partial = ClientUtil.partialTick(player);
            Vec3 at = player.getPosition(partial).add(0.0, 0.95, 0.0);
            ExecutionVisuals.AuraAnchor anchor = ExecutionVisuals.auraAnchor(player, partial);
            if (anchor != null) {
                at = anchor.position();
                rings |= ExecutionVisuals.poseRings(stack, buffers, glow, player.getPosition(partial).subtract(camera),
                        anchor.yaw(), anchor.age(), player.tickCount + partial, player.getId());
            }
            if (hasCavalryAura(player)) {
                drawn |= aura(stack, buffers, at.subtract(camera), player.tickCount + partial, 1.15F);
            }
        }
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (TuskSceneIndex.live(stand) && stand.isAlive() && !stand.isInvisibleTo(mc.player)
                    && hasStandAura(stand) && stand.position().distanceToSqr(camera) < 16384.0) {
                float partial = ClientUtil.partialTick(stand);
                drawn |= aura(stack, buffers,
                        stand.getPosition(partial).subtract(camera).add(0.0, stand.getBbHeight() * 0.55, 0.0),
                        stand.tickCount + partial, 1.65F);
            }
        }
        if (drawn) {
            for (ResourceLocation texture : AURAS) {
                buffers.endBatch(RenderType.entityTranslucentEmissive(texture));
            }
        }
        if (rings) {
            buffers.endBatch(glow);
        }
    }

    public static boolean hasStandAura(TuskEntity stand) {
        return stand.getAct() == TuskAddon.ACT_4 && (stand.getNailPhase() == 3 || stand.isAdvanceGolden()
                || stand.getNailPhase() >= 8 && stand.isMountedGolden());
    }

    public static boolean hasCavalryAura(Player player) {
        TuskState state = TuskAddon.state(player);
        if (state == null || state.getAct() != TuskAddon.ACT_4) {
            return false;
        }
        StandPower power = StandPower.get(player);
        return power != null && power.isSummoned() && power.getSummonedStandEntity() instanceof TuskEntity stand
                && stand.getAct() == TuskAddon.ACT_4 && (state.isInfiniteSpinning() || stand.isExecuting());
    }

    private static boolean aura(PoseStack stack, MultiBufferSource buffers, Vec3 pos, float time, float size) {
        if (Math.floorMod((int) Math.floor(time * 0.75F), 5) >= 2) {
            return false;
        }
        int texture = Math.floorMod((int) Math.floor(time * 1.5F), 4);
        stack.pushPose();
        stack.translate(pos.x, pos.y, pos.z);
        stack.scale(size, size, size);
        stack.mulPose(Axis.YP.rotationDegrees(texture * 73));
        stack.mulPose(Axis.XP.rotationDegrees(18 + texture * 27));
        float scale = 1.0F + texture * 0.08F;
        stack.scale(scale, scale, scale);
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityTranslucentEmissive(AURAS[texture]));
        PoseStack.Pose pose = stack.last();
        vertex(pose, consumer, -0.72F, 0.72F, 0.0F, 0.0F);
        vertex(pose, consumer, 0.72F, 0.72F, 1.0F, 0.0F);
        vertex(pose, consumer, 0.72F, -0.72F, 1.0F, 1.0F);
        vertex(pose, consumer, -0.72F, -0.72F, 0.0F, 1.0F);
        stack.popPose();
        return true;
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer consumer, float x, float y, float u, float v) {
        consumer.addVertex(pose, x, y, 0.0F).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(0xF000F0).setNormal(pose, 0.0F, 0.0F, 1.0F);
    }
}
