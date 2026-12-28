package rotp.addons.killerqueen.client.btd;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import rotp.core.api.client.render.EntityPostRenderContext;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.SkinOverlays;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.addons.killerqueen.KillerQueenAddon;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The golden cracks that spread over a body before Bites the Dust bursts it (owner G7): eight pixel-art stages drawn
 * glowing over the entity's own posed model, with its own UVs, so they fit a player and any creature. A body whose
 * renderer is no living-entity renderer gets the stages on its box instead. The server says only when they start and
 * stop; between the two this client grows them by its own clock.
 */
@OnlyIn(Dist.CLIENT)
public final class BtdCracks {
    public static final int STAGES = 8;
    // a stop that never came (the body went out of view first) does not leave them on for good
    private static final int LINGER_TICKS = 60;
    private static final ResourceLocation[] TEXTURES = new ResourceLocation[STAGES];

    static {
        for (int stage = 0; stage < STAGES; stage++) {
            TEXTURES[stage] = KillerQueenAddon.id("textures/btd/cracks_" + stage + ".png");
        }
    }

    record Crack(long start, int ticks) {}

    private static final Int2ObjectMap<Crack> CRACKS = new Int2ObjectOpenHashMap<>();

    private BtdCracks() {}

    public static void start(int entityId, int ticks) {
        if (ticks <= 0) {
            CRACKS.remove(entityId);
        }
        else {
            CRACKS.put(entityId, new Crack(BtdLook.ticks(), ticks));
        }
    }

    public static void resume(int entityId, int elapsed, int duration) {
        if (elapsed >= 0 && elapsed < duration) {
            CRACKS.put(entityId, new Crack(BtdLook.ticks() - elapsed, duration));
        }
    }

    public static boolean cracking(int entityId) {
        return CRACKS.containsKey(entityId);
    }

    static void tick(long now) {
        CRACKS.values().removeIf(crack -> now - crack.start() > crack.ticks() + LINGER_TICKS);
    }

    static void reset() {
        CRACKS.clear();
    }

    /** 0..1 of the way to full cracks, or a negative value for a body with none. */
    static float progress(int entityId, float partialTick) {
        Crack crack = CRACKS.get(entityId);
        return crack == null ? -1.0F : Mth.clamp((BtdLook.now(partialTick) - crack.start()) / crack.ticks(), 0.0F, 1.0F);
    }

    private static ResourceLocation texture(float progress) {
        return TEXTURES[Mth.clamp((int) (progress * STAGES), 0, STAGES - 1)];
    }

    /** The core's living-entity layer: the stage over the model as it is posed this frame. */
    public static void renderLayer(LivingEntityRenderLayerContext context) {
        if (CRACKS.isEmpty()) {
            return;
        }
        float progress = progress(context.entity().getId(), context.partialTick());
        if (progress < 0.0F) {
            return;
        }
        context.renderModel(context.getBuffer(SkinOverlays.glow(texture(progress))), LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
    }

    /** After any entity is drawn: the stage on the box of a body no living-entity renderer drew. */
    public static void afterEntityRender(EntityPostRenderContext context) {
        if (CRACKS.isEmpty() || context.renderer() instanceof LivingEntityRenderer<?, ?>) {
            return;
        }
        Entity entity = context.entity();
        float progress = progress(entity.getId(), context.partialTick());
        if (progress < 0.0F) {
            return;
        }
        float half = entity.getBbWidth() / 2.0F + 0.02F;
        float height = entity.getBbHeight() + 0.02F;
        VertexConsumer vertices = context.buffer().getBuffer(RenderType.eyes(texture(progress)));
        PoseStack.Pose pose = context.poseStack().last();
        // a 64-pixel sheet at 16 pixels a block, so the cracks keep the game's pixel size on a box up to 4 blocks
        float u = Math.min(1.0F, half * 2.0F * 16.0F / 64.0F);
        float v = Math.min(1.0F, height * 16.0F / 64.0F);
        float w = u;
        quad(vertices, pose, -half, 0.0F, half, half, 0.0F, half, half, height, half, -half, height, half, 0, 0, 1, u, v);
        quad(vertices, pose, half, 0.0F, -half, -half, 0.0F, -half, -half, height, -half, half, height, -half, 0, 0, -1,
                u, v);
        quad(vertices, pose, half, 0.0F, half, half, 0.0F, -half, half, height, -half, half, height, half, 1, 0, 0, u, v);
        quad(vertices, pose, -half, 0.0F, -half, -half, 0.0F, half, -half, height, half, -half, height, -half, -1, 0, 0,
                u, v);
        quad(vertices, pose, -half, height, half, half, height, half, half, height, -half, -half, height, -half, 0, 1, 0,
                u, w);
        quad(vertices, pose, -half, 0.0F, -half, half, 0.0F, -half, half, 0.0F, half, -half, 0.0F, half, 0, -1, 0, u, w);
    }

    private static void quad(VertexConsumer vertices, PoseStack.Pose pose, float x0, float y0, float z0, float x1,
            float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float nx, float ny, float nz,
            float u, float v) {
        vertex(vertices, pose, x0, y0, z0, 0.0F, v, nx, ny, nz);
        vertex(vertices, pose, x1, y1, z1, u, v, nx, ny, nz);
        vertex(vertices, pose, x2, y2, z2, u, 0.0F, nx, ny, nz);
        vertex(vertices, pose, x3, y3, z3, 0.0F, 0.0F, nx, ny, nz);
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z, float u, float v,
            float nx, float ny, float nz) {
        vertices.addVertex(pose, x, y, z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, nx, ny, nz);
    }
}
