package rotp.core.client.shader;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntFunction;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import it.unimi.dsi.fastutil.ints.IntArrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;

public final class StandSurfaceDraw implements AutoCloseable, SurfacePasses.Surface<StandSurfaceDraw> {
    /**
     * From this emission order on a surface belongs to the second half of its group: the first half is resolved before it,
     * and only its depth stays (the arms of a Stand that fades in the view, then its body).
     */
    public static final int SECOND_HALF_ORDER = 1 << 20;

    private final VertexBuffer vertexBuffer;
    private final VertexFormat.Mode mode;
    private final RenderType surfaceMaterial;
    private final ShaderInstance shader;
    private final Snapshot snapshot;
    private final double viewDepth;
    private final int ownerId;
    private final Object groupKey;
    private final int emissionOrder;
    private final boolean bodyPass;
    /** Where on screen the geometry lies, in normalized device coordinates; null when anywhere. */
    @Nullable
    private final float[] ndcBounds;
    /** For one run of a mesh whose upload several draws share; null when the draw owns its whole upload. */
    @Nullable
    private final SharedMesh shared;
    @Nullable
    private final SurfaceRange range;
    /** The mesh's own sorted index type; null when it uses the sequential index buffer. */
    @Nullable
    private final VertexFormat.IndexType sortedIndices;
    /** For a mesh whose quads are each a surface of their own; null for every other draw. */
    @Nullable
    private QuadSurfaces quads;
    private boolean closed;

    private StandSurfaceDraw(VertexBuffer vertexBuffer, VertexFormat.Mode mode,
            RenderType surfaceMaterial, ShaderInstance shader, Snapshot snapshot,
            double viewDepth, int ownerId, Object groupKey, int emissionOrder, boolean bodyPass,
            @Nullable float[] ndcBounds, @Nullable SharedMesh shared, @Nullable SurfaceRange range,
            @Nullable VertexFormat.IndexType sortedIndices) {
        this.vertexBuffer = vertexBuffer;
        this.mode = mode;
        this.surfaceMaterial = surfaceMaterial;
        this.shader = shader;
        this.snapshot = snapshot;
        this.viewDepth = viewDepth;
        this.ownerId = ownerId;
        this.groupKey = groupKey;
        this.emissionOrder = emissionOrder;
        this.bodyPass = bodyPass;
        this.ndcBounds = ndcBounds;
        this.shared = shared;
        this.range = range;
        this.sortedIndices = sortedIndices;
    }

