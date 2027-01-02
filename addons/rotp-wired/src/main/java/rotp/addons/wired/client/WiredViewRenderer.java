package rotp.addons.wired.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.api.client.render.WorldRenderBuffers;
import rotp.addons.wired.WiredAddon;
import rotp.addons.wired.WiredData;
import rotp.addons.wired.WiredPlatterBlock;
import rotp.addons.wired.WiredView;
import rotp.addons.wired.WiredViewTerrain;
import rotp.core.client.ClientGlobals;
import rotp.core.client.util.functions.ClientUtil;

/** Render in the level's depth-tested pass. A local drawing unit on the water is one remote block. */
@EventBusSubscriber(modid = WiredAddon.MOD_ID, value = Dist.CLIENT)
public final class WiredViewRenderer {
    private static final int HALF = WiredViewTerrain.SIZE / 2;
    private static final int GLINT = 0xFF93B6C7;
    private static final int STEEL = 0xFF7A8EA3;
    private static final int LIGHT = 0xFFC2D2DE;
    private final PoseStack.Pose pose;
    private final int light;
    private final VertexConsumer vertices;

    private WiredViewRenderer(PoseStack.Pose pose, VertexConsumer vertices, int light) {
        this.light = light;
        this.pose = pose;
        this.vertices = vertices;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!WorldRenderBuffers.atSharedStage(event, RenderLevelStageEvent.Stage.AFTER_PARTICLES)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null || !ClientGlobals.canSeeStands) return;
        PoseStack stack = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = RenderType.entityTranslucent(WiredAddon.id("textures/entity/wired_reflection.png"));
        VertexConsumer vertices = null;
        for (LivingEntity user : WiredData.CLIENT_SURFACES) {
            if (user.level() != mc.level || !user.isAlive() || user.isSpectator()) continue;
            WiredData data = WiredView.tracked(user);
            if (data == null || !data.active()) continue;
            Vec3 surface = data.surface();
            if (surface == null || camera.distanceToSqr(surface) > 64 * 64) continue;
            if (user instanceof Mob mob && data.usingCarriedPlatter()) {
                surface = WiredRigWire.mobileSurface(mob, surface, ClientUtil.partialTick(mob));
            }
            if (vertices == null) vertices = buffers.getBuffer(type);
            stack.pushPose();
            try {
                stack.translate(surface.x - camera.x, surface.y - camera.y, surface.z - camera.z);
                stack.scale((float) WiredView.SCALE, 1, (float) WiredView.SCALE);
                int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(surface));
                WiredViewRenderer dish = new WiredViewRenderer(stack.last(), vertices, light);
                if (camera.y <= surface.y) continue;
                WiredView.Frame frame = user == mc.player ? WiredView.current(mc.player) : null;
                if (frame != null) {
                    dish.terrain(frame);
                    for (WiredView.Mark mark : frame.marks()) dish.project(mark, partial);
                }
                // The block supplies the actual water. Two small stepped reflections move above it.
                dish.ripple((int) (mc.level.getGameTime() / 8 % 4));
            } finally {
                stack.popPose();
            }
        }
        if (vertices != null) buffers.endBatch(type);
    }

    private void terrain(WiredView.Frame frame) {
        WiredViewTerrain terrain = frame.terrain();
        float left = (float) (terrain.minX() - frame.exit().x);
        float back = (float) (terrain.minZ() - frame.exit().z);
        for (int z = 0; z < WiredViewTerrain.SIZE; z++) {
            float z0 = z == 0 ? -HALF : back + z;
            float z1 = z + 1 == WiredViewTerrain.SIZE ? HALF : back + z + 1;
            for (int x = 0; x < WiredViewTerrain.SIZE; x++) {
                float x0 = x == 0 ? -HALF : left + x;
                float x1 = x + 1 == WiredViewTerrain.SIZE ? HALF : left + x + 1;
                rect(x0, z0, x1, z1, WiredPlatterBlock.PROJECTION_LIFT, 0xFF000000 | terrain.color(x, z));
            }
        }
    }

    private void project(WiredView.Mark mark, float partial) {
        float x = Mth.lerp(partial, mark.oldX(), mark.x());
        float z = Mth.lerp(partial, mark.oldZ(), mark.z());
        if (Math.abs(mark.oldX() - mark.x()) > 5 || Math.abs(mark.oldZ() - mark.z()) > 5) {
            x = mark.x();
            z = mark.z();
        }
        float size = Mth.clamp(mark.width() / 2, 0.45F, 2.5F);
        switch (mark.kind()) {
            case LEFT_HOOK, RIGHT_HOOK -> {
                int side = mark.kind() == WiredView.Kind.LEFT_HOOK ? -1 : 1;
                float limit = Math.max(1, Math.max(Math.abs(x), Math.abs(z)) / (HALF - 0.7F));
                x /= limit;
                z /= limit;
                int steps = (int) (Math.max(Math.abs(x), Math.abs(z)) * 3);
                for (int i = 0; i < steps; i++) {
                    float t = (float) i / steps;
                    pixel(x * t, z * t, 0.19F, 0.19F, 0.008F, (i & 1) == 0 ? LIGHT : STEEL);
                }
                pixel(x, z, 0.18F, 0.72F, 0.009F, LIGHT);
                pixel(x + side * 0.28F, z + 0.55F, 0.42F, 0.18F, 0.009F, LIGHT);
                pixel(x + side * 0.6F, z + 0.35F, 0.14F, 0.28F, 0.01F, GLINT);
            }
            case PLAYER, LIVING -> {
                float yaw = mark.yaw() * Mth.DEG_TO_RAD;
                float dx = -Mth.sin(yaw) * size;
                float dz = Mth.cos(yaw) * size;
                int coat = mark.kind() == WiredView.Kind.PLAYER ? 0xFFF7C96A : 0xFFB96F57;
                pixel(x, z, size + 0.16F, size + 0.16F, 0.004F, 0xFF223148);
                pixel(x, z, size, size, WiredView.MARKER_LIFT, coat);
                pixel(x + dx * 0.65F, z + dz * 0.65F, size * 0.53F, size * 0.53F, 0.006F, 0xFFFFF0D2);
            }
            case ITEM -> pixel(x, z, 0.35F, 0.35F, WiredView.MARKER_LIFT, 0xFFFCF0A3);
            case PROJECTILE -> pixel(x, z, 0.32F, 0.32F, 0.006F, 0xFFFF9179);
            case OTHER -> pixel(x, z, size, size, 0.005F, LIGHT);
        }
    }

    private void ripple(int phase) {
        int offset = phase == 3 ? 1 : phase;
        pixel(-9 + offset, 6, 3, 0.55F, 0.007F, 0x6085BDD8);
        pixel(-6 + offset, 5, 1.5F, 0.55F, 0.007F, 0x6085BDD8);
        pixel(8 - offset, -7, 2.5F, 0.55F, 0.007F, 0x5085BDD8);
    }

    private void pixel(float x, float z, float halfX, float halfZ, float y, int color) {
        float left = Math.max(-HALF, x - halfX);
        float right = Math.min(HALF, x + halfX);
        float back = Math.max(-HALF, z - halfZ);
        float front = Math.min(HALF, z + halfZ);
        if (left < right && back < front) rect(left, back, right, front, y, color);
    }

    private void rect(float x0, float z0, float x1, float z1, float y, int color) {
        vertex(x0, y, z0, color);
        vertex(x0, y, z1, color);
        vertex(x1, y, z1, color);
        vertex(x1, y, z0, color);
    }

    private void vertex(float x, float y, float z, int color) {
        vertices.addVertex(pose, x, y, z).setColor(color)
                .setUv((x + HALF) / WiredViewTerrain.SIZE, (z + HALF) / WiredViewTerrain.SIZE)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }
}
