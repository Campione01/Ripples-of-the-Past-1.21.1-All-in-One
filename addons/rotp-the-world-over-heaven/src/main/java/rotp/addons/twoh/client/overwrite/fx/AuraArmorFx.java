package rotp.addons.twoh.client.overwrite.fx;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.LivingEntityRenderLayerContext;
import rotp.core.api.client.render.LivingEntityRenderLayerProvider;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The Aura Armor flash (frontend brief 8, gate sheet 05) on whichever body was hit, the user or his Stand: the body
 * drawn once more as a shell pushed out by one model texel on a fully blocked hit and a little over half of it on a
 * reduced one, gold outside and warm white along the body, 6 or 4 ticks. A blocked hit adds a small ripple and sparks
 * where it landed, facing the attacker when the payload says where the hit came from and the viewer when it does not.
 * The server sends at most one a user per 5 ticks; a hit while a flash still shows renews it and keeps the stronger.
 * The shell is made in the core's living-layer pass (it runs for players, mobs and Stands alike), from the model's own
 * posed quads: each quad grown as its box would grow, and only those facing away from the camera drawn, so the body
 * hides the shell's near side and only its outline shows.
 */
final class AuraArmorFx implements LivingEntityRenderLayerProvider {
    record Flash(long start, boolean blocked, @Nullable Vec3 from) {}

    private static final Map<Integer, Flash> FLASHES = new HashMap<>();

    static void hit(int entityId, boolean blocked, @Nullable Vec3 from, long now) {
        Flash old = FLASHES.get(entityId);
        boolean live = old != null && now - old.start() < FxMath.auraTicks(old.blocked());
        FLASHES.put(entityId, new Flash(now, blocked || live && old.blocked(), from != null ? from
                : live ? old.from() : null));
    }

    static void tick(long now) {
        for (Iterator<Flash> it = FLASHES.values().iterator(); it.hasNext();) {
            Flash f = it.next();
            if (now - f.start() > FxMath.AURA_BLOCKED_TICKS + 1 || now < f.start() - 40) {
                it.remove();
            }
        }
    }

    static void clear() {
        FLASHES.clear();
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    // ---------------------------------------------------------------------------------------------- the shell
    @Override
    public void render(LivingEntityRenderLayerContext context) {
        LivingEntity e = context.entity();
        Flash flash = FLASHES.get(e.getId());
        if (flash == null || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        float age = now() - flash.start() + context.partialTick();
        float alpha = FxMath.auraAlpha(flash.blocked(), age);
        if (age < 0 || alpha <= 0.01F || !inLevel(context, e)) {
            return;
        }
        Capture capture = new Capture();
        context.renderModel(capture, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
        if (capture.quads == 0) {
            return;
        }
        float outer = FxMath.shellWidth(flash.blocked(), e.getScale());
        int gold = Math.round(alpha * 255) << 24 | FxShapes.GOLD;
        int warm = Math.round(alpha * 255) << 24 | FxShapes.WARM;
        // a queue type per shell keeps the gold shell under the warm one
        shell(capture, outer, gold, context.getBuffer(FxBatch.glass()));
        shell(capture, outer / 2, warm, context.getBuffer(FxBatch.glass()));
    }

    /** The model's origin sits by the body as seen from the camera only in the level, never in a screen's preview. */
    private static boolean inLevel(LivingEntityRenderLayerContext context, LivingEntity e) {
        Vector3f t = context.poseStack().last().pose().getTranslation(new Vector3f());
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 rel = e.getPosition(context.partialTick()).subtract(cam);
        double reach = 2.5 * Math.max(1F, e.getScale()) + e.getBbHeight();
        return t.distanceSquared((float) rel.x, (float) rel.y, (float) rel.z) < reach * reach;
    }

    private static void shell(Capture c, float w, int argb, VertexConsumer out) {
        float[] q = new float[12];
        float[] grown = new float[12];
        for (int i = 0; i < c.quads; i++) {
            System.arraycopy(c.pos, i * 12, q, 0, 12);
            float nx = c.normal[i * 3], ny = c.normal[i * 3 + 1], nz = c.normal[i * 3 + 2];
            FxMath.growQuad(q, nx, ny, nz, w, grown);
            if (!FxMath.facesAway(grown, nx, ny, nz)) {
                continue;
            }
            for (int v = 0; v < 4; v++) {
                FxBatch.vertex(out, grown[v * 3], grown[v * 3 + 1], grown[v * 3 + 2], argb);
            }
        }
    }

    /** Gathers the posed model's quads: four corners and the face's normal each, already in camera space. */
    static final class Capture implements VertexConsumer {
        float[] pos = new float[96 * 12];
        float[] normal = new float[96 * 3];
        int quads;
        private int n;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (quads * 12 + 12 > pos.length) {
                pos = Arrays.copyOf(pos, pos.length * 2);
                normal = Arrays.copyOf(normal, normal.length * 2);
            }
            int o = quads * 12 + n * 3;
            pos[o] = x;
            pos[o + 1] = y;
            pos[o + 2] = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            if (n == 0) {
                normal[quads * 3] = x;
                normal[quads * 3 + 1] = y;
                normal[quads * 3 + 2] = z;
            }
            n++;
            if (n == 4) {
                n = 0;
                quads++;
            }
            return this;
        }
    }

    // ---------------------------------------------------------------------------------------------- the ripple
    /** A blocked hit: two small rings and six sparks where it landed, on the side it came from (or the viewer's). */
    static void render(FxBatch b, long now, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        for (Map.Entry<Integer, Flash> entry : FLASHES.entrySet()) {
            Flash flash = entry.getValue();
            float age = now - flash.start() + partialTick;
            float k = FxMath.clamp01(1 - age / FxMath.AURA_BLOCKED_TICKS);
            Entity e = mc.level.getEntity(entry.getKey());
            if (!flash.blocked() || k <= 0 || age < 0 || e == null || FxShapes.viewerInside(e)) {
                continue;
            }
            Vec3 chest = FxShapes.chest(e, partialTick);
            Vec3 dir = flash.from() != null ? flash.from() : b.camera().subtract(chest);
            if (dir.lengthSqr() < 1e-6) {
                continue;
            }
            dir = new Vec3(dir.x, flash.from() != null ? dir.y : 0, dir.z).normalize();
            Vec3 front = chest.add(dir.scale(e.getBbWidth() * 0.5 + 0.18));
            for (int lag = 0; lag <= 2; lag += 2) {
                float a = age - lag;
                if (a < 0) {
                    continue;
                }
                FxShapes.ring(b, front, 0.16F + 0.09F * a, FxMath.PX, lag == 0 ? FxShapes.WARM : FxShapes.GOLD, k,
                        dir, 0, 0);
            }
            for (int i = 0; i < 6; i++) {
                double vx = dir.x * 0.6 + (FxMath.hash(entry.getKey(), i, 1) - 0.5);
                double vy = dir.y * 0.6 + (FxMath.hash(entry.getKey(), i, 2) - 0.5);
                double vz = dir.z * 0.6 + (FxMath.hash(entry.getKey(), i, 3) - 0.5);
                double s = 0.1 * (age + 1);
                b.square(front.x + vx * s, front.y + vy * s, front.z + vz * s, 1.2F * FxMath.PX,
                        i % 2 == 0 ? FxShapes.GOLD : FxShapes.WARM, k);
            }
        }
    }
}
