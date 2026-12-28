package rotp.core.client.entityrender.stand.aura;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.rendertype.TransformingVertexWriter;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The Stand aura's mist style. Without a shader pack it is the mask composite stand_aura_mist.fsh (these constants feed
 * its uniforms). Under a pack, which gets no mask composite, it is soft translucent quads born on the body's surface:
 * each tick a few dozen are placed on the model's faces (drawn into a recording consumer, so any entity model works),
 * mostly where a face is seen edge-on, pushed a little out along its normal; they keep their place in the world, rise
 * slowly, swell and fade. They go the Stands' way, composited after the pack's final image: a pack's own programs drop
 * or flatten such faint alpha (ITRP's beacon beam discards under 0.9, its entities ignore vertex alpha).
 */
final class StandAuraMist {
    static final float WIDTH_BLOCKS = 0.30F;
    static final float INNER = 0.25F;
    static final float PLUME = 1.3F;
    static final float ALPHA = 0.75F;
    static final float FREQUENCY = 1.7F;
    static final float RISE = 0.022F;
    static final float WHITEN = 0.2F;
    static final float DEPTH_WRITE_FLOOR = 0.35F;
    /** The noise time wraps so that the shader's hash keeps its precision; one step of the pattern every ten minutes. */
    static final int NOISE_TIME_WRAP = 12000;

    static final int PUFFS_PER_TICK = 28;
    static final int PUFF_LIFE = 22;
    static final float PUFF_OUT = 0.02F;
    static final float PUFF_OUT_SPAN = 0.06F;
    static final float PUFF_START_RADIUS = 0.07F;
    static final float PUFF_END_RADIUS = 0.15F;
    /** Times globalAlpha: 0.09 at the default. */
    static final float PUFF_ALPHA = 0.1F;
    static final float PUFF_RISE = 0.011F;
    static final float PUFF_SIDE_DRIFT = 0.006F;
    static final float PUFF_TOWARD_EYE = 0.45F;
    static final float PUFF_FADE_IN = 4.0F;
    static final float PUFF_FADE_OUT = 10.0F;
    /** Faces turned up give fewer puffs, or the rising puffs stack into a cloud over the head. */
    static final float PUFF_TOP_DAMPING = 0.7F;
    static final int MAX_QUADS = 4096;
    private static final int FORGET_AFTER_FRAMES = 240;

    private static final Map<Entity, Emitter> EMITTERS = new WeakHashMap<>();
    private static long frame;

    private StandAuraMist() {}

    static float widthBlocks(StandAuraSettings settings) {
        return WIDTH_BLOCKS * settings.auraThickness / 0.45F;
    }

    static float reachBlocks(StandAuraSettings settings) {
        return widthBlocks(settings) * (1.0F + PLUME);
    }

    /** The clip padding, in shape units, that the mist round an entity this far away needs. */
    static float shapePadding(float distance, float projectionScaleY, StandAuraSettings settings) {
        float scale = Float.isFinite(projectionScaleY) && projectionScaleY > 0.0F ? projectionScaleY : 1.4281F;
        return Mth.clamp(reachBlocks(settings) * scale / Math.max(distance, 0.5F) + 0.02F, 0.08F, 1.0F);
    }

    static float noiseTime(int tickCount, float partialTick) {
        return Math.floorMod(tickCount, NOISE_TIME_WRAP) + partialTick;
    }

    /**
     * Draws the entity's puffs this frame, first placing the ticks' new ones on its model's current faces.
     *
     * @param drawModel draws the entity's posed model into the given consumer (camera-relative world coordinates)
     */
    static void render(
            Entity entity,
            int color,
            float alpha,
            Function<RenderType, VertexConsumer> buffers,
            float partialTick,
            Consumer<VertexConsumer> drawModel) {
        if (EntityMaskPostEffect.isCapturePass()
                || ClientRenderCompatibility.isIrisShadowPass()
                || alpha <= 0.0F) {
            return;
        }
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 eye = camera.getPosition();
        float time = entity.tickCount + partialTick;
        int now = Mth.floor(time);
        Emitter emitter = EMITTERS.get(entity);
        if (emitter == null || now < emitter.lastTick - 1) {
            emitter = new Emitter(now - 1);
            EMITTERS.put(entity, emitter);
        }
        emitter.seenFrame = frame;
        if (now > emitter.lastTick) {
            QuadRecorder recorder = new QuadRecorder();
            drawModel.accept(recorder);
            Quads quads = recorder.finish();
            Emitter target = emitter;
            for (int tick = Math.max(emitter.lastTick + 1, now - PUFF_LIFE); tick <= now; tick++) {
                emit(quads, 0.0D, 0.0D, 0.0D, tick, entity.getId(),
                        (x, y, z, driftX, driftY, driftZ, birth, seed) -> target.add(
                                new Puff(x + eye.x, y + eye.y, z + eye.z, driftX, driftY, driftZ, birth, seed)));
            }
            emitter.lastTick = now;
        }
        emitter.forgetBefore(time - PUFF_LIFE);
        if (emitter.puffs.isEmpty()) {
            return;
        }
        StandAuraSettings settings = ClientModSettings.getSettingsReadOnly().standAura;
        // The texture holds the puff's shape over its peak, so that the shape and noise stay under 1.
        float strength = PUFF_ALPHA * Mth.clamp(settings.globalAlpha, 0.0F, 2.0F) * Mth.clamp(alpha, 0.0F, 1.0F)
                * StandAuraMistTexture.PEAK;
        float[] rgb = {(color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F};
        VertexConsumer vertices = buffers.apply(
                ModRenderTypes.standEmissiveNoDepthWrite(StandAuraMistTexture.id()));
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        for (Puff puff : emitter.puffs) {
            float age = time - puff.birth;
            if (age < 0.0F || age >= PUFF_LIFE) {
                continue;
            }
            float fade = Math.min(1.0F, age / PUFF_FADE_IN) * Math.min(1.0F, (PUFF_LIFE - age) / PUFF_FADE_OUT);
            float puffAlpha = Math.min(strength * fade, 1.0F);
            if (puffAlpha <= 0.002F) {
                continue;
            }
            float radius = PUFF_START_RADIUS + (PUFF_END_RADIUS - PUFF_START_RADIUS) * (age / PUFF_LIFE);
            double x = puff.x + puff.driftX * age;
            double y = puff.y + puff.driftY * age;
            double z = puff.z + puff.driftZ * age;
            double towardX = eye.x - x;
            double towardY = eye.y - y;
            double towardZ = eye.z - z;
            double length = Math.sqrt(towardX * towardX + towardY * towardY + towardZ * towardZ);
            if (length < 1.0E-4D) {
                continue;
            }
            // Moved toward the eye so that the flat quad does not cut into the body behind it.
            double pull = radius * PUFF_TOWARD_EYE / length;
            float cx = (float) (x + towardX * pull - eye.x);
            float cy = (float) (y + towardY * pull - eye.y);
            float cz = (float) (z + towardZ * pull - eye.z);
            float[] uv = StandAuraMistTexture.tileCorners(puff.seed);
            putCorner(vertices, cx, cy, cz, left, up, radius, -1.0F, -1.0F, uv[0], uv[1], rgb, puffAlpha);
            putCorner(vertices, cx, cy, cz, left, up, radius, 1.0F, -1.0F, uv[2], uv[3], rgb, puffAlpha);
            putCorner(vertices, cx, cy, cz, left, up, radius, 1.0F, 1.0F, uv[4], uv[5], rgb, puffAlpha);
            putCorner(vertices, cx, cy, cz, left, up, radius, -1.0F, 1.0F, uv[6], uv[7], rgb, puffAlpha);
        }
    }

    /** The normal points up: the entity shader's two diffuse lights then give the full colour from any side. */
    private static void putCorner(VertexConsumer vertices, float cx, float cy, float cz, Vector3f left, Vector3f up,
            float radius, float side, float rise, float u, float v, float[] rgb, float alpha) {
        vertices.addVertex(
                        cx + (left.x() * side + up.x() * rise) * radius,
                        cy + (left.y() * side + up.y() * rise) * radius,
                        cz + (left.z() * side + up.z() * rise) * radius)
                .setColor(rgb[0], rgb[1], rgb[2], alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(ClientUtil.MAX_LIGHT)
                .setNormal(0.0F, 1.0F, 0.0F);
    }

    static void endFrame() {
        frame++;
        Iterator<Map.Entry<Entity, Emitter>> entries = EMITTERS.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<Entity, Emitter> entry = entries.next();
            if (frame - entry.getValue().seenFrame > FORGET_AFTER_FRAMES || entry.getKey().isRemoved()) {
                entries.remove();
            }
        }
    }

    static void clear() {
        EMITTERS.clear();
    }

    static int emittersForTest() {
        return EMITTERS.size();
    }

    /**
     * One tick's puffs on these quads (positions and normals in any one frame; the eye in the same frame): each placed
     * on a face drawn by area x (0.04 + edge^3) x (1 - 0.7 x the normal's upward part), edge = 1 - |normal . to the
     * eye|, at a random point of it, pushed 0.02 to 0.08 out along its normal. Born at tick + i / 28.
     */
    static void emit(Quads quads, double eyeX, double eyeY, double eyeZ, int tick, int seed, PuffSink sink) {
        int count = quads.size();
        if (count == 0) {
            return;
        }
        double[] cumulative = new double[count];
        double total = 0.0D;
        for (int quad = 0; quad < count; quad++) {
            total += quads.weight(quad, eyeX, eyeY, eyeZ);
            cumulative[quad] = total;
        }
        if (!(total > 0.0D)) {
            return;
        }
        for (int index = 0; index < PUFFS_PER_TICK; index++) {
            SplitMix random = new SplitMix(seed * 7919L + tick * 131L + index * 17L);
            int quad = Math.min(firstAbove(cumulative, random.next() * total), count - 1);
            double a = random.next();
            double b = random.next();
            float[] p = quads.points;
            int base = quad * 12;
            double px = p[base] + (p[base + 3] - p[base]) * a + (p[base + 9] - p[base]) * b;
            double py = p[base + 1] + (p[base + 4] - p[base + 1]) * a + (p[base + 10] - p[base + 1]) * b;
            double pz = p[base + 2] + (p[base + 5] - p[base + 2]) * a + (p[base + 11] - p[base + 2]) * b;
            double out = PUFF_OUT + PUFF_OUT_SPAN * random.next();
            double driftX = (random.next() - 0.5D) * PUFF_SIDE_DRIFT;
            double driftY = PUFF_RISE * (0.8D + 0.4D * random.next());
            double driftZ = (random.next() - 0.5D) * PUFF_SIDE_DRIFT;
            float[] n = quads.normals;
            sink.accept(
                    px + n[quad * 3] * out,
                    py + n[quad * 3 + 1] * out,
                    pz + n[quad * 3 + 2] * out,
                    (float) driftX, (float) driftY, (float) driftZ,
                    tick + index / (float) PUFFS_PER_TICK,
                    seed * 31 + tick * 7 + index);
        }
    }

    private static int firstAbove(double[] sorted, double value) {
        int low = 0;
        int high = sorted.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (sorted[middle] <= value) {
                low = middle + 1;
            }
            else {
                high = middle;
            }
        }
        return low;
    }

    @FunctionalInterface
    interface PuffSink {
        void accept(double x, double y, double z, float driftX, float driftY, float driftZ, float birth, int seed);
    }

    /** The prototype's SplitMix64, so that a puff here is the puff of the gated stills. */
    static final class SplitMix {
        private long state;

        SplitMix(long seed) {
            state = seed;
        }

        double next() {
            state += 0x9E3779B97F4A7C15L;
            long z = state;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            z ^= z >>> 31;
            return (z >>> 40) / (double) (1 << 24);
        }
    }

    /** Quads with unit normals, 12 coordinates and 3 normal components each. */
    static final class Quads {
        final float[] points;
        final float[] normals;
        private final int size;

        Quads(float[] points, float[] normals, int size) {
            this.points = points;
            this.normals = normals;
            this.size = size;
        }

        int size() {
            return size;
        }

        double weight(int quad, double eyeX, double eyeY, double eyeZ) {
            int base = quad * 12;
            double area = 0.5D * crossLength(base, 3, 6) + 0.5D * crossLength(base, 6, 9);
            double cx = (points[base] + points[base + 3] + points[base + 6] + points[base + 9]) * 0.25D;
            double cy = (points[base + 1] + points[base + 4] + points[base + 7] + points[base + 10]) * 0.25D;
            double cz = (points[base + 2] + points[base + 5] + points[base + 8] + points[base + 11]) * 0.25D;
            double vx = eyeX - cx;
            double vy = eyeY - cy;
            double vz = eyeZ - cz;
            double length = Math.max(Math.sqrt(vx * vx + vy * vy + vz * vz), 1.0E-9D);
            double facing = Math.abs((normals[quad * 3] * vx + normals[quad * 3 + 1] * vy + normals[quad * 3 + 2] * vz)
                    / length);
            double edge = 1.0D - facing;
            return area * (0.04D + edge * edge * edge)
                    * (1.0D - PUFF_TOP_DAMPING * Math.max(normals[quad * 3 + 1], 0.0F));
        }

        private double crossLength(int base, int first, int second) {
            double ax = points[base + first] - points[base];
            double ay = points[base + first + 1] - points[base + 1];
            double az = points[base + first + 2] - points[base + 2];
            double bx = points[base + second] - points[base];
            double by = points[base + second + 1] - points[base + 1];
            double bz = points[base + second + 2] - points[base + 2];
            double x = ay * bz - az * by;
            double y = az * bx - ax * bz;
            double z = ax * by - ay * bx;
            return Math.sqrt(x * x + y * y + z * z);
        }
    }

    /** Collects a model's quads as it draws them; nothing reaches the GPU. */
    static final class QuadRecorder implements VertexConsumer {
        private final float[] current = new float[12];
        private float normalX;
        private float normalY;
        private float normalZ;
        private int vertex;
        private float[] points = new float[12 * 64];
        private float[] normals = new float[3 * 64];
        private int size;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (vertex == 4) {
                commit();
            }
            current[vertex * 3] = x;
            current[vertex * 3 + 1] = y;
            current[vertex * 3 + 2] = z;
            vertex++;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            normalX = x;
            normalY = y;
            normalZ = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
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

        // Sodium's VertexBufferWriter, which the core's mixin plugin adds to this class when Sodium is present
        // (sodium$-prefixed in newer Sodium, plain in older): its raw writes are recorded as the vertex-by-vertex ones are.
        public boolean sodium$canUseIntrinsics() {
            return true;
        }

        public boolean sodium$canUseIntrinsics(VertexFormat format) {
            return TransformingVertexWriter.canReplay(format);
        }

        public void sodium$push(MemoryStack stack, long pointer, int count, VertexFormat format) {
            TransformingVertexWriter.replay(this, pointer, count, format);
        }

        public boolean canUseIntrinsics() {
            return true;
        }

        public boolean canUseIntrinsics(VertexFormat format) {
            return TransformingVertexWriter.canReplay(format);
        }

        public void push(MemoryStack stack, long pointer, int count, VertexFormat format) {
            TransformingVertexWriter.replay(this, pointer, count, format);
        }

        Quads finish() {
            if (vertex == 4) {
                commit();
            }
            vertex = 0;
            return new Quads(points, normals, size);
        }

        private void commit() {
            vertex = 0;
            if (size >= MAX_QUADS) {
                return;
            }
            float nx = normalX;
            float ny = normalY;
            float nz = normalZ;
            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (!(length > 1.0E-6F)) {
                // A renderer that sends no normals: the face's own, from its corners.
                float ax = current[3] - current[0];
                float ay = current[4] - current[1];
                float az = current[5] - current[2];
                float bx = current[9] - current[0];
                float by = current[10] - current[1];
                float bz = current[11] - current[2];
                nx = ay * bz - az * by;
                ny = az * bx - ax * bz;
                nz = ax * by - ay * bx;
                length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (!(length > 1.0E-9F)) {
                    return;
                }
            }
            if (size * 12 + 12 > points.length) {
                points = java.util.Arrays.copyOf(points, points.length * 2);
                normals = java.util.Arrays.copyOf(normals, normals.length * 2);
            }
            System.arraycopy(current, 0, points, size * 12, 12);
            normals[size * 3] = nx / length;
            normals[size * 3 + 1] = ny / length;
            normals[size * 3 + 2] = nz / length;
            size++;
        }
    }

    private record Puff(double x, double y, double z, float driftX, float driftY, float driftZ, float birth, int seed) {}

    private static final class Emitter {
        private final List<Puff> puffs = new ArrayList<>();
        private int lastTick;
        private long seenFrame;

        private Emitter(int lastTick) {
            this.lastTick = lastTick;
        }

        private void add(Puff puff) {
            puffs.add(puff);
        }

        private void forgetBefore(float birth) {
            int expired = 0;
            while (expired < puffs.size() && puffs.get(expired).birth() < birth) {
                expired++;
            }
            if (expired > 0) {
                puffs.subList(0, expired).clear();
            }
        }
    }
}
