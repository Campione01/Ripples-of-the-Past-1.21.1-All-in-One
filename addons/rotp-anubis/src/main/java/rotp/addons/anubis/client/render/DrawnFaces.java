package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.anubis.mixin.client.CompositeStateAccessor;
import rotp.addons.anubis.mixin.client.RenderTypeStateAccessor;
import rotp.addons.anubis.mixin.client.TextureStateAccessor;

/** Takes what a renderer draws and keeps its faces with their pictures instead of drawing them. */
final class DrawnFaces implements MultiBufferSource {
    private static final int CORNERS = 4;

    private final List<BladeShapes.Face> faces = new ArrayList<>();
    private final Map<ResourceLocation, Optional<Skin>> skins = new HashMap<>();
    /** Something was drawn, and nobody can say how it looks. */
    private boolean isStrange;
    private final List<Pen> pens = new ArrayList<>();

    /** All of them, once the renderer is done; null when part of it cannot be read. */
    @Nullable
    List<BladeShapes.Face> all() {
        pens.forEach(Pen::endFace);
        return isStrange ? null : faces;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        Pen pen = new Pen(type.mode() == VertexFormat.Mode.QUADS ? skin(type) : null);
        pens.add(pen);
        return pen;
    }

    /** Null for whatever is drawn without a picture, or with one that no file has. */
    @Nullable
    private Skin skin(RenderType type) {
        if (!(type instanceof RenderTypeStateAccessor composite)) {
            return null;
        }
        Object picture = ((CompositeStateAccessor) (Object) composite.anubis$state()).anubis$textureState();
        return ((TextureStateAccessor) picture).anubis$picture()
                .flatMap(file -> skins.computeIfAbsent(file, unread -> Optional.ofNullable(Skin.read(unread)))).orElse(null);
    }

    private final class Pen implements VertexConsumer {
        private static final int NOT_SAID = -1;

        @Nullable
        private final Skin skin;
        /** Of the model face that is written now; its picture lies in an atlas. */
        @Nullable
        private Skin sprite;
        private Vector3f[] corners = new Vector3f[CORNERS];
        private float[] us = new float[CORNERS];
        private float[] vs = new float[CORNERS];
        private int next;
        private int mostAlpha = NOT_SAID;

        Pen(@Nullable Skin skin) {
            this.skin = skin;
        }

        /** A renderer does not say when a face is whole: the next one or the end of it all does. */
        void endFace() {
            if (next == CORNERS && (mostAlpha == NOT_SAID || mostAlpha >= Skin.SEEN_FROM_ALPHA)) {
                Skin its = sprite != null ? sprite : skin;
                isStrange |= its == null;
                if (its != null) {
                    faces.add(new BladeShapes.Face(corners, us, vs, its, -1));
                }
                corners = new Vector3f[CORNERS];
                us = new float[CORNERS];
                vs = new float[CORNERS];
            }
            next = 0;
            mostAlpha = NOT_SAID;
        }

        @Override
        public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float red, float green, float blue, float alpha,
                int[] lightmap, int packedOverlay, boolean readAlpha) {
            endFace();
            sprite = Skin.of(quad.getSprite());
            VertexConsumer.super.putBulkData(pose, quad, brightness, red, green, blue, alpha, lightmap, packedOverlay, readAlpha);
            endFace();
            sprite = null;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (next == CORNERS) {
                endFace();
            }
            corners[next++] = new Vector3f(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            mostAlpha = Math.max(mostAlpha, alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            us[next - 1] = u;
            vs[next - 1] = v;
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
        public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
            return this;
        }
    }
}
