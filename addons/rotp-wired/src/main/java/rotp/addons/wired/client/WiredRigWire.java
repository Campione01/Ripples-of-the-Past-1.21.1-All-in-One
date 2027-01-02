package rotp.addons.wired.client;

import java.util.IdentityHashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.wired.WiredAddon;
import rotp.addons.wired.WiredData;
import rotp.addons.wired.WiredHook;
import rotp.addons.wired.WiredPlatterBlock;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.ClientGlobals;
import rotp.core.client.util.functions.ClientUtil;

/** Draw player-side wires after both endpoints have rendered, independent of entity order. */
@EventBusSubscriber(modid = WiredAddon.MOD_ID, value = Dist.CLIENT)
public final class WiredRigWire {
    private static final Map<AbstractClientPlayer, Vec3[]> OUTLETS = new IdentityHashMap<>();
    private static final double HALF_WIDTH = 0.0175;
    private static boolean collecting;

    private WiredRigWire() {}

    static void capture(AbstractClientPlayer player, Vec3 left, Vec3 right) {
        if (collecting && !ClientRenderCompatibility.isIrisShadowPass()) {
            OUTLETS.put(player, new Vec3[] { left, right });
        }
    }

    @SubscribeEvent
    static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) OUTLETS.keySet().removeIf(player -> player.level() == event.getLevel());
    }

    @SubscribeEvent
    public static void stage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            OUTLETS.clear();
            collecting = true;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        collecting = false;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || !ClientGlobals.canSeeStands || ClientRenderCompatibility.isIrisShadowPass()) {
                return;
            }
            Vec3 camera = event.getCamera().getPosition();
            PoseStack stack = event.getPoseStack();
            for (LivingEntity entity : WiredData.CLIENT_SURFACES) {
                if (entity instanceof Mob mob && mob.level() == mc.level && mob.isAlive()) {
                    WiredData data = WiredData.of(mob);
                    if (data.usingCarriedPlatter()) drawPlatter(mc, mob, data, ClientUtil.partialTick(mob), camera, stack);
                }
            }
            for (AbstractClientPlayer player : mc.level.players()) {
                if (WiredRigMotion.forPlayer(player) != null && !player.isSpectator()) {
                    drawPlayer(mc, player, ClientUtil.partialTick(player), camera, stack);
                }
            }
        }
        finally {
            OUTLETS.clear();
        }
    }

    static Vec3 mobileSurface(Mob mob, Vec3 surface, float partial) {
        return surface.add(mob.getPosition(partial).subtract(mob.position()));
    }

    private static void drawPlatter(Minecraft mc, Mob mob, WiredData data, float partial,
            Vec3 camera, PoseStack stack) {
        Vec3 water = mobileSurface(mob, data.surface(), partial).subtract(camera);
        int light = mc.getEntityRenderDispatcher().getPackedLightCoords(mob, partial);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        stack.pushPose();
        try {
            stack.translate(water.x - 0.5, water.y - WiredPlatterBlock.WATER_HEIGHT, water.z - 0.5);
            mc.getBlockRenderer().renderSingleBlock(WiredAddon.PLATTER.get().defaultBlockState(), stack,
                    buffers, light, OverlayTexture.NO_OVERLAY);
        } finally {
            stack.popPose();
        }
        Vec3 mouth = mob.getEyePosition(partial).subtract(camera).subtract(0, 0.14, 0);
        for (int slot = 0; slot < 2; slot++) {
            if (data.remote(slot)) {
                draw(stack, buffers, mouth, water.add(slot == 0 ? -0.08 : 0.08, 0, 0),
                        light, data.reeling(slot), mob.tickCount + partial);
            }
        }
    }

    private static void drawPlayer(Minecraft mc, AbstractClientPlayer player, float partial,
            Vec3 camera, PoseStack stack) {
        WiredData data = WiredData.of(player);
        Vec3[] outlets = OUTLETS.get(player);
        int light = mc.getEntityRenderDispatcher().getPackedLightCoords(player, partial);
        for (int slot = 0; slot < 2; slot++) {
            if (!data.deployed(slot)) {
                continue;
            }
            WiredHook hook = data.hook(slot);
            // Even if the remote entity is not tracked, the local wire enters the water.
            Vec3 end = data.remote(slot) ? data.surface()
                    : hook == null ? null : WiredRigHookRenderer.eye(hook, ClientUtil.partialTick(hook));
            if (end == null) {
                continue;
            }
            Vec3 start = outlets != null ? outlets[slot]
                    : fallback(player, partial, slot, data.mouth()).subtract(camera);
            draw(stack, mc.renderBuffers().bufferSource(), start, end.subtract(camera),
                    light, data.reeling(slot), player.tickCount + partial + 3 * slot);
        }
    }

    private static Vec3 fallback(AbstractClientPlayer player, float partial, int slot, boolean mouth) {
        float yaw = Mth.rotLerp(partial, player.yHeadRotO, player.yHeadRot);
        Vec3 offset = new Vec3(slot == 0 ? 1 : -1, -1, mouth ? 4.48 : 5.95)
                .scale(player.getScale() * 0.9375 / 16)
                .xRot(-player.getViewXRot(partial) * Mth.DEG_TO_RAD)
                .yRot(-yaw * Mth.DEG_TO_RAD);
        return player.getEyePosition(partial).add(offset);
    }

    static void draw(PoseStack stack, MultiBufferSource buffers, Vec3 start, Vec3 end,
            int light, boolean tension, float ticks) {
        Vec3 line = end.subtract(start);
        double length = line.length();
        if (length < 0.001) {
            return;
        }
        Vec3 axis = line.scale(1 / length);
        Vec3 right = axis.cross(Math.abs(axis.y) < 0.95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 normal = right.cross(axis);
        Vec3 wide = right.scale(HALF_WIDTH);
        Vec3 deep = normal.scale(HALF_WIDTH);
        VertexConsumer vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(WiredRig.WIRE));
        PoseStack.Pose pose = stack.last();
        int steps = tension ? Mth.clamp((int) (length * 3), 6, 64) : 1;
        Vec3 prev = start;
        float v = 0;
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            Vec3 next = start.lerp(end, t);
            if (tension && i < steps) {
                double wave = Math.sin(t * Math.PI) * Math.sin(t * 12 - ticks * 1.8);
                next = next.add(deep.scale(wave * Math.min(length, 1)));
            }
            float nextV = (float) (length * t * 3);
            strip(vertices, pose, prev, next, wide, normal, light, v, nextV);
            strip(vertices, pose, prev, next, deep, right, light, v, nextV);
            prev = next;
            v = nextV;
        }
    }

    private static void strip(VertexConsumer vertices, PoseStack.Pose pose, Vec3 a, Vec3 b,
            Vec3 width, Vec3 normal, int light, float v0, float v1) {
        vertex(vertices, pose, a.subtract(width), normal, light, 0, v0);
        vertex(vertices, pose, a.add(width), normal, light, 1, v0);
        vertex(vertices, pose, b.add(width), normal, light, 1, v1);
        vertex(vertices, pose, b.subtract(width), normal, light, 0, v1);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose,
            Vec3 point, Vec3 normal, int light, float u, float v) {
        vertices.addVertex(pose, (float) point.x, (float) point.y, (float) point.z)
                .setColor(255, 255, 255, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }
}