    /**
     * Consumes the mesh on both success and failure.
     *
     * @param knownTransform whether the shader places vertices as vanilla's entity shaders do, so the screen extent of the
     *        geometry can be told from its positions
     */
    public static StandSurfaceDraw capture(MeshData meshData, RenderType surfaceMaterial,
            ShaderInstance privateSurfaceShader, double viewDepth, int ownerId,
            Object groupKey, int emissionOrder, boolean bodyPass, boolean knownTransform) {
        try (meshData) {
            RenderSystem.assertOnRenderThread();
            Objects.requireNonNull(surfaceMaterial, "surfaceMaterial");
            Objects.requireNonNull(privateSurfaceShader, "privateSurfaceShader");
            Objects.requireNonNull(groupKey, "groupKey");
            Snapshot snapshot = Snapshot.capture(privateSurfaceShader);
            VertexFormat.Mode mode = meshData.drawState().mode();
            float[] box = positionBounds(meshData, 0, meshData.drawState().vertexCount());
            double geometryDepth = geometryViewDepth(box, snapshot.modelView(), viewDepth);
            float[] ndcBounds = knownTransform
                    ? SurfaceScreenRect.ndcBounds(box, snapshot.projection(), snapshot.modelView()) : null;
            VertexBuffer vertexBuffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            try {
                try {
                    vertexBuffer.bind();
                    // Iris invalidates its CPU buffers at the end of the enclosing flush.
                    vertexBuffer.upload(meshData);
                }
                finally {
                    VertexBuffer.unbind();
                }
                return new StandSurfaceDraw(vertexBuffer, mode, surfaceMaterial,
                        privateSurfaceShader, snapshot, geometryDepth, ownerId,
                        groupKey, emissionOrder, bodyPass, ndcBounds, null, null, null);
            }
            catch (RuntimeException | Error failure) {
                try {
                    vertexBuffer.close();
                }
                catch (RuntimeException | Error closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
                throw failure;
            }
        }
    }

    /**
     * Consumes the mesh on both success and failure: one upload for all of its runs (a Stand's barrage fists), and a draw per
     * run with the run's own group, depth and screen box, as a separate capture of each run would have made. The upload is
     * deleted when the last of the draws closes; a failure part-way closes the draws already made.
     */
    public static List<StandSurfaceDraw> captureRanges(MeshData meshData, RenderType surfaceMaterial,
            ShaderInstance privateSurfaceShader, double viewDepth, int ownerId, int emissionOrder, boolean bodyPass,
            List<SurfaceRange> ranges) {
        try (meshData) {
            RenderSystem.assertOnRenderThread();
            Objects.requireNonNull(surfaceMaterial, "surfaceMaterial");
            Objects.requireNonNull(privateSurfaceShader, "privateSurfaceShader");
            Snapshot snapshot = Snapshot.capture(privateSurfaceShader);
            VertexFormat.Mode mode = meshData.drawState().mode();
            VertexFormat.IndexType sortedIndices = meshData.indexBuffer() != null ? meshData.drawState().indexType() : null;
            List<float[]> boxes = new ArrayList<>(ranges.size());
            for (SurfaceRange range : ranges) {
                boxes.add(positionBounds(meshData, range.firstVertex(), range.vertexCount()));
            }
            VertexBuffer vertexBuffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            SharedMesh shared = new SharedMesh(vertexBuffer);
            try {
                try {
                    vertexBuffer.bind();
                    // Iris invalidates its CPU buffers at the end of the enclosing flush.
                    vertexBuffer.upload(meshData);
                }
                finally {
                    VertexBuffer.unbind();
                }
            }
            catch (RuntimeException | Error failure) {
                try {
                    shared.release();
                }
                catch (RuntimeException | Error closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
                throw failure;
            }
            return shareAmong(shared, ranges.size(), index -> {
                SurfaceRange range = ranges.get(index);
                float[] box = boxes.get(index);
                return new StandSurfaceDraw(vertexBuffer, mode, surfaceMaterial, privateSurfaceShader, snapshot,
                        geometryViewDepth(box, snapshot.modelView(), viewDepth), ownerId, range.groupKey(), emissionOrder,
                        bodyPass, SurfaceScreenRect.ndcBounds(box, snapshot.projection(), snapshot.modelView()), shared, range,
                        sortedIndices);
            });
        }
    }

    /**
     * Consumes the mesh on both success and failure: one upload and one draw for quads that are each a surface of their own
     * (particles). They are drawn in the order the queue would have drawn a separate surface per quad.
     *
     * @param indexStorage where the sorted indices go; they are freed with the mesh
     */
    static StandSurfaceDraw captureQuads(MeshData meshData, RenderType surfaceMaterial, ShaderInstance privateSurfaceShader,
            ByteBufferBuilder indexStorage) {
        try (meshData) {
            RenderSystem.assertOnRenderThread();
            QuadSurfaces quads = QuadSurfaces.sort(meshData, RenderSystem.getModelViewMatrix(), indexStorage);
            StandSurfaceDraw draw = capture(meshData, surfaceMaterial, privateSurfaceShader, 0.0, 0,
                    new SurfaceCrowd(), 0, false, true);
            draw.quads = quads;
            return draw;
        }
    }

    /** The depth and the box of each quad of a mesh, the farthest quad first, as the mesh's indices were sorted. */
    record QuadSurfaces(double[] depths, float[][] boxes, VertexFormat.IndexType indexType) {
        static QuadSurfaces sort(MeshData meshData, Matrix4f modelView, ByteBufferBuilder indexStorage) {
            int count = meshData.drawState().vertexCount() / 4;
            double[] depths = new double[count];
            float[][] boxes = new float[count][];
            int[] order = new int[count];
            for (int quad = 0; quad < count; quad++) {
                boxes[quad] = positionBounds(meshData, quad * 4, 4);
                depths[quad] = geometryViewDepth(boxes[quad], modelView, 0.0);
                order[quad] = quad;
            }
            // Stable: quads of one depth keep the order they were written in.
            IntArrays.mergeSort(order, (left, right) -> compareBackToFront(depths[left], 0, depths[right], 0));
            meshData.sortQuads(indexStorage, centroids -> order);
            double[] sortedDepths = new double[count];
            float[][] sortedBoxes = new float[count][];
            for (int i = 0; i < count; i++) {
                sortedDepths[i] = depths[order[i]];
                sortedBoxes[i] = boxes[order[i]];
            }
            return new QuadSurfaces(sortedDepths, sortedBoxes, meshData.drawState().indexType());
        }

        /** Where on screen a run of the quads lies; null when anywhere. */
        @Nullable
        private float[] ndcBounds(int first, int count, Matrix4f projection, Matrix4f modelView) {
            float[] bounds = null;
            for (int quad = first; quad < first + count; quad++) {
                float[] box = SurfaceScreenRect.ndcBounds(boxes[quad], projection, modelView);
                if (box == null) {
                    return null;
                }
                bounds = bounds == null ? box : new float[] {Math.min(bounds[0], box[0]), Math.min(bounds[1], box[1]),
                        Math.max(bounds[2], box[2]), Math.max(bounds[3], box[3])};
            }
            return bounds;
        }
    }

    @Override
    public int quads() {
        return quads != null ? quads.depths().length : 0;
    }

    @Override
    public double quadDepth(int quad) {
        return quads.depths()[quad];
    }

    /** A view for one drain: this draw keeps the upload, so the view is never closed. */
    @Override
    public StandSurfaceDraw quadRun(int first, int count) {
        if (count == quads()) {
            return this;
        }
        // The range counts in the sorted order, which the mesh's own indices follow.
        StandSurfaceDraw run = new StandSurfaceDraw(vertexBuffer, mode, surfaceMaterial, shader, snapshot,
                quads.depths()[first], ownerId, groupKey, emissionOrder, bodyPass,
                quads.ndcBounds(first, count, snapshot.projection(), snapshot.modelView()), null,
                SurfaceRange.ofQuads(groupKey, first, count), quads.indexType());
        run.quads = quads;
        return run;
    }

    /**
     * Makes count views of one shared resource, each holding a reference that its close gives back; the caller's own
     * reference is given back here, so the resource closes with the last view, or here when none was made. A failure
     * part-way closes the views already made.
     */
    static <T extends AutoCloseable> List<T> shareAmong(SharedMesh shared, int count, IntFunction<T> view) {
        List<T> views = new ArrayList<>(count);
        try {
            for (int i = 0; i < count; i++) {
                shared.retain();
                T made;
                try {
                    made = Objects.requireNonNull(view.apply(i), "view");
                }
                catch (RuntimeException | Error failure) {
                    shared.release();
                    throw failure;
                }
                views.add(made);
            }
            return List.copyOf(views);
        }
        catch (RuntimeException | Error failure) {
            for (T made : views) {
                try {
                    made.close();
                }
                catch (Exception closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            throw failure;
        }
        finally {
            shared.release();
        }
    }

    /** A resource several draws share, closed when the last reference is given back. */
    static final class SharedMesh {
        private final AutoCloseable resource;
        private int references = 1;

        SharedMesh(AutoCloseable resource) {
            this.resource = Objects.requireNonNull(resource, "resource");
        }

        void retain() {
            if (references <= 0) {
                throw new IllegalStateException("shared Stand surface mesh is closed");
            }
            references++;
        }

        void release() {
            if (references <= 0) {
                throw new IllegalStateException("shared Stand surface mesh released too often");
            }
            if (--references == 0) {
                try {
                    resource.close();
                }
                catch (RuntimeException error) {
                    throw error;
                }
                catch (Exception error) {
                    throw new IllegalStateException(error);
                }
            }
        }

        boolean isClosed() {
            return references == 0;
        }
    }

    /**
     * The bounding box {minX, minY, minZ, maxX, maxY, maxZ} of a run of the mesh's vertices; null when the positions cannot be
     * read.
     */
    @Nullable
    private static float[] positionBounds(MeshData meshData, int firstVertex, int vertexCount) {
        MeshData.DrawState drawState = meshData.drawState();
        VertexFormat format = drawState.format();
        int stride = format.getVertexSize();
        if (vertexCount <= 0 || firstVertex < 0 || stride <= 0 || !format.contains(VertexFormatElement.POSITION)) {
            return null;
        }
        int positionOffset = format.getOffset(VertexFormatElement.POSITION);
        if (positionOffset < 0 || positionOffset > stride - 3 * Float.BYTES) {
            return null;
        }
        ByteBuffer vertices = meshData.vertexBuffer().duplicate().order(ByteOrder.nativeOrder());
        if ((long) (firstVertex + vertexCount) * stride > vertices.remaining()) {
            return null;
        }
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        float maxZ = Float.NEGATIVE_INFINITY;
        int start = vertices.position() + firstVertex * stride + positionOffset;
        for (int vertex = 0; vertex < vertexCount; vertex++) {
            int offset = start + vertex * stride;
            float x = vertices.getFloat(offset);
            float y = vertices.getFloat(offset + Float.BYTES);
            float z = vertices.getFloat(offset + 2 * Float.BYTES);
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
                return null;
            }
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
        }
        return new float[] {minX, minY, minZ, maxX, maxY, maxZ};
    }

    private static double geometryViewDepth(@Nullable float[] box, Matrix4f modelView, double fallback) {
        if (box == null) {
            return fallback;
        }
        Vector3f center = modelView.transformPosition(new Vector3f(
                (float) (((double) box[0] + box[3]) * 0.5),
                (float) (((double) box[1] + box[4]) * 0.5),
                (float) (((double) box[2] + box[5]) * 0.5)));
        if (!Float.isFinite(center.x()) || !Float.isFinite(center.y()) || !Float.isFinite(center.z())) {
            return fallback;
        }
        return -(double) center.z();
    }

    @Override
    public double viewDepth() {
        return viewDepth;
    }

    @Override
    public int ownerId() {
        return ownerId;
    }

    @Override
    public Object groupKey() {
        return groupKey;
    }

    public int emissionOrder() {
        return emissionOrder;
    }

    boolean inSecondHalf() {
        return emissionOrder >= SECOND_HALF_ORDER;
    }

    public boolean bodyPass() {
        return bodyPass;
    }

    @Nullable
    float[] ndcBounds() {
        return ndcBounds;
    }

    public static int compareBackToFront(double leftDepth, int leftOwner, double rightDepth, int rightOwner) {
        int depthOrder = Double.compare(rightDepth, leftDepth);
        return depthOrder != 0 ? depthOrder : Integer.compare(leftOwner, rightOwner);
    }

    /** Draws into the caller-bound surface target; quads that are each a surface of their own only write their colour. */
    public void draw() {
        draw(quads == null);
    }

    /**
     * The depth of quads that are each a surface of their own, drawn when the whole pass has its colours: written with them,
     * it would hide a thing the queue lays over the quad.
     */
    void drawQuadDepth() {
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.depthMask(true);
        draw(true);
    }

    private void draw(boolean writeDepth) {
        RenderSystem.assertOnRenderThread();
        if (closed) {
            throw new IllegalStateException("Stand surface draw is closed");
        }
        try {
            surfaceMaterial.setupRenderState();
            try {
                shader.setDefaultUniforms(mode, snapshot.modelView(), snapshot.projection(),
                        Minecraft.getInstance().getWindow());
                snapshot.apply(shader);
                shader.apply();
                vertexBuffer.bind();
                if (!writeDepth) {
                    RenderSystem.depthMask(false);
                }
                if (range == null) {
                    vertexBuffer.draw();
                }
                else {
                    // The sequential index buffer may have been widened to int indices since the upload.
                    VertexFormat.IndexType indexType = sortedIndices != null ? sortedIndices
                            : RenderSystem.getSequentialBuffer(mode).type();
                    GlStateManager._drawElements(mode.asGLMode, range.indexCount(), indexType.asGLType,
                            (long) range.firstIndex() * indexType.bytes);
                }
            }
            finally {
                shader.clear();
            }
        }
        finally {
            try {
                VertexBuffer.unbind();
            }
            finally {
                surfaceMaterial.clearRenderState();
            }
        }
    }

    @Override
    public void close() {
        RenderSystem.assertOnRenderThread();
        if (!closed) {
            closed = true;
            if (shared != null) {
                shared.release();
            }
            else {
                vertexBuffer.close();
            }
        }
    }

    private record Snapshot(Matrix4f modelView, Matrix4f projection, float[] color,
            float fogStart, float fogEnd, float[] fogColor, int fogShape,
            Vector3f light0, Vector3f light1) {
        private static Snapshot capture(ShaderInstance shader) {
            RenderSystem.setupShaderLights(shader);
            return new Snapshot(
                    new Matrix4f(RenderSystem.getModelViewMatrix()),
                    new Matrix4f(RenderSystem.getProjectionMatrix()),
                    RenderSystem.getShaderColor().clone(),
                    RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd(),
                    RenderSystem.getShaderFogColor().clone(),
                    RenderSystem.getShaderFogShape().getIndex(),
                    copyDirection(shader.LIGHT0_DIRECTION), copyDirection(shader.LIGHT1_DIRECTION));
        }

        private static Vector3f copyDirection(Uniform uniform) {
            if (uniform == null) {
                return null;
            }
            FloatBuffer values = uniform.getFloatBuffer();
            return new Vector3f(values.get(0), values.get(1), values.get(2));
        }

        private void apply(ShaderInstance shader) {
            if (shader.COLOR_MODULATOR != null) {
                shader.COLOR_MODULATOR.set(color);
            }
            if (shader.FOG_START != null) {
                shader.FOG_START.set(fogStart);
            }
            if (shader.FOG_END != null) {
                shader.FOG_END.set(fogEnd);
            }
            if (shader.FOG_COLOR != null) {
                shader.FOG_COLOR.set(fogColor);
            }
            if (shader.FOG_SHAPE != null) {
                shader.FOG_SHAPE.set(fogShape);
            }
            if (shader.LIGHT0_DIRECTION != null && light0 != null) {
                shader.LIGHT0_DIRECTION.set(light0);
            }
            if (shader.LIGHT1_DIRECTION != null && light1 != null) {
                shader.LIGHT1_DIRECTION.set(light1);
            }
        }
    }
}
