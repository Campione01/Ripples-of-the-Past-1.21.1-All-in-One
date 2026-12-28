package rotp.addons.twoh.client.overwrite.fx;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.joml.Vector3f;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.powersystem.standpower.entity.StandEntity;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * The cold layer on a still body in the level.
 * Annihilation takes one unfiltered snapshot and owns its geometry independently of this body's lifetime.
 * <p>
 * The renderer writes the body's quads into vanilla buffer builders (Capture), which Sodium's fast vertex path accepts;
 * the filter then reads them back and passes them on, in the same render event. Handing the renderer the filter itself
 * made Sodium warn that it cannot write to it fast (RA-44).
 */
final class BodyPass {
    /** So long a layer stays that is not renewed. */
    private static final int KEPT_TICKS = 3;

    /**
     * One body's layer.
     *
     * @param whiter 0 to 1: how far its skin is whitened
     * @param cooler 0 to 1: how far its own colours are cooled ({@link TimeLook#tint})
     */
    record Request(long start, float whiter, float cooler) {}

    private static final Map<Integer, Request> REQUESTS = new HashMap<>();
    /** Capture memory kept for the next body; a body draws one layer per render type. */
    private static final ArrayDeque<ByteBufferBuilder> SPARE = new ArrayDeque<>();
    private static final int SPARE_MAX = 4;
    private static boolean nested;

    private BodyPass() {}

    /** A still body's cold layer for the next few ticks, 0 to 1 each; renewed every tick while it lasts. */
    static void tint(int entityId, long now, float whiter, float cooler) {
        REQUESTS.put(entityId, new Request(now, whiter, cooler));
    }

    static void tick(long now) {
        REQUESTS.values().removeIf(r -> now - r.start() > KEPT_TICKS + 1 || now < r.start() - 40);
    }

