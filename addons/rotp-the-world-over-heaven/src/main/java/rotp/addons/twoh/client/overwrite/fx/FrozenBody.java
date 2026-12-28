package rotp.addons.twoh.client.overwrite.fx;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.overwrite.fx.FrozenMesh.Cell;
import rotp.addons.twoh.client.overwrite.fx.FrozenMesh.Vertex;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;

/**
 * Record one pass through the actual renderer, including its model variant, skin, equipment and render offset, in its
 * natural colours: a kill's body where it lies after vanilla's red death fall, an erased or executed body in its living
 * pose. The renderer writes into vanilla buffer builders (the vertex paths of Sodium and Iris accept them), read back
 * by the format they report. Only textured faces enter the picture; glint, name tags, leashes and the dispatcher's
 * fire and shadow passes do not. Drawing the picture later needs neither the entity nor its renderer.
 */
final class FrozenBody implements MultiBufferSource {
    private final FrozenMesh<RenderType> mesh;
    private final int light;
    private final Map<RenderType, BufferBuilder> building = new LinkedHashMap<>();
    private final List<ByteBufferBuilder> memory = new ArrayList<>();
    static WeakReference<Entity> capturing = new WeakReference<>(null);
    static boolean spectator;

    private FrozenBody(LivingEntity body, int light) {
        mesh = new FrozenMesh<>(Math.max(body.getBbHeight(), body.getBbWidth()));
        this.light = light;
    }

    /** {@code keepPose}: a killed body as it lies; else the living pose even if it has begun to tip over. */
    static FrozenBody capture(EntityRenderDispatcher dispatcher, LivingEntity body, float partial, boolean keepPose) {
        EntityRenderer<? super LivingEntity> renderer = dispatcher.getRenderer(body);
        int light = renderer.getPackedLightCoords(body, partial);
        FrozenBody snapshot = new FrozenBody(body, light);
        PoseStack pose = new PoseStack();
        int deathTime = body.deathTime;
        var previous = capturing;
        boolean previousSpectator = spectator;
        spectator = body.isSpectator();
        capturing = new WeakReference<>(body);
        try {
            if (!keepPose) {
                body.deathTime = 0;
            }
            Vec3 offset = renderer.getRenderOffset(body, partial);
            pose.translate(offset.x, offset.y, offset.z);
            float yaw = Mth.rotLerp(partial, body.yRotO, body.getYRot());
            if (!LookRenderer.drawBare(dispatcher, body, yaw, partial, pose, snapshot, light)) {
                renderer.render(body, yaw, partial, pose, snapshot, light);
            }
            snapshot.read();
        } finally {
            body.deathTime = deathTime;
            capturing = previous;
            spectator = previousSpectator;
            snapshot.free();
        }
        return snapshot;
    }

    /** The recorded extent from the feet, or null. */
    @Nullable
    AABB bounds() {
        return mesh.bounds();
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        // One builder per type, as vanilla's buffer source hands out; never a live world buffer.
        BufferBuilder builder = building.get(type);
        if (builder == null) {
            ByteBufferBuilder bytes = new ByteBufferBuilder(1536);
            memory.add(bytes);
            builder = new BufferBuilder(bytes, type.mode(), type.format());
            building.put(type, builder);
        }
        return builder;
    }

    private static boolean textured(RenderType type) {
        return type.mode() == VertexFormat.Mode.QUADS
                && type.format().contains(VertexFormatElement.NORMAL) && type.format().contains(VertexFormatElement.UV0);
    }

    private void read() {
        for (Map.Entry<RenderType, BufferBuilder> layer : building.entrySet()) {
            if (!textured(layer.getKey())) continue;
            try (MeshData data = layer.getValue().build()) {
                if (data != null) read(layer.getKey(), data);
            }
        }
    }

