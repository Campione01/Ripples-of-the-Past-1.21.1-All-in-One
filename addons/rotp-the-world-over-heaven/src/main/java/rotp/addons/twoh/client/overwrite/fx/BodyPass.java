package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.joml.Vector3f;

import rotp.addons.twoh.client.canonfx.refvideo.EraseTwirl;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.powersystem.standpower.entity.StandEntity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * What the effects do to a body itself (gate sheets 02-04; the erase by ADDENDUM-55 sections 10 to 11.2): a flash over it
 * (harm's white, the revive's white at tick 12), the revive's build from the feet up under a rising line with a gold
 * tint, and the erase's collapse, in which the body shrinks to the centre of the twirl's region between ticks 3 and 10
 * (EraseTwirl.collapseScale) and is then not drawn until the erase is over. The body is drawn again through a filter on
 * its vertices (its own render types, textures and light); a body already gone from the level (an erased one) is drawn
 * from the copy kept when it left. Stands are never drawn this way.
 */
final class BodyPass {
    enum Mode { FLASH, BUILD, COLLAPSE, TINT }

    static final class Request {
        final Mode mode;
        final long start;
        final int ticks;
        final int rgb;
        final float alpha;
        final double feetY;
        final double height;
        final Vec3 centre;
        /** The cold layer's hold on the body's own colours (TINT), 0..1. */
        final float tint;

        Request(Mode mode, long start, int ticks, int rgb, float alpha, double feetY, double height, Vec3 centre) {
            this(mode, start, ticks, rgb, alpha, feetY, height, centre, 0F);
        }

        Request(Mode mode, long start, int ticks, int rgb, float alpha, double feetY, double height, Vec3 centre,
                float tint) {
            this.tint = tint;
            this.mode = mode;
            this.start = start;
            this.ticks = ticks;
            this.rgb = rgb;
            this.alpha = alpha;
            this.feetY = feetY;
            this.height = height;
            this.centre = centre;
        }
    }

    private static final Map<Integer, Request> REQUESTS = new HashMap<>();
    /** Empty since the erase stopped burning cells; kept while OwFx still clears it every frame. */
    private static final List<float[]> BURNING = new ArrayList<>();
    private static boolean nested;

    private BodyPass() {}

    static void flash(int entityId, long start, int ticks, int rgb, float alpha) {
        Request old = REQUESTS.get(entityId);
        if (old != null && old.mode != Mode.FLASH && old.mode != Mode.TINT && old.start + old.ticks > start) {
            return;
        }
        REQUESTS.put(entityId, new Request(Mode.FLASH, start, ticks, rgb, alpha, 0, 0, Vec3.ZERO));
    }

    /**
     * A still body's cold layer for the next few ticks: its colours cooled by {@code strength} and a faint {@code rgb}
     * overlay of {@code alpha}. Renewed every tick while it lasts; a flash, a build or a collapse goes first.
     */
    static void tint(int entityId, long now, int rgb, float alpha, float strength) {
        Request old = REQUESTS.get(entityId);
        if (old != null && old.mode != Mode.TINT && now - old.start <= old.ticks) {
            return;
        }
        REQUESTS.put(entityId, new Request(Mode.TINT, now, 3, rgb, alpha, 0, 0, Vec3.ZERO, strength));
    }

    static void build(int entityId, long start, double feetY, double height) {
        REQUESTS.put(entityId, new Request(Mode.BUILD, start, FxMath.REVIVE_FLASH_AT + 2, FxShapes.GOLD, 0.3F,
                feetY, height, Vec3.ZERO));
    }

    /** The erase: the body shrinks toward {@code centre} (world) and stays hidden for the erase's 40 ticks. */
    static void collapse(int entityId, long start, Vec3 centre) {
        REQUESTS.put(entityId, new Request(Mode.COLLAPSE, start, EraseTwirl.ERASE_TICKS, FxShapes.WHITE, 0F, 0, 0, centre));
    }

    /** The body's scale about the centre at {@code age} ticks; 1 for the flash and the build. */
    static float scale(Request req, float age) {
        return req.mode == Mode.COLLAPSE ? (float) EraseTwirl.collapseScale(age) : 1F;
    }

    static boolean has(int entityId, Mode mode) {
        Request r = REQUESTS.get(entityId);
        return r != null && r.mode == mode;
    }

    static void tick(long now) {
        for (Iterator<Request> it = REQUESTS.values().iterator(); it.hasNext();) {
            Request r = it.next();
            if (now - r.start > r.ticks + 1 || now < r.start - 40) {
                it.remove();
            }
        }
    }

    static void clear() {
        REQUESTS.clear();
        BURNING.clear();
    }