    static void clear() {
        REQUESTS.clear();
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
        if (nested || event.getMultiBufferSource() instanceof FrozenBody) {
            return;
        }
        LivingEntity e = event.getEntity();
        Request req = REQUESTS.get(e.getId());
        if (req == null || e instanceof StandEntity || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        float age = now() - req.start() + event.getPartialTick();
        if (age < 0 || age > KEPT_TICKS || !inLevel(event.getPoseStack(), e, event.getPartialTick())) {
            return;
        }
        event.setCanceled(true);
        draw(e, event.getRenderer(), event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(),
                event.getPartialTick(), req);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void draw(LivingEntity e, LivingEntityRenderer renderer, PoseStack poseStack,
            MultiBufferSource buffers, int light, float partialTick, Request req) {
        Capture capture = new Capture(buffers);
        float yaw = Mth.lerp(partialTick, e.yRotO, e.getYRot());
        nested = true;
        try {
            renderer.render(e, yaw, partialTick, poseStack, capture, light);
            capture.replay(req);
        }
        finally {
            nested = false;
            capture.free();
        }
    }

    /** Quads with normals are the body's own geometry; lines, text and leashes pass untouched. */
    static boolean filtered(RenderType type) {
        return type.mode() == VertexFormat.Mode.QUADS && type.format().contains(VertexFormatElement.NORMAL);
    }

    /** The body's draw: its own geometry into vanilla builders, one per render type, everything else straight on. */
    static final class Capture implements MultiBufferSource {
        private final MultiBufferSource buffers;
        private final Map<RenderType, BufferBuilder> building = new LinkedHashMap<>();
        private final List<ByteBufferBuilder> memory = new ArrayList<>();
        private boolean replayed;

        Capture(MultiBufferSource buffers) {
            this.buffers = buffers;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            if (!filtered(type)) {
                return buffers.getBuffer(type);
            }
            BufferBuilder builder = building.get(type);
            if (builder == null) {
                ByteBufferBuilder bytes = SPARE.isEmpty() ? new ByteBufferBuilder(8192) : SPARE.pop();
                memory.add(bytes);
                builder = new BufferBuilder(bytes, type.mode(), type.format());
                building.put(type, builder);
            }
            return builder;
        }

        /** Each layer through the filter into the real buffer of its type, in the order the renderer asked for them. */
        void replay(Request req) {
            for (Map.Entry<RenderType, BufferBuilder> layer : building.entrySet()) {
                try (MeshData data = layer.getValue().build()) {
                    if (data != null) {
                        MeshData.DrawState state = data.drawState();
                        BodyPass.replay(data.vertexBuffer(), state.format(), state.vertexCount(),
                                new FilterConsumer(buffers.getBuffer(layer.getKey()), req));
                    }
                }
            }
            replayed = true;
        }

        /** Built and closed layers leave their memory empty for the next body; after a failure it is freed. */
        void free() {
            for (ByteBufferBuilder bytes : memory) {
                if (replayed && SPARE.size() < SPARE_MAX) {
                    SPARE.push(bytes);
                } else {
                    bytes.close();
                }
            }
            memory.clear();
            building.clear();
        }
    }

    /**
     * Hands {@code vertices} vertices of a built layer on, by the format its builder reports (a shader pack's carries
     * more elements, which are left out): position, colour, texture, overlay and light as written, the normal as
     * vanilla's byte decoded (written again, it gives the same byte).
     */
    static void replay(ByteBuffer data, VertexFormat format, int vertices, VertexConsumer into) {
        if (!format.contains(VertexFormatElement.POSITION) || !format.contains(VertexFormatElement.NORMAL)) {
            return;
        }
        ByteBuffer bytes = data.order(ByteOrder.nativeOrder());
        int stride = format.getVertexSize();
        int position = format.getOffset(VertexFormatElement.POSITION);
        int normal = format.getOffset(VertexFormatElement.NORMAL);
        int colour = format.contains(VertexFormatElement.COLOR) ? format.getOffset(VertexFormatElement.COLOR) : -1;
        int uv = format.contains(VertexFormatElement.UV0) ? format.getOffset(VertexFormatElement.UV0) : -1;
        int overlay = format.contains(VertexFormatElement.UV1) ? format.getOffset(VertexFormatElement.UV1) : -1;
        int light = format.contains(VertexFormatElement.UV2) ? format.getOffset(VertexFormatElement.UV2) : -1;
        for (int v = 0; v < vertices; v++) {
            int at = v * stride;
            into.addVertex(bytes.getFloat(at + position), bytes.getFloat(at + position + 4),
                    bytes.getFloat(at + position + 8));
            if (colour >= 0) {
                into.setColor(bytes.get(at + colour) & 0xFF, bytes.get(at + colour + 1) & 0xFF,
                        bytes.get(at + colour + 2) & 0xFF, bytes.get(at + colour + 3) & 0xFF);
            }
            if (uv >= 0) {
                into.setUv(bytes.getFloat(at + uv), bytes.getFloat(at + uv + 4));
            }
            if (overlay >= 0) {
                into.setUv1(bytes.getShort(at + overlay), bytes.getShort(at + overlay + 2));
            }
            if (light >= 0) {
                into.setUv2(bytes.getShort(at + light), bytes.getShort(at + light + 2));
            }
            into.setNormal(bytes.get(at + normal) / 127F, bytes.get(at + normal + 1) / 127F,
                    bytes.get(at + normal + 2) / 127F);
        }
    }

    // ---------------------------------------------------------------------------------------------- the filter
    /**
     * A vertex consumer that gathers each quad of the body and hands it on whitened and cooled. It is the skin itself that is
     * whitened: plain quads over it would show where the skin is empty. A vertex is complete at its normal (the last element of
     * every entity format), a quad at four vertices. Only replay writes to it.
     */
    static final class FilterConsumer implements VertexConsumer {
        /** Of a vertex: its place and its texture coordinates. */
        private static final int STRIDE = 5;
        private final VertexConsumer out;
        private final Request req;
        private final float[] poly = new float[4 * STRIDE];
        private final int[] colour = new int[4];
        private int overlayPacked;
        private int lightPacked;
        private float nx, ny = 1, nz;
        private int n;

        FilterConsumer(VertexConsumer out, Request req) {
            this.out = out;
            this.req = req;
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

        private void quad() {
            overlayPacked = whitened(overlayPacked, req.whiter());
            for (int v = 0; v < 4; v++) {
                int c = colour[v];
                int o = v * STRIDE;
                int argb = c & 0xFF000000 | Math.round((c >> 16 & 255) * TimeLook.tint(0, req.cooler())) << 16
                        | Math.round((c >> 8 & 255) * TimeLook.tint(1, req.cooler())) << 8
                        | Math.round((c & 255) * TimeLook.tint(2, req.cooler()));
                out.addVertex(poly[o], poly[o + 1], poly[o + 2], argb, poly[o + 3], poly[o + 4], overlayPacked, lightPacked, nx, ny, nz);
            }
        }

        /**
         * The game's own overlay for a body, whitened by {@code share} of the way, 0 to 1. A body that has just been hurt keeps
         * its red: the one picture has either.
         */
        static int whitened(int packed, float share) {
            int row = packed >>> 16;
            if (row < OverlayTexture.WHITE_OVERLAY_V) {
                return packed;
            }
            // OverlayTexture: its last column is three quarters white
            int column = Math.max(packed & 0xFFFF, Math.round(FxMath.clamp01(share / 0.75F) * 15));
            return OverlayTexture.pack(column, row);
        }
    }
}