    /** The vertices by the format the builder reports (a shader pack's may carry more elements). */
    private void read(RenderType type, MeshData data) {
        MeshData.DrawState state = data.drawState();
        VertexFormat format = state.format();
        if (state.mode() != VertexFormat.Mode.QUADS || !format.contains(VertexFormatElement.POSITION)
                || !format.contains(VertexFormatElement.UV0) || !format.contains(VertexFormatElement.NORMAL)) {
            return;
        }
        ByteBuffer bytes = data.vertexBuffer().order(ByteOrder.nativeOrder());
        int stride = format.getVertexSize();
        int position = format.getOffset(VertexFormatElement.POSITION);
        int uv = format.getOffset(VertexFormatElement.UV0);
        int normal = format.getOffset(VertexFormatElement.NORMAL);
        int colour = format.contains(VertexFormatElement.COLOR) ? format.getOffset(VertexFormatElement.COLOR) : -1;
        int lightmap = format.contains(VertexFormatElement.UV2) ? format.getOffset(VertexFormatElement.UV2) : -1;
        Vertex[] corners = new Vertex[4];
        for (int quad = 0; quad + 3 < state.vertexCount(); quad += 4) {
            for (int k = 0; k < 4; k++) {
                int at = (quad + k) * stride;
                int argb = colour < 0 ? -1 : (bytes.get(at + colour + 3) & 0xFF) << 24
                        | (bytes.get(at + colour) & 0xFF) << 16 | (bytes.get(at + colour + 1) & 0xFF) << 8
                        | bytes.get(at + colour + 2) & 0xFF;
                int packed = lightmap < 0 ? light
                        : bytes.getShort(at + lightmap) & 0xFFFF | (bytes.getShort(at + lightmap + 2) & 0xFFFF) << 16;
                corners[k] = new Vertex(bytes.getFloat(at + position), bytes.getFloat(at + position + 4),
                        bytes.getFloat(at + position + 8), bytes.getFloat(at + uv), bytes.getFloat(at + uv + 4), argb,
                        packed, bytes.get(at + normal) / 127F, bytes.get(at + normal + 1) / 127F,
                        bytes.get(at + normal + 2) / 127F);
            }
            mesh.add(type, corners[0], corners[1], corners[2], corners[3]);
        }
    }

    private void free() {
        building.clear();
        memory.forEach(ByteBufferBuilder::close);
        memory.clear();
    }

    /**
     * Draws the picture with its feet at {@code at} (camera-relative): shrunk by {@code scale} toward {@code centre}
     * (camera-relative), and twisted on the camera plane when the screen pass missed the frame.
     */
    void draw(MultiBufferSource buffers, Vec3 at, float scale, Vec3 centre, @Nullable FrozenMesh.Twist twist) {
        if (scale <= 0F) return;
        float[] p = new float[3];
        float cx = (float) centre.x;
        float cy = (float) centre.y;
        float cz = (float) centre.z;
        for (Map.Entry<RenderType, List<Cell>> layer : mesh.layers.entrySet()) {
            VertexConsumer out = buffers.getBuffer(layer.getKey());
            for (Cell cell : layer.getValue()) {
                emit(out, at, cell.a(), p, cx, cy, cz, scale, twist);
                emit(out, at, cell.b(), p, cx, cy, cz, scale, twist);
                emit(out, at, cell.c(), p, cx, cy, cz, scale, twist);
                emit(out, at, cell.d(), p, cx, cy, cz, scale, twist);
            }
        }
    }

    private static void emit(VertexConsumer out, Vec3 at, Vertex v, float[] p, float cx, float cy, float cz, float scale,
            @Nullable FrozenMesh.Twist twist) {
        p[0] = (float) at.x + v.x();
        p[1] = (float) at.y + v.y();
        p[2] = (float) at.z + v.z();
        FrozenMesh.place(p, cx, cy, cz, scale, twist);
        out.addVertex(p[0], p[1], p[2], v.color(), v.u(), v.v(), OverlayTexture.NO_OVERLAY, v.light(),
                v.nx(), v.ny(), v.nz());
    }
}