    static List<float[]> burning() {
        return BURNING;
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    /** Only a body drawn in the level (its pose sits where it stands from the camera), never a screen's preview. */
    private static boolean inLevel(PoseStack poseStack, LivingEntity e, float partialTick) {
        Vector3f t = poseStack.last().pose().getTranslation(new Vector3f());
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 rel = e.getPosition(partialTick).subtract(cam);
        double dx = t.x - rel.x, dy = t.y - rel.y, dz = t.z - rel.z;
        return dx * dx + dy * dy + dz * dz < 1.0;
    }

    static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        if (nested) {
            return;
        }
        LivingEntity e = event.getEntity();
        Request req = REQUESTS.get(e.getId());
        if (req == null || e instanceof StandEntity || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        float age = now() - req.start + event.getPartialTick();
        if (age < 0 || age > req.ticks || !inLevel(event.getPoseStack(), e, event.getPartialTick())) {
            return;
        }
        event.setCanceled(true);
        if (scale(req, age) <= 0F) {
            return;
        }
        draw(e, event.getRenderer(), event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(),
                event.getPartialTick(), req, age, null);
    }

    /** An erased body the level no longer holds, drawn where it stood until its collapse is over. */
    static void drawDetached(LivingEntity e, PoseStack poseStack, MultiBufferSource buffers, float partialTick) {
        Request req = REQUESTS.get(e.getId());
        if (req == null || req.mode != Mode.COLLAPSE) {
            return;
        }
        float age = now() - req.start + partialTick;
        if (age < 0 || age > req.ticks || scale(req, age) <= 0F) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 at = e.getPosition(partialTick).subtract(cam);
        draw(e, null, poseStack, buffers, dispatcher.getPackedLightCoords(e, partialTick), partialTick, req, age, at);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void draw(LivingEntity e, LivingEntityRenderer renderer, PoseStack poseStack,
            MultiBufferSource buffers, int light, float partialTick, Request req, float age, Vec3 detachedAt) {
        Minecraft mc = Minecraft.getInstance();
        Filter filter = new Filter(req, age, mc.gameRenderer.getMainCamera().getPosition());
        MultiBufferSource wrapped = type -> {
            VertexConsumer out = buffers.getBuffer(type);
            // quads with normals: the body's own geometry; lines, text and leashes pass untouched
            return type.mode() == VertexFormat.Mode.QUADS && type.format().contains(VertexFormatElement.NORMAL)
                    ? new FilterConsumer(out, filter) : out;
        };
        float yaw = Mth.lerp(partialTick, e.yRotO, e.getYRot());
        nested = true;
        try {
            if (detachedAt != null) {
                EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
                dispatcher.setRenderShadow(false);
                try {
                    dispatcher.render(e, detachedAt.x, detachedAt.y, detachedAt.z, yaw, partialTick, poseStack, wrapped,
                            light);
                }
                finally {
                    dispatcher.setRenderShadow(mc.options.entityShadows().get());
                }
            }
            else {
                renderer.render(e, yaw, partialTick, poseStack, wrapped, light);
            }
        }
        finally {
            nested = false;
        }
        filter.overlays(buffers);
    }

    // ---------------------------------------------------------------------------------------------- the filter
    /** One body's draw: what each quad becomes and the quads kept for an overlay. */
    static final class Filter {
        final Request req;
        final float age;
        final Vec3 cam;
        final double top;
        final float scale;
        final float cx;
        final float cy;
        final float cz;
        final List<float[]> overlay = new ArrayList<>();
        final boolean keepOverlay;

        Filter(Request req, float age, Vec3 cam) {
            this.req = req;
            this.age = age;
            this.cam = cam;
            this.top = req.mode == Mode.BUILD ? FxMath.reviveBuildTop(age, req.feetY, req.height) - cam.y : 0;
            this.scale = BodyPass.scale(req, age);
            // the vertices come camera-relative
            this.cx = (float) (req.centre.x - cam.x);
            this.cy = (float) (req.centre.y - cam.y);
            this.cz = (float) (req.centre.z - cam.z);
            this.keepOverlay = overlayAlpha() > 0.01F;
        }

        float overlayAlpha() {
            return switch (req.mode) {
                case FLASH -> req.alpha * FxMath.clamp01(1 - age / req.ticks);
                case BUILD -> age >= FxMath.REVIVE_FLASH_AT ? (age < FxMath.REVIVE_FLASH_AT + 2 ? 0.85F : 0F)
                        : age >= FxMath.REVIVE_BUILD_FROM + 1 ? 0.3F : 0F;
                case COLLAPSE -> 0F;
                case TINT -> req.alpha;
            };
        }

        int overlayRgb() {
            return req.mode == Mode.BUILD && age < FxMath.REVIVE_FLASH_AT ? FxShapes.GOLD : req.rgb;
        }

        void keep(float[] xyz12) {
            if (keepOverlay && overlay.size() < 4096) {
                overlay.add(xyz12.clone());
            }
        }

        void overlays(MultiBufferSource buffers) {
            float alpha = overlayAlpha();
            if (overlay.isEmpty() || alpha <= 0.01F) {
                return;
            }
            int argb = Math.round(FxMath.clamp01(alpha) * 255) << 24 | overlayRgb();
            VertexConsumer out = buffers.getBuffer(FxBatch.glass());
            for (float[] q : overlay) {
                for (int v = 0; v < 4; v++) {
                    FxBatch.vertex(out, q[v * 3], q[v * 3 + 1], q[v * 3 + 2], argb);
                }
            }
        }
    }

    /**
     * A vertex consumer that gathers each quad of the body and hands the filter's result on. A vertex is complete at
     * its normal (the last element of every entity format), a quad at four vertices.
     */
    static final class FilterConsumer implements VertexConsumer {
        private static final int STRIDE = 9;
        private final VertexConsumer out;
        private final Filter filter;
        private final float[] poly = new float[4 * STRIDE];
        private final int[] colour = new int[4];
        private int overlayPacked;
        private int lightPacked;
        private float nx, ny = 1, nz;
        private int n;

        FilterConsumer(VertexConsumer out, Filter filter) {
            this.out = out;
            this.filter = filter;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (n >= 4) {
                n = 0;
            }
            int o = n * STRIDE;
            poly[o] = x;
            poly[o + 1] = y;
            poly[o + 2] = z;
            colour[n] = 0xFFFFFFFF;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            colour[n] = a << 24 | r << 16 | g << 8 | b;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            int o = n * STRIDE;
            poly[o + 3] = u;
            poly[o + 4] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            overlayPacked = u & 0xFFFF | v << 16;
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            lightPacked = u & 0xFFFF | v << 16;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            nx = x;
            ny = y;
            nz = z;
            n++;
            if (n == 4) {
                quad();
                n = 0;
            }
            return this;
        }

        private final float[] xyz = new float[12];
        private final float[] clipped = new float[6 * STRIDE];

        private void quad() {
            for (int v = 0; v < 4; v++) {
                int c = colour[v];
                int o = v * STRIDE;
                poly[o + 5] = (c >> 16 & 255) / 255F;
                poly[o + 6] = (c >> 8 & 255) / 255F;
                poly[o + 7] = (c & 255) / 255F;
                poly[o + 8] = (c >>> 24) / 255F;
            }
            switch (filter.req.mode) {
                case FLASH -> {
                    emitPolygon(poly, 4);
                }
                case TINT -> {
                    for (int v = 0; v < 4; v++) {
                        int o = v * STRIDE;
                        poly[o + 5] *= TimeLook.tint(0, filter.req.tint);
                        poly[o + 6] *= TimeLook.tint(1, filter.req.tint);
                        poly[o + 7] *= TimeLook.tint(2, filter.req.tint);
                    }
                    emitPolygon(poly, 4);
                }
                case BUILD -> {
                    int count = FxMath.clipBelow(poly, 4, STRIDE, (float) filter.top, clipped);
                    if (count >= 3) {
                        emitPolygon(clipped, count);
                    }
                }
                case COLLAPSE -> {
                    if (filter.scale <= 0F) {
                        return;
                    }
                    for (int v = 0; v < 4; v++) {
                        EraseTwirl.toward(poly, v * STRIDE, filter.cx, filter.cy, filter.cz, filter.scale);
                    }
                    emitPolygon(poly, 4);
                }
            }
        }

        /** Emits a polygon of 3 to 5 vertices as quads, and keeps it for the overlay. */
        private void emitPolygon(float[] p, int count) {
            emitQuad(p, 0, 1, 2, count > 3 ? 3 : 2);
            if (count == 5) {
                emitQuad(p, 0, 3, 4, 4);
            }
        }

        private void emitQuad(float[] p, int a, int b, int c, int d) {
            int[] order = {a, b, c, d};
            for (int k = 0; k < 4; k++) {
                int o = order[k] * STRIDE;
                xyz[k * 3] = p[o];
                xyz[k * 3 + 1] = p[o + 1];
                xyz[k * 3 + 2] = p[o + 2];
                int argb = Math.round(p[o + 8] * 255) << 24 | Math.round(p[o + 5] * 255) << 16
                        | Math.round(p[o + 6] * 255) << 8 | Math.round(p[o + 7] * 255);
                out.addVertex(p[o], p[o + 1], p[o + 2], argb, p[o + 3], p[o + 4], overlayPacked, lightPacked, nx, ny,
                        nz);
            }
            filter.keep(xyz);
        }
    }
}
